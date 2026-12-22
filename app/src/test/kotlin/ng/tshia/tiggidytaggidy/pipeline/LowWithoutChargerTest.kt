package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The rule behind the dialog of "Work on songs now": at the floor or under it, unplugged. */
@RunWith(RobolectricTestRunner::class)
class LowWithoutChargerTest {
    private fun status(percent: Int, plugged: Int) =
        Intent(Intent.ACTION_BATTERY_CHANGED)
            .putExtra(BatteryManager.EXTRA_LEVEL, percent)
            .putExtra(BatteryManager.EXTRA_SCALE, 100)
            .putExtra(BatteryManager.EXTRA_PLUGGED, plugged)

    @Test
    fun theFloorItselfCounts() {
        assertTrue(isLowWithoutCharger(status(LOW_BATTERY_PERCENT, 0)))
        assertTrue(isLowWithoutCharger(status(LOW_BATTERY_PERCENT - 1, 0)))
    }

    @Test
    fun oneAboveTheFloorDoesNot() {
        assertFalse(isLowWithoutCharger(status(LOW_BATTERY_PERCENT + 1, 0)))
    }

    @Test
    fun pluggedInTheChargeDoesNotMatter() {
        assertFalse(isLowWithoutCharger(status(3, BatteryManager.BATTERY_PLUGGED_USB)))
    }

    @Test
    fun aMissingStatusCountsAsEmptyAndUnplugged() {
        assertTrue(isLowWithoutCharger(null))
    }

    @Test
    fun theRealReaderTakesTheStickyStatus() {
        val context = RuntimeEnvironment.getApplication()
        // sendStickyBroadcast is deprecated, and warnings are errors; Robolectric still supports
        // it.
        Context::class
            .java
            .getMethod("sendStickyBroadcast", Intent::class.java)
            .invoke(context, status(15, 0))
        assertEquals(true, readLowWithoutCharger(context))
        Context::class
            .java
            .getMethod("sendStickyBroadcast", Intent::class.java)
            .invoke(context, status(80, 0))
        assertEquals(false, readLowWithoutCharger(context))
    }
}
