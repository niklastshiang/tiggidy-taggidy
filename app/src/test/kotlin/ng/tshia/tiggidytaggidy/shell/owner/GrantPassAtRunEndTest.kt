package ng.tshia.tiggidytaggidy.shell.owner

import android.app.AppOpsManager
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.NoGrantApplication
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.library.FakeFileProvider
import ng.tshia.tiggidytaggidy.library.GrantStore
import ng.tshia.tiggidytaggidy.library.GrantTaker
import ng.tshia.tiggidytaggidy.library.LibraryRun
import ng.tshia.tiggidytaggidy.library.MediaIndex
import ng.tshia.tiggidytaggidy.library.MediaRow
import ng.tshia.tiggidytaggidy.library.MediaSource
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.Progress
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.QueueState
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.WorkBudget
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A media index in which songs arrive: each arrival moves the volume's generation. */
private class Arrivals : MediaSource {
    private var generation = 10L
    private val modified = mutableMapOf<Int, Long>()

    fun arrive(id: Int) {
        generation++
        modified[id] = generation
    }

    override fun volumes() = setOf("external_primary")

    override fun generation(volume: String) = generation

    override fun rowsModifiedAbove(volume: String, generation: Long?): List<MediaRow> =
        modified
            .filter { generation == null || it.value > generation }
            .keys
            .map {
                MediaRow(
                    Uri.parse("content://media/external/audio/media/$it"),
                    "Music/",
                    "track$it.mp3",
                    "audio/mpeg",
                    1_000L * it,
                    it.toLong(),
                    false,
                )
            }

    override fun exists(uri: Uri) = true
}

/**
 * R2 of the review of 2026-12-19 (SPEC-write-grants, "R1 and R2 of the review of 2026-12-19"): a
 * run that ends with songs waiting that the last pass did not look at, while a window is visible,
 * starts a pass; and the app's own run, ending with the same songs waiting, never starts another.
 * The runs are the real [LibraryRun]; the pass is the real [GrantPass] on the real queue; the
 * system is [GrantStore]. Every pass a test starts has ended before it goes on (CLAUDE.md,
 * "Background work in tests").
 */
