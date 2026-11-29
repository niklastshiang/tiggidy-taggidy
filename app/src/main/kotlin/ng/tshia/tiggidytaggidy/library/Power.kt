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
