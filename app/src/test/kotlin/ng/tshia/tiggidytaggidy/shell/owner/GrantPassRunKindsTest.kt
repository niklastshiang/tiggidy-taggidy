package ng.tshia.tiggidytaggidy.shell.owner

import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.GrantStore
import ng.tshia.tiggidytaggidy.library.GrantTaker
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * R5 and R6 of the review of 2026-12-19 (SPEC-write-grants, "R5 and R6: a pass starts the work that
 * only waited for the grant"): a pass asks for one run when it took a grant for a song whose
 * alignment result, check, text or stored suggestion waited for it (automatic mode), asks for none
 * when it took none or the mode is manual, and pass, run and service do not feed each other. The
 * queue, the memory and the pass are the real classes; the system is [GrantStore]; every pass has
 * ended before a test goes on (CLAUDE.md, "Background work in tests").
 */
@RunWith(RobolectricTestRunner::class)
class GrantPassRunKindsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val name = "pass-run-kinds-${System.nanoTime()}.db"
    private val db = QueueDatabase(context, name)
    private val queue = SongQueue(db)
    private val memory = PipelineMemory(db)
    private val store = GrantStore()
    private val looked = LookedAt()
    private val stamp = FileStamp(1, 2, 3)
    private val lines = listOf(TimedLine(1_000u, "one"))
    private var mode = WriteMode.AUTOMATIC
    private var visible = true
    private var runsAsked = 0
    private var passes = 0
    private val sweepable = mutableSetOf<Uri>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() {
        work.idle()
        db.close()
        context.deleteDatabase(name)
    }

    private fun song(id: Int) =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            "M/",
            "t$id.mp3",
            "audio/mpeg",
            1,
            1,
        )

    /** Songs that are done in the queue, as the songs of a finished run are. */
    private fun done(vararg ids: Int) {
        queue.enqueue("external_primary", ids.map(::song), 1)
        ids.forEach { queue.markDone(song(it)) }
    }

    private val waits =
        SongsWaitingForTheApp(
            queue,
            memory,
            SafetyRows(db),
            store::hasWriteGrant,
            { mode },
            sweepable = { sweepable },
        )

    /** The run the pass asks for; its end is the end of a run (the real rule asks the pass). */
    private var run: () -> Unit = { runsAsked++ }

    private val work =
        GrantWork(scope, { visible }, looked) {
            passes++
            GrantPass(
                    { queue.all().map { it.uri } },
                    GrantTaker(store, { visible }) {},
                    queue,
                    runWaiting = waits::runWaiting,
                    startRun = { run() },
                    looked = looked,
                )
                .run()
        }

    private fun pass() {
        work.visible()
        work.idle()
    }

    private fun endOfRun() {
        work.runEnded(waits::uris) { true }
        work.idle()
    }

    @Test
    fun aKeptAlignmentOfADoneSongThatGetsItsGrantAsksForOneRun() {
        done(1)
        memory.rememberCheck(song(1).uri, stamp, lines)
        memory.keepAligned(song(1).uri, stamp, lines)
        pass()
        assertEquals(1, runsAsked)
        // Nothing went back into the queue: the run is asked for the work that only waited.
        assertEquals(emptySet<Uri>(), queue.waitingUris())
    }

    @Test
    fun aTextAndACheckThatWaitedForTheGrantAskForOneRunTogether() {
        done(1, 2, 3)
        memory.remember(song(1).uri, stamp, Memory.Waiting("text"))
        memory.rememberCheck(song(2).uri, stamp, lines)
        pass()
        assertEquals(1, runsAsked)
    }

    @Test
    fun aStoredSuggestionTheSweepWouldWriteThatGetsItsGrantAsksForOneRun() {
        done(1)
        sweepable += song(1).uri
        pass()
        assertEquals(1, runsAsked)
    }

    @Test
    fun noGrantForTheSongNoRun() {
        store.grantAfterLooks = null
        done(1, 2)
        memory.rememberCheck(song(1).uri, stamp, lines)
        sweepable += song(2).uri
        pass()
        assertEquals(0, runsAsked)
    }

    @Test
    fun aSongThatHadItsGrantBeforeThePassIsNoReasonForARun() {
        done(1)
        memory.rememberCheck(song(1).uri, stamp, lines)
        store.granted += song(1).uri
        pass()
        assertEquals(0, runsAsked)
    }

    @Test
    fun theManualModeStartsNothingForStoredResultsAndSuggestions() {
        mode = WriteMode.MANUAL
        done(1, 2)
        memory.rememberCheck(song(1).uri, stamp, lines)
        sweepable += song(2).uri
        pass()
        assertEquals(0, runsAsked)
        assertEquals(emptySet<Uri>(), waits.runWaiting())
    }

    @Test
    fun passRunAndServiceDoNotFeedEachOtherOverThreeRounds() {
        done(1, 2)
        memory.rememberCheck(song(1).uri, stamp, lines)
        sweepable += song(2).uri
        pass()
        assertEquals(1, passes)
        assertEquals(1, runsAsked)
        repeat(3) {
            // The grants went again (the system took them back) before the run and the service
            // wrote: the songs wait once more, and the end of the run and of the service find
            // nothing the last pass did not look at, so no pass starts and no run is asked for.
            store.granted.clear()
            assertEquals(setOf(song(1).uri, song(2).uri), waits.uris())
            endOfRun()
            endOfRun()
        }
        assertEquals(1, passes)
        assertEquals(1, runsAsked)
        assertEquals(1, store.requests.size)
    }

    @Test
    fun aSystemThatRefusesNeitherStartsARunNorAPassAtTheRunsEnd() {
        store.grantAfterLooks = null
        done(1)
        memory.rememberCheck(song(1).uri, stamp, lines)
        pass()
        repeat(3) { endOfRun() }
        assertEquals(1, passes)
        assertEquals(0, runsAsked)
    }

    @Test
    fun theCountOfSongsWaitingForTheAppHoldsTheRefusedSweepSongInTheAutomaticModeOnly() {
        done(1)
        sweepable += song(1).uri
        assertEquals(setOf(song(1).uri), waits.uris())
        mode = WriteMode.MANUAL
        assertEquals(emptySet<Uri>(), waits.uris())
        mode = WriteMode.AUTOMATIC
        store.granted += song(1).uri
        assertEquals(emptySet<Uri>(), waits.uris())
    }
}
