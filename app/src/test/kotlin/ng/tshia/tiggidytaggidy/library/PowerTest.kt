package ng.tshia.tiggidytaggidy.library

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

@RunWith(RobolectricTestRunner::class)
class PowerTest {
    private fun status(plugged: Int) =
        Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_PLUGGED, plugged)

    // sendStickyBroadcast is deprecated, and warnings are errors; Robolectric still supports it.
    private fun sendSticky(context: Context, intent: Intent) {
        Context::class
            .java
            .getMethod("sendStickyBroadcast", Intent::class.java)
            .invoke(context, intent)
    }

    @Test
    fun everyPlugTypeCounts() {
        listOf(
                BatteryManager.BATTERY_PLUGGED_AC,
                BatteryManager.BATTERY_PLUGGED_USB,
                BatteryManager.BATTERY_PLUGGED_WIRELESS,
                BatteryManager.BATTERY_PLUGGED_DOCK,
            )
            .forEach { assertTrue(isPluggedIn(status(it))) }
    }

    @Test fun zeroMeansUnplugged() = assertFalse(isPluggedIn(status(0)))

    @Test
    fun missingExtraMeansUnplugged() =
        assertFalse(isPluggedIn(Intent(Intent.ACTION_BATTERY_CHANGED)))

    @Test fun noIntentMeansUnplugged() = assertFalse(isPluggedIn(null))

    @Test
    fun readsTheStickyBroadcast() {
        val context = RuntimeEnvironment.getApplication()
        sendSticky(context, status(BatteryManager.BATTERY_PLUGGED_AC))
        assertTrue(readPluggedIn(context))
        sendSticky(context, status(0))
        assertFalse(readPluggedIn(context))
    }

    private fun charge(level: Int?, scale: Int?) =
        Intent(Intent.ACTION_BATTERY_CHANGED).apply {
            level?.let { putExtra(BatteryManager.EXTRA_LEVEL, it) }
            scale?.let { putExtra(BatteryManager.EXTRA_SCALE, it) }
        }

    @Test
    fun theChargeIsLevelOverScaleInWholePercentRoundedDown() {
        assertEquals(20, batteryPercent(charge(20, 100)))
        assertEquals(21, batteryPercent(charge(21, 100)))
        assertEquals(49, batteryPercent(charge(127, 255)))
        assertEquals(100, batteryPercent(charge(255, 255)))
        assertEquals(0, batteryPercent(charge(0, 100)))
        assertEquals(100, batteryPercent(charge(300, 100)))
    }

    @Test
    fun anUnknownChargeReadsAsZeroSoARunThatStopsAtALowChargeStops() {
        assertEquals(0, batteryPercent(null))
        assertEquals(0, batteryPercent(Intent(Intent.ACTION_BATTERY_CHANGED)))
        assertEquals(0, batteryPercent(charge(50, null)))
        assertEquals(0, batteryPercent(charge(null, 100)))
        assertEquals(0, batteryPercent(charge(50, 0)))
    }

    @Test
    fun readsTheChargeFromTheStickyBroadcast() {
        val context = RuntimeEnvironment.getApplication()
        sendSticky(context, charge(37, 100))
        assertEquals(37, readBatteryPercent(context))
    }
}
