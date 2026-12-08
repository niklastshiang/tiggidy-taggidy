package ng.tshia.tiggidytaggidy.shell.cleanup

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import ng.tshia.tiggidytaggidy.library.WriteResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The page's state holder: what it looks for and when, the ticks, the run. */
@RunWith(RobolectricTestRunner::class)
class CleanUpControllerTest {
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private var index = (1..3).map { songToCleanUp(it) }
    private var looks = 0
    private var aligning = false
    private val cleaned = mutableListOf<String>()
    private val gate = CompletableDeferred<Unit>()

    private val run =
        CleanUpRun(
            scope,
            { song ->
                gate.await()
                cleaned += song.heading
                index = index.filterNot { it.uri == song.uri }
                WriteResult.WRITTEN
            },
            { aligning },
            {},
            {},
        )

    private fun find(): List<SongToClean> {
        looks++
        return index
    }

    private val controller by lazy {
        CleanUpController(scope, Dispatchers.Unconfined, ::find, run)
    }

    private val view
        get() = controller.state.value

    @After fun tearDown() = scope.cancel()

    @Test
    fun itFindsTheSongsWithEveryTickSet() {
        assertEquals(index, view.songs)
        assertEquals(index, view.ticked)
    }

    @Test
    fun comingToTheFrontItLooksAgainAndKeepsTheTicks() {
        controller.tick(songToCleanUp(2).uri, false)
        index = index.drop(1)
        controller.show()
        assertEquals(listOf("Song 2", "Song 3"), view.songs!!.map { it.heading })
        assertEquals(listOf("Song 3"), view.ticked.map { it.heading })
    }

    @Test
    fun onlyTheTickedSongsAreCleanedAndThenItLooksAgain() {
        controller.tick(songToCleanUp(1).uri, false)
        controller.tick(songToCleanUp(2).uri, false)
        controller.tick(songToCleanUp(2).uri, true)
        controller.start()
        // What was found is being changed: neither shown nor looked for meanwhile.
        assertEquals(CleanUpState.Running(1, 2, "Song 2"), view.run)
        assertNull(view.songs)
        val before = looks
        controller.show()
        assertEquals(before, looks)
        gate.complete(Unit)
        assertEquals(listOf("Song 2", "Song 3"), cleaned)
        assertEquals(CleanUpState.Done(2), view.run)
        assertEquals(listOf("Song 1"), view.songs!!.map { it.heading })
        assertEquals(emptyList<SongToClean>(), view.ticked)
    }

    @Test
    fun stoppedItEndsAfterTheSongAtHand() {
        controller.start()
        controller.stop()
        gate.complete(Unit)
        assertEquals(listOf("Song 1"), cleaned)
        assertEquals(CleanUpState.Done(1), view.run)
    }

    @Test
    fun openedAnewTheTicksAreSetAndTheOldResultIsGone() {
        gate.complete(Unit)
        controller.tick(songToCleanUp(1).uri, false)
        controller.start()
        assertEquals(CleanUpState.Done(2), view.run)
        controller.open()
        assertEquals(CleanUpState.Idle, view.run)
        assertEquals(listOf("Song 1"), view.ticked.map { it.heading })
    }

    @Test
    fun openedAnewWhileItRunsItStillShowsTheRun() {
        controller.start()
        controller.open()
        assertEquals(CleanUpState.Running(1, 3, "Song 1"), view.run)
        gate.complete(Unit)
    }

    @Test
    fun duringTheAlignmentNothingIsCleanedAndTheSongsStay() {
        aligning = true
        controller.start()
        assertEquals(CleanUpState.Busy, view.run)
        assertEquals(index, view.songs)
        assertEquals(emptyList<String>(), cleaned)
    }
}