@RunWith(RobolectricTestRunner::class)
class GrantPassAtRunEndTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "pass-at-run-end-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var queue: SongQueue
    private val store = GrantStore()
    private val media = Arrivals()
    private val looked = LookedAt()
    private var visible = true
    private var mayAsk = true
    private var mode = WriteMode.AUTOMATIC
    private var runsAsked = 0
    private val written = mutableListOf<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        queue = SongQueue(db)
    }

    @After
    fun cleanUp() {
        work.idle()
        db.close()
        context.deleteDatabase(name)
    }

    private fun song(id: Int) =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            "Music/",
            "track$id.mp3",
            "audio/mpeg",
            1_000L * id,
            id.toLong(),
        )

    private fun waits() =
        SongsWaitingForTheApp(
            queue,
            PipelineMemory(db),
            SafetyRows(db),
            store::hasWriteGrant,
            {
                mode
            },
        )

    private val work =
        GrantWork(scope, { visible }, looked) {
            GrantPass(
                    { queue.all().map { it.uri } },
                    GrantTaker(store, { visible }) {},
                    queue,
                    mayAsk = { mayAsk },
                    startRun = { runsAsked++ },
                    looked = looked,
                )
                .run()
        }

    /** The job: a song with a grant is written, one without it is set aside as waiting. */
    private fun job() = runBlocking {
        LibraryRun(
                MediaIndex(media, queue),
                queue,
                { song ->
                    if (mode == WriteMode.MANUAL || song.uri in store.granted) {
                        written += song.displayName
                        SinkResult.DONE
                    } else {
                        SinkResult.WAITS
                    }
                },
                { true },
                { PermissionState(Requirement.entries.associateWith { true }, false) },
                { true },
                { WorkBudget({ 0L }, 1_000L) },
                object : Progress {
                    override fun update(done: Int, total: Int) = Unit

                    override fun clear() = Unit
                },
                hasGrant = store::hasWriteGrant,
            )
            .run()
    }

    /** What the job does at its end, and the pass it may start; returns when the pass is over. */
    private fun endOfRun() {
        work.runEnded(waits()::uris) { mayAsk }
        work.idle()
    }

    private fun arrive(id: Int) = media.arrive(id)

    @Test
    fun aSongThatArrivesWhileTheAppIsOpenGetsAPassAndIsWrittenWithoutTheOwnerLeaving() {
        arrive(1)
        job()
        assertEquals(QueueState.WAITING_FOR_GRANT, queue.state(song(1)))
        endOfRun()
        // The pass took the grant, returned the song and asked for the one run.
        assertEquals(listOf(listOf(song(1).uri)), store.requests)
        assertEquals(QueueState.QUEUED, queue.state(song(1)))
        assertEquals(1, runsAsked)
        job()
        assertEquals(QueueState.DONE, queue.state(song(1)))
        assertEquals(listOf("track1.mp3"), written)
    }

    @Test
    fun withNoWindowVisibleNoPassIsStartedAndTheSongStaysWaiting() {
        visible = false
        arrive(1)
        job()
        var asked = 0
        assertNull(work.runEnded({ asked++.let { waits().uris() } }) { mayAsk })
        work.idle()
        // Not even the question which songs wait is asked (one look per song) while nothing shows.
        assertEquals(0, asked)
        assertEquals(emptyList<List<Uri>>(), store.requests)
        assertEquals(QueueState.WAITING_FOR_GRANT, queue.state(song(1)))
        assertEquals(0, runsAsked)
    }

    @Test
    fun withoutThePermissionToManageMediaNoPassIsStarted() {
        mayAsk = false
        arrive(1)
        job()
        assertNull(work.runEnded(waits()::uris) { mayAsk })
        work.idle()
        assertEquals(emptyList<List<Uri>>(), store.requests)
        assertEquals(QueueState.WAITING_FOR_GRANT, queue.state(song(1)))
    }

    @Test
    fun nothingIsAskedForWhenNothingWaits() {
        arrive(1)
        store.granted += song(1).uri
        job()
        assertNull(work.runEnded(waits()::uris) { mayAsk })
        assertEquals(0, store.requests.size)
    }

    @Test
    fun theRunThePassAskedForEndingWithTheSameSongsWaitingStartsNoSecondPassOverThreeRounds() {
        arrive(1)
        arrive(2)
        job()
        endOfRun()
        assertEquals(1, store.requests.size)
        assertEquals(1, runsAsked)
        repeat(3) {
            // The grants went before the write (the system took them back): the run sets the same
            // songs aside again, and its end finds nothing the last pass did not look at.
            store.granted.clear()
            job()
            assertEquals(setOf(song(1).uri, song(2).uri), queue.waitingUris())
            endOfRun()
        }
        assertEquals(1, store.requests.size)
        assertEquals(1, runsAsked)
    }

    @Test
    fun aSystemThatRefusesCostsOnePassOverThreeRounds() {
        store.grantAfterLooks = null
        arrive(1)
        repeat(3) {
            job()
            endOfRun()
        }
        assertEquals(1, store.requests.size)
        assertEquals(0, runsAsked)
        assertEquals(setOf(song(1).uri), queue.waitingUris())
    }

    @Test
    fun aSecondNewSongAfterARefusedOneStartsOnePassAndOnlyOne() {
        store.grantAfterLooks = null
        arrive(1)
        job()
        endOfRun()
        assertEquals(1, store.requests.size)
        arrive(2)
        job()
        endOfRun()
        assertEquals(2, store.requests.size)
        assertTrue(song(2).uri in store.requests[1])
        repeat(2) {
            job()
            endOfRun()
        }
        assertEquals(2, store.requests.size)
    }

    @Test
    fun twoRunsEndingBeforeTheFirstPassBeganStartOnePass() {
        arrive(1)
        job()
        val first = work.runEnded(waits()::uris) { mayAsk }
        val second = work.runEnded(waits()::uris) { mayAsk }
        work.idle()
        assertTrue(first != null)
        assertNull(second)
        assertEquals(1, store.requests.size)
    }

    @Test
    fun theManualModeFollowsTheSameRule() {
        // A song set aside earlier, in the automatic mode, with the app in the manual mode now:
        // it is waiting, the first end of a run starts one pass and a later one none.
        arrive(1)
        job()
        mode = WriteMode.MANUAL
        store.grantAfterLooks = null
        assertEquals(setOf(song(1).uri), waits().uris())
        endOfRun()
        assertEquals(1, store.requests.size)
        job()
        endOfRun()
        assertEquals(1, store.requests.size)
    }

    @Test
    fun aNewProcessThatLostWhatTheLastPassLookedAtStartsOnePassAndNeverLoops() {
        arrive(1)
        job()
        store.grantAfterLooks = null
        endOfRun()
        assertEquals(1, store.requests.size)
        // A process death: the state is gone, the rows are not. The first pass fills it again.
        looked.replace(emptyList())
        endOfRun()
        assertEquals(2, store.requests.size)
        repeat(3) { endOfRun() }
        assertEquals(2, store.requests.size)
    }

    @Test
    fun aPassAtTheOwnersOpeningNotesWhatItLookedAtSoTheRunsEndStartsNone() {
        arrive(1)
        job()
        store.grantAfterLooks = null
        work.visible()
        work.idle()
        assertEquals(1, store.requests.size)
        job()
        endOfRun()
        assertEquals(1, store.requests.size)
    }
}

