package ng.tshia.tiggidytaggidy.shell.owner

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.GrantStore
import ng.tshia.tiggidytaggidy.library.GrantTaker
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.QueueState
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.shell.index.ScanProgress
import ng.tshia.tiggidytaggidy.shell.index.ScanResult
import ng.tshia.tiggidytaggidy.shell.setup.FirstScan
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLog

/**
 * The pass of SPEC-write-grants 1 and the work that starts it (app-shell): what it asks for, which
 * songs go back into the queue, the one run it asks for, and that a pass of the app's own never
 * moves anything but the waiting songs. Every test returns when what it started has ended.
 */
/** A media store whose look at the grants fails (a bug, a dead provider). */
private open class GrantStoreThatFails :
    ng.tshia.tiggidytaggidy.library.MediaFiles by GrantStore() {
    override fun hasWriteGrant(uris: List<Uri>): Set<Uri> = throw IllegalStateException("boom")
}

@RunWith(RobolectricTestRunner::class)
class GrantPassTest {
    private val primary = "external_primary"
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "grant-pass-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var queue: SongQueue
    private val store = GrantStore()
    private var visible = true
    private var runs = 0
    private val waits = mutableListOf<Long>()

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        queue = SongQueue(db)
    }

    @After
    fun cleanUp() {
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

    private fun songs(vararg ids: Int) = queue.enqueue(primary, ids.map(::song), 9)

    private fun pass(taker: GrantTaker = GrantTaker(store, { visible }) { waits += it }) =
        GrantPass({ queue.all().map { it.uri } }, taker, queue) { runs++ }

    private fun state(id: Int) = queue.state(song(id))

    @Test
    fun theGrantsOfEverySongWithoutOneAreTakenInOneRequest() = runBlocking {
        songs(1, 2, 3)
        store.granted += song(2).uri
        assertEquals(0, pass().run())
        assertEquals(listOf(listOf(song(1).uri, song(3).uri)), store.requests)
        assertEquals(0, runs)
    }

    @Test
    fun waitingSongsThatHaveTheirGrantNowGoBackAndOneRunIsAskedFor() = runBlocking {
        songs(1, 2, 3, 4)
        for (id in 1..3) queue.markWaiting(song(id))
        assertEquals(3, pass().run())
        for (id in 1..3) assertEquals(QueueState.QUEUED, state(id))
        assertEquals(1, runs)
    }

    @Test
    fun aWaitingSongWhoseGrantWasRefusedStaysWaitingAndNoRunIsAskedFor() = runBlocking {
        songs(1, 2)
        queue.markWaiting(song(1))
        queue.markWaiting(song(2))
        store.only = 1
        assertEquals(1, pass().run())
        assertEquals(QueueState.QUEUED, state(1))
        assertEquals(QueueState.WAITING_FOR_GRANT, state(2))
        assertEquals(1, runs)

        store.grantAfterLooks = null
        store.granted.clear()
        queue.markWaiting(song(1))
        assertEquals(0, pass().run())
        assertEquals(setOf(song(1).uri, song(2).uri), queue.waitingUris())
        assertEquals(1, runs)
    }

    @Test
    fun withoutAWindowNothingIsRequestedAndNothingIsFreedWithoutAGrant() = runBlocking {
        songs(1, 2)
        queue.markWaiting(song(1))
        visible = false
        assertEquals(0, pass().run())
        assertEquals(emptyList<List<Uri>>(), store.requests)
        assertEquals(QueueState.WAITING_FOR_GRANT, state(1))
        assertEquals(0, runs)
    }

    @Test
    fun aSongThatHadItsGrantAllAlongGoesBackWithoutAnyRequest() = runBlocking {
        songs(1)
        queue.markWaiting(song(1))
        store.granted += song(1).uri
        assertEquals(1, pass().run())
        assertEquals(emptyList<List<Uri>>(), store.requests)
        assertEquals(1, runs)
    }

    @Test
    fun aGoneSongAmongManyNeverKeepsTheOthersFromTheirGrantAndTheirWaitingState() = runBlocking {
        // The Pixel 6 on 2026-12-18: 133 rows, one for a file that is gone; one request, no grant.
        val ids = (1..133).toList()
        queue.enqueue(primary, ids.map(::song), 9)
        for (id in 1..20) queue.markWaiting(song(id))
        store.gone += song(7).uri
        assertEquals(19, pass().run())
        assertEquals((ids - 7).map { song(it).uri }.toSet(), store.granted)
        assertEquals(listOf((ids - 7).map { song(it).uri }), store.requests)
        // The gone song's row is the index's to remove; the pass leaves it as it is.
        assertEquals(QueueState.WAITING_FOR_GRANT, state(7))
    }

    private val reports = mutableListOf<Int?>()

    private fun reporting(
        left: () -> Int,
        taker: GrantTaker = GrantTaker(store, { visible }) { waits += it },
        mayAsk: () -> Boolean = { true },
    ) =
        GrantPass(
            { queue.all().map { it.uri } },
            taker,
            queue,
            mayAsk = mayAsk,
            stillWaiting = left,
            report = { reports += it },
            startRun = { runs++ },
        )

    @Test
    fun aPassSaysThatItBeginsAndThenHowManySongsStillWaitForTheApp() = runBlocking {
        songs(1, 2, 3)
        for (id in 1..3) queue.markWaiting(song(id))
        store.only = 1
        reporting(left = { queue.waitingUris().size }).run()
        assertEquals(listOf(null, 2), reports)
    }

    @Test
    fun aPassThatIsNotAllowedToAskStillSaysWhatWaits() = runBlocking {
        songs(1, 2)
        queue.markWaiting(song(1))
        reporting(left = { queue.waitingUris().size }, mayAsk = { false }).run()
        assertEquals(listOf(null, 1), reports)
        assertEquals(emptyList<List<Uri>>(), store.requests)
    }

    private fun passLines() =
        ShadowLog.getLogsForTag("TiggidyShell").filter { it.msg.startsWith("grant pass:") }

    @Test
    fun aPassWritesOneLineWithCountsAndNoSongNameOrUri() = runBlocking {
        ShadowLog.clear()
        songs(1, 2, 3, 4, 5, 6)
        store.granted += song(1).uri
        store.gone += song(6).uri
        for (id in 2..4) queue.markWaiting(song(id))
        store.only = 2
        reporting(left = { queue.waitingUris().size }).run()
        val lines = passLines()
        assertEquals(1, lines.size)
        assertEquals(
            "grant pass: 6 songs looked at, 3 with a grant, 3 without, " +
                "2 returned to the queue, 1 still waiting for the app",
            lines.single().msg,
        )
        assertTrue(
            !lines.single().msg.contains("content:") && !lines.single().msg.contains("track"),
        )
    }

    @Test
    fun aPassThatMayNotAskStillWritesItsLineWithZeros() = runBlocking {
        ShadowLog.clear()
        songs(1, 2)
        queue.markWaiting(song(1))
        reporting(left = { queue.waitingUris().size }, mayAsk = { false }).run()
        assertEquals(
            listOf(
                "grant pass: 0 songs looked at, 0 with a grant, 0 without, " +
                    "0 returned to the queue, 1 still waiting for the app",
            ),
            passLines().map { it.msg },
        )
    }

    @Test
    fun aPassThatThrowsStillSaysWhatWaitsAndThenThrows() = runBlocking {
        songs(1)
        queue.markWaiting(song(1))
        val failing = GrantTaker(object : GrantStoreThatFails() {}, { visible }) {}
        val thrown = runCatching {
            reporting(left = { 1 }, taker = failing).run()
        }
            .exceptionOrNull()
        assertTrue(thrown is IllegalStateException)
        assertEquals(listOf(null, 1), reports)
    }

    @Test
    fun aPassThatIsCancelledSaysNothingMoreSoTheListShowsNoCard() = runBlocking {
        songs(1, 2)
        queue.markWaiting(song(1))
        store.grantAfterLooks = null
        val waiting = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val stopping =
            GrantTaker(store, { visible }) {
                waiting.complete(Unit)
                release.await()
            }
        val job = launch { reporting(left = { 1 }, taker = stopping).run() }
        withTimeout(10_000) { waiting.await() }
        job.cancel()
        job.join()
        assertEquals(listOf<Int?>(null), reports)
    }

    @Test
    fun aPassThatIsCancelledWritesALineWithoutCounts() = runBlocking {
        ShadowLog.clear()
        songs(1, 2)
        store.grantAfterLooks = null
        val waiting = CompletableDeferred<Unit>()
        val stopping =
            GrantTaker(store, { visible }) {
                waiting.complete(Unit)
                CompletableDeferred<Unit>().await()
            }
        val job = launch { reporting(left = { 1 }, taker = stopping).run() }
        withTimeout(10_000) { waiting.await() }
        job.cancel()
        job.join()
        assertEquals(listOf("grant pass: cancelled before its end"), passLines().map { it.msg })
    }

    @Test
    fun aPassWithoutSongsSaysWhatWaitsToo() = runBlocking {
        reporting(left = { 0 }).run()
        assertEquals(listOf<Int?>(null, 0), reports)
    }

    private val repaired = mutableListOf<String>()

    private fun repairingPass(
        rows: List<Uri>,
        mayAsk: () -> Boolean = { true },
        taker: GrantTaker = GrantTaker(store, { visible }) { waits += it },
    ) =
        GrantPass(
            { queue.all().map { it.uri } },
            taker,
            queue,
            mayAsk = mayAsk,
            repairing = { rows },
            repair = { repaired += "repair after ${store.requests.size} requests" },
        ) {
            runs++
        }

    @Test
    fun theFilesThatWaitForARepairAreTakenGrantsForAndTheRepairRunsAfterwards() = runBlocking {
        songs(1)
        // A file the queue does not list (it left the scope) still waits for its copy to go back.
        val orphan = Uri.parse("content://media/external/audio/media/77")
        assertEquals(0, repairingPass(listOf(orphan, song(1).uri)).run())
        assertEquals(listOf(listOf(song(1).uri, orphan)), store.requests)
        assertEquals(listOf("repair after 1 requests"), repaired)
        // The repair starts no run and moves no song: it is not the pass's work to queue anything.
        assertEquals(0, runs)
        assertEquals(QueueState.QUEUED, state(1))
    }

    @Test
    fun theRepairRunsBeforeTheWaitingSongsGoBackAndTheRunIsAskedFor() = runBlocking {
        // A song whose copy waits for its repair must not be worked on by a run that the same
        // pass has just asked for: the file is put back first (SPEC-write-grants, second slice).
        songs(1)
        queue.markWaiting(song(1))
        val orphan = Uri.parse("content://media/external/audio/media/77")
        val events = mutableListOf<String>()
        val pass =
            GrantPass(
                { queue.all().map { it.uri } },
                GrantTaker(store, { visible }) { waits += it },
                queue,
                repairing = { listOf(orphan) },
                repair = { events += "repair, song 1 is ${state(1)}" },
            ) {
                events += "run"
            }
        assertEquals(1, pass.run())
        assertEquals(listOf("repair, song 1 is WAITING_FOR_GRANT", "run"), events)
    }

    @Test
    fun aRepairThatThrowsDoesNotKeepTheWaitingSongsFromGoingBack() = runBlocking {
        songs(1)
        queue.markWaiting(song(1))
        val orphan = Uri.parse("content://media/external/audio/media/77")
        val pass =
            GrantPass(
                { queue.all().map { it.uri } },
                GrantTaker(store, { visible }) { waits += it },
                queue,
                repairing = { listOf(orphan) },
                repair = { throw java.io.IOException("the copy cannot be read") },
            ) {
                runs++
            }
        assertEquals(1, pass.run())
        assertEquals(QueueState.QUEUED, state(1))
        assertEquals(1, runs)
    }

    @Test
    fun withoutAnyRowToRepairTheRepairDoesNotRun() = runBlocking {
        songs(1)
        repairingPass(emptyList()).run()
        assertEquals(emptyList<String>(), repaired)
    }

    @Test
    fun aRepairRowWithoutAGrantAfterTheWaitStillGetsItsRepairAttemptButSendsNothingMore() =
        runBlocking {
            val orphan = Uri.parse("content://media/external/audio/media/77")
            store.grantAfterLooks = null
            repairingPass(listOf(orphan)).run()
            // The repair asks the system itself and finds no grant: row and copy stay.
            assertEquals(listOf(listOf(orphan)), store.requests)
            assertEquals(listOf("repair after 1 requests"), repaired)
        }

    @Test
    fun aPassThatMayNotAskLeavesTheRepairAloneToo() = runBlocking {
        val orphan = Uri.parse("content://media/external/audio/media/77")
        repairingPass(listOf(orphan), mayAsk = { false }).run()
        assertEquals(emptyList<List<Uri>>(), store.requests)
        assertEquals(emptyList<String>(), repaired)
    }

    @Test
    fun aPassThatMayNotAskSendsNothingAndFreesNothing() = runBlocking {
        // MANAGE_MEDIA was taken away: a request would show the system's own dialog.
        songs(1, 2)
        queue.markWaiting(song(1))
        store.granted += song(1).uri
        val silent =
            GrantPass(
                { queue.all().map { it.uri } },
                GrantTaker(store, { visible }) { waits += it },
                queue,
                mayAsk = { false },
            ) {
                runs++
            }
        assertEquals(0, silent.run())
        assertEquals(emptyList<List<Uri>>(), store.requests)
        assertEquals(QueueState.WAITING_FOR_GRANT, state(1))
        assertEquals(0, runs)
    }

    @Test
    fun aPassCancelledAfterItsRequestLeavesTheSongsWaitingAndTheNextPassFreesThem() = runBlocking {
        songs(1, 2)
        queue.markWaiting(song(1))
        queue.markWaiting(song(2))
        store.grantAfterLooks = null
        val inside = CompletableDeferred<Unit>()
        val stopping =
            pass(
                GrantTaker(store, { true }) {
                    inside.complete(Unit)
                    CompletableDeferred<Unit>().await()
                },
            )
        val job = launch(Dispatchers.Default) { stopping.run() }
        withTimeout(10_000) { inside.await() }
        // The app was stopped after the request was sent and before the grants were seen.
        job.cancelAndJoin()
        assertEquals(1, store.requests.size)
        assertEquals(setOf(song(1).uri, song(2).uri), queue.waitingUris())
        assertEquals(0, runs)
        // The grants arrive anyway; the next pass finds them, sends nothing, and frees the songs.
        store.granted += listOf(song(1).uri, song(2).uri)
        assertEquals(2, pass().run())
        assertEquals(1, store.requests.size)
        assertEquals(1, runs)
        assertEquals(emptySet<Uri>(), queue.waitingUris())
    }

    @Test
    fun anEmptyLibraryAsksForNothing() = runBlocking {
        assertEquals(0, pass().run())
        assertEquals(emptyList<List<Uri>>(), store.requests)
        assertEquals(0, runs)
    }

    @Test
    fun aPassAndAGrantNeverChangeAStateOrAKeptStampOfASongThatDoesNotWait() = runBlocking {
        // Triggers (CLAUDE.md): the pass is the app's own doing; it must not queue a done song,
        // wake
        // a skipped one, put one back into the waiting state, or touch a stamp it was kept for.
        songs(1, 2, 3, 4)
        queue.markDone(song(1))
        queue.keep(song(1).uri, FileStamp(1, 2, 3))
        queue.markSkipped(song(2))
        queue.markWaiting(song(4))
        assertEquals(1, pass().run())
        assertEquals(QueueState.DONE, state(1))
        assertEquals(FileStamp(1, 2, 3), queue.keptStamp(song(1).uri))
        assertEquals(QueueState.SKIPPED, state(2))
        assertEquals(QueueState.QUEUED, state(3))
        assertEquals(QueueState.QUEUED, state(4))
        // The same pass again finds nothing to do and asks for no second run.
        assertEquals(0, pass().run())
        assertEquals(1, runs)
        assertEquals(1, store.requests.size)
    }

    @Test
    fun aPassThatStartsWhileAnotherGoesOnWaitsForItsEnd() = runBlocking {
        songs(1, 2)
        queue.markWaiting(song(1))
        val events = java.util.Collections.synchronizedList(mutableListOf<String>())
        val inside = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        store.grantAfterLooks = null
        val first =
            pass(
                GrantTaker(store, { true }) {
                    events += "first waits"
                    inside.complete(Unit)
                    release.await()
                },
            )
        val one = async(Dispatchers.Default) { first.run() }
        try {
            withTimeout(10_000) { inside.await() }
            val two =
                async(Dispatchers.Default) {
                    events += "second begins"
                    pass().run().also { events += "second ends" }
                }
            // The second one is queued behind the lock: it has not got as far as its own request.
            kotlinx.coroutines.delay(50)
            assertEquals(1, store.requests.size)
            store.grantAfterLooks = 0
            release.complete(Unit)
            one.await()
            two.await()
            assertTrue(events.indexOf("first waits") < events.indexOf("second ends"))
            assertEquals(2, store.requests.size)
        } finally {
            // Whatever failed above, nothing is left waiting behind this test.
            release.complete(Unit)
        }
    }

    private val noScope
        get() = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Test
    fun theWorkStartsAPassOnlyWhileAWindowIsVisible() {
        var passes = 0
        var open = false
        val work = GrantWork(noScope, { open }) { passes++ }
        assertNull(work.visible())
        open = true
        work.visible()!!
        work.idle()
        assertEquals(1, passes)
    }

    @Test
    fun aStoppedAppCancelsThePassThatGoesOnAndAnErrorInOneIsLoggedNotThrown() {
        val inside = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Boolean>()
        val work =
            GrantWork(noScope, { true }) {
                try {
                    inside.complete(Unit)
                    CompletableDeferred<Unit>().await()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    cancelled.complete(true)
                    throw e
                }
            }
        work.visible()
        runBlocking { withTimeout(10_000) { inside.await() } }
        work.stopped()
        assertTrue(runBlocking { withTimeout(10_000) { cancelled.await() } })
        work.idle()

        val failing = GrantWork(noScope, { true }) { error("the media store is gone") }
        val job = failing.visible()!!
        failing.idle()
        assertTrue(job.isCompleted && !job.isCancelled)
    }

    @Test
    fun theFirstScanTakesTheGrantsOnlyWhenItFoundTheSongs() = runBlocking {
        var taken = 0
        fun scan(result: ScanResult) =
            object : FirstScan {
                override val progress: StateFlow<ScanProgress?> = MutableStateFlow(null)

                override suspend fun run() = result
            }
        assertEquals(ScanResult.DONE, scan(ScanResult.DONE).thenTakeGrants { taken++ }.run())
        assertEquals(1, taken)
        assertEquals(
            ScanResult.PERMISSION_MISSING,
            scan(ScanResult.PERMISSION_MISSING).thenTakeGrants { taken++ }.run(),
        )
        assertEquals(1, taken)
    }
}
