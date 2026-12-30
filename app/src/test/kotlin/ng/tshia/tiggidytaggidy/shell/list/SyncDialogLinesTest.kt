package ng.tshia.tiggidytaggidy.shell.list

import ng.tshia.tiggidytaggidy.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The state table of the "Work on songs now" dialog's lines (review fix F14): the cost of timing
 * only when songs wait for timing; the line about BPM and quality only while the phone is not
 * charging; the floor line in place of the stop line when it is low.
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

    @Test
    fun theCostOfTimingIsSaidOnlyWhenSongsWaitForTiming() {
        assertFalse(R.string.sync_cost in ids(syncLines(idle(0), false, false)))
        assertTrue(R.string.sync_cost in ids(syncLines(idle(3), false, false)))
        assertTrue(R.string.sync_none in ids(syncLines(idle(0), false, false)))
        assertTrue(R.plurals.sync_waiting in ids(syncLines(idle(3), false, false)))
    }

    @Test
    fun theLineAboutBpmAndQualityIsSaidOnlyWhileTheCableIsOut() {
        assertTrue(R.string.sync_quality in ids(syncLines(idle(3), false, false)))
        assertTrue(R.string.sync_bpm in ids(syncLines(idle(3, bpm = true), false, false)))
        for (waiting in listOf(0, 3)) for (bpm in listOf(false, true)) {
            val ids = ids(syncLines(idle(waiting, bpm), false, charging = true))
            assertFalse(R.string.sync_quality in ids)
            assertFalse(R.string.sync_bpm in ids)
        }
    }

    @Test
    fun theLoudnessIsNamedInTheLineWhenItIsOnTheBar() {
        val loud = idle(3).copy(loudnessWanted = true)
        assertTrue(R.string.sync_loudness in ids(syncLines(loud, false, false)))
        val both = idle(3, bpm = true).copy(loudnessWanted = true)
        val lines = ids(syncLines(both, false, false))
        assertTrue(R.string.sync_bpm_loudness in lines)
        assertFalse(R.string.sync_bpm in lines)
        assertFalse(R.string.sync_bpm_loudness in ids(syncLines(both, false, charging = true)))
    }

    @Test
    fun theStopLineIsReplacedByTheFloorLineWhenTheBatteryIsLowAndNotCharging() {
        assertTrue(R.string.sync_stop in ids(syncLines(idle(3), false, false)))
        val low = ids(syncLines(idle(3), true, false))
        assertTrue(R.string.sync_low_battery in low)
        assertFalse(R.string.sync_stop in low)
    }

    @Test
    fun whileARunWorksTheDialogHasOnlyTheLineAboutIt() {
        val lines = ids(syncLines(mainState(), false, false))
        assertEquals(1, lines.size)
    }
}
