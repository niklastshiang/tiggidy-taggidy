package ng.tshia.tiggidytaggidy.shell.status

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.JournalCounts
import ng.tshia.tiggidytaggidy.library.RunProgressNow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The section's state holder: nothing before the first read, a fresh state for each reload. */
@RunWith(RobolectricTestRunner::class)
class StatusDetailsControllerTest {
    private var charge = 80
    private var reads = 0

    private val controller by lazy {
        StatusDetailsController(
            CoroutineScope(Dispatchers.Unconfined),
            Dispatchers.Unconfined,
            StatusDetailsReader(
                StatusDetailsSources(
                    StatusSources(
                        runLock = { false },
                        progress = { RunProgressNow(null, 0, null) },
                        pluggedIn = { true },
                        unmetered = { true },
                        workLeft = { 0 },
                        jobs = { emptyList() },
                        lastLooked = { null },
                        batteryPercent = {
                            reads++
                            charge
                        },
                    ),
                    network = { NetworkKind.UNMETERED },
                    unrestricted = { true },
                    networkPermission = { true },
                    interval = { CheckInterval.HOUR_1 },
                    serviceAtWork = { false },
                    journal = { emptyList() },
                    songsLeft = { JournalCounts() },
                    doors = { emptyList() },
                ),
            ),
        )
    }

    @Test
    fun thereIsNothingBeforeTheFirstReloadAndNothingIsReadForIt() {
        assertNull(controller.state.value)
        assertEquals(0, reads)
    }

    @Test
    fun eachReloadReadsTheFactsAgain() {
        controller.reload()
        assertEquals(Known.Value(80), controller.state.value?.phone?.percent)
        charge = 55
        controller.reload()
        assertEquals(Known.Value(55), controller.state.value?.phone?.percent)
        assertEquals(2, reads)
    }

    @Test
    fun theTilesReadingLeavesThePagesStateAsItWas() {
        controller.reload()
        val page = controller.state.value
        assertNull(controller.tile.value)
        charge = 55
        controller.reloadTile()
        assertEquals(page, controller.state.value)
        assertEquals(Known.Value(55), controller.tile.value?.phone?.percent)
        assertEquals(Known.Unknown, controller.tile.value?.left)
        assertEquals(Known.Unknown, controller.tile.value?.workLeft)
        assertEquals(Known.Unknown, controller.tile.value?.waitingForApp)
    }
}
