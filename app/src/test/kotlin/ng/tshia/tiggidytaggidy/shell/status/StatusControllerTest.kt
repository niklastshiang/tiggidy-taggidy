package ng.tshia.tiggidytaggidy.shell.status

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import ng.tshia.tiggidytaggidy.library.RunProgressNow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
                    lookups = { LookupsNow.ALLOWED },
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
        controller.watch(true)
        assertEquals("one reading when it comes to the front", 3, reads)
        triggers.tryEmit(Unit)
        assertEquals(4, reads)
        assertEquals(StatusCardState.Done(null, null), controller.state.value)
    }

    @Test
    fun aRunsSignalsAreNotReadWhileNoScreenIsStartedAndOneReadingFollowsTheReturn() {
        // Review fix F7: the triggers (a run's end, its progress once a second) are listened to
        // only while the list is started; the controller lives as long as the process.
        controller.listChanged(songsPresent = true, blocked = false, timing = false)
        assertEquals(1, reads)
        triggers.tryEmit(Unit)
        triggers.tryEmit(Unit)
        assertEquals("never watched: nothing is read", 1, reads)

        controller.watch(true)
        assertEquals("one reading on the way in", 2, reads)
        triggers.tryEmit(Unit)
        assertEquals(3, reads)

        controller.watch(false)
        repeat(5) { triggers.tryEmit(Unit) }
        assertEquals("stopped: no reading, however many signals", 3, reads)

        controller.watch(false)
        controller.watch(true)
        controller.watch(true)
        assertEquals("one reading on the return, not two", 4, reads)
    }

    @Test
    fun theReadingRunsOnTheIoDispatcherNotOnTheCallersThread() {
        val io = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "status-io") }
        val seen = java.util.concurrent.CopyOnWriteArrayList<String>()
        val done = java.util.concurrent.CountDownLatch(1)
        try {
            val own =
                StatusController(
                    CoroutineScope(Dispatchers.Unconfined),
                    io.asCoroutineDispatcher(),
                    StatusReader(
                        StatusSources(
                            runLock = { false },
                            progress = { RunProgressNow(null, 0, null) },
                            pluggedIn = {
                                seen += Thread.currentThread().name
                                done.countDown()
                                false
                            },
                            lookups = { LookupsNow.ALLOWED },
                            workLeft = { 0 },
                            jobs = { emptyList() },
                            lastLooked = { null },
                        ) {
                            1_000L
                        },
                    ),
                    { 1_000L },
                    triggers,
                )
            own.listChanged(songsPresent = true, blocked = false, timing = false)
            assertTrue("the read ended", done.await(10, java.util.concurrent.TimeUnit.SECONDS))
            assertEquals(1, seen.size)
            assertTrue(seen.single(), seen.single().startsWith("status-io"))
        } finally {
            io.shutdown()
            assertTrue(io.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS))
        }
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
