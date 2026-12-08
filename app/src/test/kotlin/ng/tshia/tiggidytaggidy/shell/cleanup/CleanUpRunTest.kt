package ng.tshia.tiggidytaggidy.shell.cleanup

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import ng.tshia.tiggidytaggidy.library.LibraryRun
import ng.tshia.tiggidytaggidy.library.ReplacedLyrics
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The clean-up of several songs (SPEC-lyrics-cleanup 14 to 16). */
@RunWith(RobolectricTestRunner::class)
class CleanUpRunTest {
    private val songs =
        (1..3).map {
            val lyrics = ReplacedLyrics.Plain("one")
            SongToClean(TestRows.uri(it), TestRows.stamp, "Song $it", null, null, listOf(), lyrics)
        }
    private val cleaned = mutableListOf<String>()
    private val seen = mutableListOf<CleanUpState>()
    private val answers = mutableMapOf<String, WriteResult>()
    private var during: suspend (String) -> Unit = {}
    private var aligning = false
    private var runs = 0
    private var signals = 0

    private lateinit var run: CleanUpRun

    private fun runTest(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) = runBlocking {
        run =
            CleanUpRun(
                this,
                {
                    cleaned += it.heading
                    seen += run.state.value
                    during(it.heading)
                    answers[it.heading] ?: WriteResult.WRITTEN
                },
                { aligning },
                { runs++ },
                { signals++ },
            )
        block()
    }

    private suspend fun finish() {
        while (run.state.value is CleanUpState.Running) yield()
    }

    @Test
    fun everySongIsCleanedInOneRunOfItsOwnAndTheProgressNamesIt() = runTest {
        run.start(songs)
        finish()
        assertEquals(listOf("Song 1", "Song 2", "Song 3"), cleaned)
        assertEquals((1..3).map { CleanUpState.Running(it, 3, "Song $it") }, seen)
        assertEquals(CleanUpState.Done(3), run.state.value)
        assertEquals(1, runs)
        assertEquals(1, signals)
        run.seen()
        assertEquals(CleanUpState.Idle, run.state.value)
    }

    @Test
    fun whatCouldNotBeCleanedIsCountedByItsReasonAndTheOthersGoOn() = runTest {
        answers["Song 1"] = WriteResult.CHANGED
        answers["Song 2"] = WriteResult.CHANGED
        run.start(songs)
        finish()
        assertEquals(CleanUpState.Done(1, mapOf(WriteResult.CHANGED to 2)), run.state.value)
    }

    @Test
    fun stoppedItEndsAfterTheSongAtHand() = runTest {
        during = { if (it == "Song 2") run.stop() }
        run.start(songs)
        finish()
        assertEquals(listOf("Song 1", "Song 2"), cleaned)
        assertEquals(CleanUpState.Done(2), run.state.value)
        // Nothing runs: stopping changes nothing.
        run.stop()
        assertEquals(CleanUpState.Done(2), run.state.value)
    }

    @Test
    fun aSecondStartAndAResultSeenTooEarlyChangeNothingWhileItRuns() = runTest {
        during = {
            run.start(songs)
            run.seen()
        }
        run.start(songs.take(2))
        finish()
        assertEquals(listOf("Song 1", "Song 2"), cleaned)
        assertEquals(1, runs)
    }

    @Test
    fun withoutSongsNothingStarts() = runTest {
        run.start(emptyList())
        assertEquals(CleanUpState.Idle, run.state.value)
    }

    @Test
    fun nothingIsDoneWhileTheAlignmentOrTheJobIsAtWork() = runTest {
        aligning = true
        run.start(songs)
        finish()
        assertEquals(CleanUpState.Busy, run.state.value)
        assertNull(run.cleanOne(songs[0]))
        aligning = false
        LibraryRun.inPlaceOfARun {
            run.start(songs)
            finish()
            assertEquals(CleanUpState.Busy, run.state.value)
            assertNull(run.cleanOne(songs[0]))
        }
        assertEquals(emptyList<String>(), cleaned)
        assertEquals(0, runs)
    }

    @Test
    fun aRunOfTheJobCannotBeginBeforeItsEnd() = runTest {
        val gate = CompletableDeferred<Unit>()
        during = { gate.await() }
        run.start(songs.take(1))
        while (cleaned.isEmpty()) yield()
        assertTrue(LibraryRun.isRunning())
        val other = async(start = CoroutineStart.UNDISPATCHED) { LibraryRun.inPlaceOfARun {} }
        assertNull(other.await())
        launch { gate.complete(Unit) }
        finish()
        assertFalse(LibraryRun.isRunning())
    }

    @Test
    fun oneSongFromItsViewIsNoRunOfItsOwn() = runTest {
        assertEquals(WriteResult.WRITTEN, run.cleanOne(songs[0]))
        assertEquals(listOf("Song 1"), cleaned)
        assertEquals(0, runs)
        assertEquals(1, signals)
        assertEquals(CleanUpState.Idle, run.state.value)
    }
}
