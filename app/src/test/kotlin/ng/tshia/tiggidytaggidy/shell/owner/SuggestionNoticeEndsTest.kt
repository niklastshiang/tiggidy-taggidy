package ng.tshia.tiggidytaggidy.shell.owner

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import ng.tshia.tiggidytaggidy.library.ActiveWrites
import ng.tshia.tiggidytaggidy.library.LibraryRun
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.LibraryWorker
import ng.tshia.tiggidytaggidy.library.MediaIndex
import ng.tshia.tiggidytaggidy.library.MediaRow
import ng.tshia.tiggidytaggidy.library.MediaSource
import ng.tshia.tiggidytaggidy.library.PermissionNotice
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.Progress
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SongSink
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.WorkBudget
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.pipeline.AlignmentService
import ng.tshia.tiggidytaggidy.pipeline.FailingAlignmentService
import ng.tshia.tiggidytaggidy.pipeline.GatedAlignmentService
import ng.tshia.tiggidytaggidy.pipeline.suggestionStore
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.shell.songsWithSuggestions
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Nobody is asked: the songs are in the queue already. */
private class QueuedOnly : MediaSource {
    override fun volumes() = setOf("v")

    override fun generation(volume: String) = 1L

    override fun rowsModifiedAbove(volume: String, generation: Long?) = emptyList<MediaRow>()

    override fun exists(uri: Uri) = true
}

private object Quiet : Progress {
    override fun update(done: Int, total: Int) = Unit

    override fun clear() = Unit
}

private object NoPermissionNotice : PermissionNotice {
    override fun show(missing: List<Requirement>) = Unit

    override fun clear() = Unit
}

/** The service whose end goes to the test's notice, and nothing else. */
open class NoticingService : GatedAlignmentService() {
    override fun runEnded() {
        hook()
    }

    companion object {
        var hook: () -> Unit = {}
    }
}

/** The same, for a loop that fails outside any song. */
class FailingNoticingService : FailingAlignmentService() {
    override fun runEnded() {
        NoticingService.hook()
    }
}

/**
 * The notification at the end of a run, over the real stores and the real notification: the job's
 * end and the alignment service's end announce, at the end and not per song; "Accept all", the
 * sweep and the app's own writes announce nothing (SPEC-suggestions 16, "As built", app-shell-77).
 */