/**
 * The same through the production wiring: the end of a run is [noticeRunEnded], the one function
 * the job and the service call, and the pass it may start is [GrantWorks]' (put in place by the
 * test). The notice at the end of a run is as it was.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = NoGrantApplication::class)
class GrantPassAtRunEndWiringTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val context = RuntimeEnvironment.getApplication()
    private val looked = LookedAt()
    private var passes = 0
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val work =
        GrantWork(scope, { AppOpen.isOpen }, looked) {
            passes++
            looked.replace(SongQueue(QueueDatabase.shared(context)).all().map { it.uri })
        }

    @Before
    fun aSongWaitsForTheGrant() {
        Robolectric.setupContentProvider(FakeFileProvider::class.java, "media").idRows = listOf(1L)
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        GrantWorks.useForTest(work)
        val song =
            Song(
                Uri.parse("content://media/external/audio/media/1"),
                "M/",
                "a.mp3",
                "audio/mpeg",
                1,
                1,
            )
        val queue = SongQueue(QueueDatabase.shared(context))
        queue.enqueue("external_primary", listOf(song), 1)
        queue.markWaiting(song)
    }

    @After
    fun tearDown() {
        work.idle()
        GrantWorks.useForTest(null)
        if (AppOpen.isOpen) AppOpen.stopped()
    }

    private fun mayManageMedia(mode: Int = AppOpsManager.MODE_ALLOWED) {
        shadowOf(context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager)
            .setMode(
                AppOpsManager.permissionToOp(Requirement.MANAGE_MEDIA.permission),
                android.os.Process.myUid(),
                context.opPackageName,
                mode,
            )
    }

    private fun posted() =
        shadowOf(
                context.getSystemService(Context.NOTIFICATION_SERVICE)
                    as android.app.NotificationManager,
            )
            .activeNotifications
            .count { it.id == 8 }

    @Test
    fun theEndOfARunWithTheAppOpenStartsOnePassAndPostsNothing() {
        mayManageMedia()
        AppOpen.started()
        noticeRunEnded(context)
        work.idle()
        assertEquals(1, passes)
        assertEquals(0, posted())
        noticeRunEnded(context)
        work.idle()
        assertEquals(1, passes)
    }

    @Test
    fun theEndOfARunWithTheAppClosedStartsNoPassAndPostsTheNoticeAsBefore() {
        mayManageMedia()
        noticeRunEnded(context)
        work.idle()
        assertEquals(0, passes)
        assertEquals(1, posted())
    }

    @Test
    fun theEndOfARunWithoutThePermissionToManageMediaStartsNoPass() {
        mayManageMedia(AppOpsManager.MODE_IGNORED)
        AppOpen.started()
        noticeRunEnded(context)
        work.idle()
        assertEquals(0, passes)
    }
}
