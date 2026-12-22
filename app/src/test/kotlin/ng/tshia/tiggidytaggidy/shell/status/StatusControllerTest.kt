package ng.tshia.tiggidytaggidy.shell.status

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import ng.tshia.tiggidytaggidy.library.RunProgressNow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The card's state holder: what it reads, when, and that a failing read is "cannot tell". */
@RunWith(RobolectricTestRunner::class)
class StatusControllerTest {
    private var reads = 0
    private var workLeft: () -> Int = { 0 }
    private val triggers = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val controller by lazy {
        StatusController(
            CoroutineScope(Dispatchers.Unconfined),
            Dispatchers.Unconfined,
            StatusReader(
                StatusSources(
                    runLock = { false },
                    progress = { RunProgressNow(null, 0, null) },
                    pluggedIn = {
                        reads++
                        false
                    },
                    unmetered = { true },
                    workLeft = { workLeft() },
                    jobs = { emptyList() },
                    lastLooked = { null },
                ) {
                    1_000L
                },
            ),
            { 1_000L },
            triggers,
        )
    }

    @Test
    fun thereIsNoCardBeforeTheListSaysWhatItHolds() {
        assertNull(controller.state.value)
        assertEquals(0, reads)
    }

    @Test
    fun aListWithoutSongsHasNoCardAndReadsNothing() {
        controller.listChanged(songsPresent = false, blocked = false, timing = false)
        assertNull(controller.state.value)
        assertEquals(0, reads)
    }

    @Test
    fun theCardShowsTheStateOfTheFactsAsSoonAsTheListHasSongs() {
        workLeft = { 3 }
        controller.listChanged(songsPresent = true, blocked = false, timing = false)
        assertEquals(StatusCardState.WaitingForCharger(3, false), controller.state.value)
        controller.listChanged(songsPresent = true, blocked = true, timing = false)
        assertEquals(StatusCardState.Paused, controller.state.value)
        controller.listChanged(songsPresent = true, blocked = false, timing = true)
        assertEquals(StatusCardState.Timing, controller.state.value)
        controller.listChanged(songsPresent = false, blocked = false, timing = false)
        assertNull(controller.state.value)
    }

    @Test
    fun theSameListFactsAreNotReadAgainButARefreshAndATriggerReadAgain() {
        controller.listChanged(songsPresent = true, blocked = false, timing = false)
        assertEquals(1, reads)
        controller.listChanged(songsPresent = true, blocked = false, timing = false)
        assertEquals(1, reads)
        workLeft = { 5 }
        controller.refresh()
        assertEquals(2, reads)
        assertEquals(StatusCardState.WaitingForCharger(5, false), controller.state.value)
        workLeft = { 0 }
        triggers.tryEmit(Unit)
        assertEquals(3, reads)
        assertEquals(StatusCardState.Done(null, null), controller.state.value)
    }

    @Test
    fun aSourceThatThrowsGivesCannotTellAndTheCardRecoversWithTheNextRead() {
        workLeft = { error("the queue cannot be read") }
        controller.listChanged(songsPresent = true, blocked = false, timing = false)
        assertEquals(StatusCardState.CannotTell, controller.state.value)
        workLeft = { 0 }
        controller.refresh()
        assertEquals(StatusCardState.Done(null, null), controller.state.value)
    }
}
