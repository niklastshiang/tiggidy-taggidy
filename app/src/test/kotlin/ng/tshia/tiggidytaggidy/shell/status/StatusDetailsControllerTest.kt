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
    private var left = 3
    private var counts = 0
    private var now = 0L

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
                        lookups = { LookupsNow.ALLOWED },
                        workLeft = {
                            counts++
                            left
                        },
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
            clock = { now },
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
    fun theOpenPageCountsTheSongsLeftOnlyNowAndThen() {
        controller.reload()
        left = 2
        charge = 55
        now = COUNT_EVERY_MS - 1
        controller.follow()
        assertEquals(1, counts)
        assertEquals(Known.Value(3), controller.state.value?.workLeft)
        assertEquals(Known.Value(JournalCounts()), controller.state.value?.left)
        assertEquals(Known.Value(55), controller.state.value?.phone?.percent)
        now = COUNT_EVERY_MS
        controller.follow()
        assertEquals(2, counts)
        assertEquals(Known.Value(2), controller.state.value?.workLeft)
        now += COUNT_EVERY_MS - 1
        controller.follow()
        assertEquals(2, counts)
    }

    @Test
    fun aPageThatComesToTheFrontIsCountedAtOnce() {
        controller.reload()
        left = 2
        controller.reload()
        assertEquals(Known.Value(2), controller.state.value?.workLeft)
    }

    @Test
    fun followingBeforeTheFirstCountCounts() {
        controller.follow()
        assertEquals(Known.Value(3), controller.state.value?.workLeft)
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
