package ng.tshia.tiggidytaggidy.shell.list

import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.pipeline.RequestReach
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The state table of the "Start now" dialog's lines (SPEC-start-now 2): each line only while it is
 * true.
 */
@RunWith(RobolectricTestRunner::class)
class SyncDialogLinesTest {
    @Test
    fun aPullAsksOnlyWhereItCostsBatteryOrSomethingWorks() {
        fun asks(
            state: ListState,
            working: Boolean = false,
            low: Boolean = false,
            charging: Boolean = false,
        ) = pullAsksFirst(state, working, low, charging)
        assertFalse(asks(idle(0)))
        assertFalse(asks(idle(0), charging = true))
        assertTrue(asks(idle(3)))
        assertFalse(asks(idle(3), charging = true))
        assertTrue(asks(idle(0), low = true))
        assertTrue(asks(idle(0), working = true, charging = true))
        assertTrue(asks(mainState(), charging = true))
    }

    private fun ids(lines: List<SyncLine>) = lines.map {
        when (it) {
            is SyncLine.Str -> it.text
            is SyncLine.Count -> it.text
        }
    }

    private fun idle(waiting: Int, bpm: Boolean = false) =
        mainState().copy(progress = null, waitingForAlignment = waiting, bpmWanted = bpm)

    private fun lines(
        state: ListState,
        low: Boolean = false,
        charging: Boolean = false,
        reach: RequestReach = RequestReach.UNMETERED,
    ) = ids(syncLines(state, low, charging, reach))

    @Test
    fun atTheChargerOnWifiWithNoSongWaitingOneLineIsEnough() {
        assertEquals(listOf(R.string.sync_what), lines(idle(0), charging = true))
        assertEquals(
            listOf(R.string.sync_what, R.plurals.sync_waiting),
            lines(idle(3), charging = true),
        )
    }

    @Test
    fun theBatteryLineIsSaidOnlyWhileTheCableIsOutAndNamesWhatIsLeftOut() {
        val table =
            mapOf(
                (false to false) to R.string.sync_quality,
                (true to false) to R.string.sync_bpm,
                (false to true) to R.string.sync_loudness,
                (true to true) to R.string.sync_bpm_loudness,
            )
        for ((wanted, line) in table) for (waiting in listOf(0, 3)) {
            val state = idle(waiting, wanted.first).copy(loudnessWanted = wanted.second)
            assertEquals(listOf(line), lines(state).filter { it in table.values })
            assertEquals(
                emptyList<Int>(),
                lines(state, charging = true).filter { it in table.values },
            )
        }
    }

    @Test
    fun theNetworkLineIsSaidOnlyWithoutANetworkWithoutALimit() {
        val network =
            setOf(R.string.sync_metered_off, R.string.sync_metered_on, R.string.sync_offline)
        fun line(allowed: Boolean, reach: RequestReach) =
            lines(idle(3).copy(manualMetered = allowed), reach = reach).filter { it in network }
        assertEquals(emptyList<Int>(), line(false, RequestReach.UNMETERED))
        assertEquals(emptyList<Int>(), line(true, RequestReach.UNMETERED))
        assertEquals(listOf(R.string.sync_metered_off), line(false, RequestReach.METERED))
        assertEquals(listOf(R.string.sync_metered_on), line(true, RequestReach.METERED))
        assertEquals(listOf(R.string.sync_metered_off), line(false, RequestReach.NONE))
        assertEquals(listOf(R.string.sync_offline), line(true, RequestReach.NONE))
    }

    @Test
    fun atTheFloorWithoutTheChargerOnlyTheFloorLineIsSaid() {
        assertEquals(
            listOf(R.string.sync_low_battery),
            lines(idle(3), low = true, reach = RequestReach.NONE),
        )
    }

    @Test
    fun withTheLyricsOffTheBarTheFirstLineDoesNotPromiseThem() {
        val lines = lines(idle(0).copy(lyricsWanted = false), charging = true)
        assertEquals(listOf(R.string.sync_no_lyrics), lines)
    }

    @Test
    fun whileARunWorksTheDialogHasOnlyTheLineAboutIt() {
        val lines = lines(mainState(), reach = RequestReach.NONE)
        assertEquals(1, lines.size)
    }
}
