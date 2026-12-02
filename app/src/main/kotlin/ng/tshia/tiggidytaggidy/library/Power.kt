package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/** True when the battery status says any power source is plugged in (AC, USB, wireless, dock). */
fun isPluggedIn(batteryStatus: Intent?): Boolean =
    batteryStatus != null && batteryStatus.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0

/** Reads the plug state from the sticky battery broadcast. */
fun readPluggedIn(context: Context): Boolean =
    isPluggedIn(context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))

/**
 * The charge in whole percent from the battery status (level over scale, rounded down); 0 when the
 * status is missing or does not say, so that a run that stops at a low charge stops rather than
 * guesses.
 */
fun batteryPercent(batteryStatus: Intent?): Int {
    val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    return if (level < 0 || scale <= 0) 0 else (level * 100 / scale).coerceIn(0, 100)
}

/** Reads the charge from the sticky battery broadcast. */
fun readBatteryPercent(context: Context): Int =
    batteryPercent(context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