@RunWith(RobolectricTestRunner::class)
class SuggestionNoticeEndsTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val db = QueueDatabase(context, null)
    private val suggestions = suggestionStore(context, db)
    private val index = SongIndex(db)
    private val queue = SongQueue(db)
    private var clock = 1_800_000_000_000L
    private var open = false
    private val day = 24L * 60 * 60 * 1000
    private lateinit var workManager: WorkManager
    private val services = mutableListOf<GatedAlignmentService>()

    private fun notice() =
        suggestionNotice(context, db, PlatformSuggestionNotifier(context), { clock }, { open })

    @Before
    fun setUp() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        settingsStore(context).storeWriteMode(WriteMode.MANUAL)
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        workManager = WorkManager.getInstance(context)
        NoticingService.hook = { notice().runEnded() }
    }

    @After
    fun tearDown() {
        services.forEach { it.release.countDown() }
        services.forEach { s -> runBlocking { withTimeout(5_000) { s.running?.join() } } }
        NoticingService.hook = {}
        db.close()
    }

    private fun posted() = shadowOf(manager).allNotifications

    private fun title(i: Int = 0) =
        posted()[i].extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString()

    private fun song(id: Int) {
        index.put(TestRows.complete(id))
        queue.enqueue(
            "v",
            listOf(Song(TestRows.uri(id), "Music/", "s$id.mp3", "audio/mpeg", 1, 1)),
            1,
        )
    }

    private fun suggest(id: Int, item: SuggestionItem = SuggestionItem.ALBUM) {
        suggestions.put(
            Suggestion(
                TestRows.uri(id),
                TestRows.stamp,
                item,
                SuggestionKind.FILLS,
                null,
                "x",
                null,
                true,
            ),
        )
    }

    private fun jobWith(
        sink: SongSink,
        after: () -> Unit = {},
        failing: Boolean = false,
        ended: () -> Unit = { notice().runEnded() },
    ) =
        TestListenableWorkerBuilder<LibraryWorker>(context)
            .setWorkerFactory(
                object : WorkerFactory() {
                    override fun createWorker(
                        appContext: Context,
                        workerClassName: String,
                        workerParameters: WorkerParameters,
                    ): ListenableWorker =
                        LibraryWorker(
                            appContext,
                            workerParameters,
                            {
                                if (failing) error("the media store is gone")
                                LibraryRun(
                                    MediaIndex(QueuedOnly(), queue),
                                    queue,
                                    sink,
                                    { true },
                                    {
                                        PermissionState(
                                            Requirement.entries.associateWith { true },
                                            false,
                                        )
                                    },
                                    { true },
                                    { WorkBudget({ clock }, 1_000L) },
                                    Quiet,
                                )
                            },
                            LibraryScheduler(workManager),
                            NoPermissionNotice,
                            { true },
                            { false },
                            {},
                            ended,
                        ) {}
                },
            )
            .build()

    private fun noticing(kind: Class<out GatedAlignmentService> = NoticingService::class.java) =
        Robolectric.buildService(kind).create().startCommand(0, 1).get().also { services += it }

    private fun joined(service: AlignmentService) = runBlocking {
        withTimeout(5_000) { service.running?.join() }
    }

    @Test
    fun aHookThatThrowsNeverTurnsAGoodJobIntoAFailedOne() {
        song(1)
        var ended = 0
        val result = runBlocking {
            jobWith(
                    SongSink { SinkResult.DONE },
                    ended = {
                        ended++
                        error("boom")
                    },
                )
                .doWork()
        }
        assertEquals(1, ended)
        assertEquals(ListenableWorker.Result.success(), result)
    }

    @Test
    fun aJobThatThrowsStillEndsItsRunAndSucceeds() {
        var ended = 0
        val result = runBlocking {
            jobWith(SongSink { SinkResult.DONE }, failing = true, ended = { ended++ }).doWork()
        }
        assertEquals(1, ended)
        assertEquals(ListenableWorker.Result.success(), result)
    }

    @Test
    fun aJobThatIsCancelledStillEndsItsRun() {
        song(1)
        var ended = 0
        val inside = CompletableDeferred<Unit>()
        runBlocking {
            val job =
                launch(Dispatchers.Default) {
                    jobWith(
                            SongSink {
                                inside.complete(Unit)
                                awaitCancellation()
                            },
                            ended = { ended++ },
                        )
                        .doWork()
                }
            withTimeout(5_000) { inside.await() }
            job.cancelAndJoin()
        }
        assertEquals(1, ended)
    }

    @Test
    fun aServiceWhoseHookThrowsStillStopsAndLeavesTheForeground() {
        var ended = 0
        NoticingService.hook = {
            ended++
            error("boom")
        }
        val service = noticing()
        service.release.countDown()
        joined(service)
        assertEquals(1, ended)
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertTrue(shadowOf(service).isForegroundStopped)
    }

    @Test
    fun aServiceWhoseLoopFailsEndsItsRunAndStops() {
        var ended = 0
        NoticingService.hook = { ended++ }
        val service = noticing(FailingNoticingService::class.java)
        joined(service)
        assertEquals(1, ended)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun aServiceStoppedByCancelEndsItsRun() {
        var ended = 0
        NoticingService.hook = { ended++ }
        val service = noticing()
        service.onStartCommand(Intent(AlignmentService.ACTION_CANCEL), 0, 2)
        service.release.countDown()
        joined(service)
        assertEquals(1, ended)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun aServiceAtItsTimeLimitStopsAtOnceAndStillEndsItsRun() {
        var ended = 0
        NoticingService.hook = { ended++ }
        val service = noticing()
        // The loop is at work: a scope cancelled before the coroutine began would skip all of it.
        runBlocking { withTimeout(5_000) { while ("run" !in service.events) yield() } }
        service.onTimeout(2, 0)
        assertTrue(shadowOf(service).isStoppedBySelf)
        // The system destroys it right after, which cancels its scope.
        service.onDestroy()
        service.release.countDown()
        joined(service)
        assertEquals(1, ended)
    }

    @Test
    fun theEndOfTheJobAnnouncesOnceForAllTheSongsItFoundSuggestionsFor() {
        (1..3).forEach(::song)
        val sink = SongSink {
            // Not per song: nothing is shown while the run is at work.
            assertEquals(0, posted().size)
            suggest(it.uri.lastPathSegment!!.toInt())
            SinkResult.DONE
        }
        runBlocking { jobWith(sink).doWork() }
        assertEquals(1, posted().size)
        assertEquals("3 songs have suggestions", title())
        assertEquals(7, shadowOf(manager).activeNotifications.single().id)
    }

    @Test
    fun theNumberIsTheNumberOfSongsTheListsCardCounts() {
        (1..4).forEach(::song)
        suggest(1)
        suggest(1, SuggestionItem.YEAR)
        suggest(3)
        suggest(4, SuggestionItem.GENRE)
        runBlocking { jobWith(SongSink { SinkResult.DONE }).doWork() }
        val card = songsWithSuggestions(index.all(), suggestions).size
        assertEquals(3, card)
        assertEquals("$card songs have suggestions", title())
    }

    @Test
    fun aJobThatEndsWhileTheAppIsOpenAnnouncesNothingAndNeitherDoesALaterOne() {
        (1..2).forEach(::song)
        (1..2).forEach { suggest(it) }
        open = true
        runBlocking { jobWith(SongSink { SinkResult.DONE }).doWork() }
        assertEquals(0, posted().size)
        open = false
        clock += 3 * day
        runBlocking { jobWith(SongSink { SinkResult.DONE }).doWork() }
        assertEquals(0, posted().size)
        // What is found after the app was closed is news.
        song(3)
        suggest(3)
        runBlocking { jobWith(SongSink { SinkResult.DONE }).doWork() }
        assertEquals("3 songs have suggestions", title())
    }

    @Test
    fun aSecondJobWithinTheDayOnlyChangesTheNumber() {
        (1..3).forEach(::song)
        suggest(1)
        runBlocking { jobWith(SongSink { SinkResult.DONE }).doWork() }
        assertEquals("1 song has suggestions", title())
        suggest(2)
        suggest(3)
        clock += day / 2
        runBlocking { jobWith(SongSink { SinkResult.DONE }).doWork() }
        assertEquals(1, posted().size)
        assertEquals("3 songs have suggestions", title())
        // After the day the news is announced; nothing is new after that.
        clock += day
        runBlocking { jobWith(SongSink { SinkResult.DONE }).doWork() }
        assertEquals(1, posted().size)
    }

    @Test
    fun aSongHeldForAWriteKeepsTheNotificationWhenTheRowsAreMomentarilyAway() {
        (1..2).forEach(::song)
        (1..2).forEach { suggest(it) }
        runBlocking { jobWith(SongSink { SinkResult.DONE }).doWork() }
        assertEquals(1, posted().size)
        // A write moves the rows away for a moment: the read is empty, but not certain.
        suggestions.forget(TestRows.uri(1))
        suggestions.forget(TestRows.uri(2))
        assertTrue(ActiveWrites.PROCESS.claimWrite(TestRows.uri(1)))
        try {
            notice().refresh()
            assertEquals(1, posted().size)
        } finally {
            ActiveWrites.PROCESS.releaseWrite(TestRows.uri(1))
        }
        notice().refresh()
        assertEquals(0, posted().size)
    }

    @Test
    fun aPendingFollowKeepsTheNotificationToo() {
        (1..2).forEach(::song)
        (1..2).forEach { suggest(it) }
        runBlocking { jobWith(SongSink { SinkResult.DONE }).doWork() }
        suggestions.forget(TestRows.uri(1))
        suggestions.forget(TestRows.uri(2))
        val rows = SafetyRows(db)
        val id = rows.begin(TestRows.uri(1), "copy", TestRows.stamp)
        rows.pend(id, TestRows.uri(1), "sha")
        notice().refresh()
        assertEquals(1, posted().size)
        rows.delete(id)
        notice().refresh()
        assertEquals(0, posted().size)
    }

    @Test
    fun theAutomaticModeNeverAnnounces() {
        settingsStore(context).storeWriteMode(WriteMode.AUTOMATIC)
        (1..2).forEach(::song)
        (1..2).forEach { suggest(it) }
        runBlocking { jobWith(SongSink { SinkResult.DONE }).doWork() }
        assertEquals(0, posted().size)
        // Back to manual, a new find is announced; what waited in the automatic mode is not.
        settingsStore(context).storeWriteMode(WriteMode.MANUAL)
        song(3)
        suggest(3)
        runBlocking { jobWith(SongSink { SinkResult.DONE }).doWork() }
        assertEquals("3 songs have suggestions", title())
    }

    @Test
    fun withoutThePermissionTheJobIsFineAndTheDayIsNotUsedUp() {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        (1..2).forEach(::song)
        (1..2).forEach { suggest(it) }
        runBlocking { jobWith(SongSink { SinkResult.DONE }).doWork() }
        assertEquals(0, posted().size)
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        clock += 60_000
        runBlocking { jobWith(SongSink { SinkResult.DONE }).doWork() }
        assertEquals("2 songs have suggestions", title())
    }

    @Test
    fun theEndOfTheAlignmentServiceAnnouncesToo() {
        (1..2).forEach(::song)
        (1..2).forEach { suggest(it) }
        val service =
            Robolectric.buildService(NoticingService::class.java).create().startCommand(0, 1).get()
        services += service
        service.release.countDown()
        runBlocking { withTimeout(5_000) { service.running?.join() } }
        assertEquals(1, posted().size)
        assertEquals("2 songs have suggestions", title())
    }

    @Test
    fun aServiceThatEndsWhileTheAppIsOpenAnnouncesNothing() {
        (1..2).forEach(::song)
        (1..2).forEach { suggest(it) }
        open = true
        val service =
            Robolectric.buildService(NoticingService::class.java).create().startCommand(0, 1).get()
        services += service
        service.release.countDown()
        runBlocking { withTimeout(5_000) { service.running?.join() } }
        assertEquals(0, posted().size)
        open = false
        song(3)
        suggest(3)
        val later =
            Robolectric.buildService(NoticingService::class.java).create().startCommand(0, 1).get()
        services += later
        later.release.countDown()
        runBlocking { withTimeout(5_000) { later.running?.join() } }
        assertEquals("3 songs have suggestions", title())
    }

    @Test
    fun theNotificationGoesWhenTheLastSuggestionIsAcceptedOrTakenAway() {
        (1..2).forEach(::song)
        (1..2).forEach { suggest(it) }
        runBlocking { jobWith(SongSink { SinkResult.DONE }).doWork() }
        assertEquals(1, posted().size)
        // One is accepted (its row is consumed), the number is made true without a sound.
        suggestions.removeAll(TestRows.uri(1), TestRows.stamp)
        notice().refresh()
        assertEquals("1 song has suggestions", title())
        // The last one goes with the song: its file was changed outside.
        suggestions.forget(TestRows.uri(2))
        notice().refresh()
        assertFalse(shadowOf(manager).activeNotifications.any { it.id == 7 })
        assertEquals(0, shadowOf(manager).activeNotifications.size)
    }

    @Test
    fun theAppsOwnWriteMovesRowsToANewStampAndThatIsNotNews() {
        (1..2).forEach(::song)
        (1..2).forEach { suggest(it) }
        runBlocking { jobWith(SongSink { SinkResult.DONE }).doWork() }
        assertEquals(1, posted().size)
        manager.cancel(7)
        // The file of song 1 was written (an accepted item, say): its rows follow the new stamp.
        val after = ng.tshia.tiggidytaggidy.library.FileStamp(2_000, 1_700_000_100, 43)
        index.put(TestRows.complete(1).copy(stamp = after))
        suggestions.follow(TestRows.uri(1), TestRows.stamp, after)
        clock += 3 * day
        runBlocking { jobWith(SongSink { SinkResult.DONE }).doWork() }
        assertEquals(0, posted().size)
    }

    @Test
    fun aNotificationTheOwnerSweptAwayIsNotBroughtBackByTheNumber() {
        (1..2).forEach(::song)
        (1..2).forEach { suggest(it) }
        runBlocking { jobWith(SongSink { SinkResult.DONE }).doWork() }
        assertEquals(1, posted().size)
        manager.cancel(7)
        suggestions.removeAll(TestRows.uri(1), TestRows.stamp)
        notice().refresh()
        notice().seen()
        assertTrue(shadowOf(manager).activeNotifications.isEmpty())
    }
}
