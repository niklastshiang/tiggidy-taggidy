package ng.tshia.tiggidytaggidy.pipeline

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.appSettingsIntent
import ng.tshia.tiggidytaggidy.library.batteryPercent
import ng.tshia.tiggidytaggidy.library.isPluggedIn

/**
 * Whether battery optimisation is off for the app ("Unrestricted"): only then may the job start the
 * foreground service that aligns (spikes/fgs-speed, decision 1a).
 */
fun readBatteryExempt(context: Context): Boolean =
    context
        .getSystemService(PowerManager::class.java)
        .isIgnoringBatteryOptimizations(
            context.packageName,
        )

/**
 * Whether a run the owner starts now would stop before it begins: the phone is not charging and the
 * charge is [isBatteryLow] (the job hands nothing over, the alignment does not start). Read from
 * the sticky battery status [batteryStatus]; a missing status counts as 0 %, as in the runs.
 */
fun isLowWithoutCharger(batteryStatus: Intent?): Boolean =
    !isPluggedIn(batteryStatus) && isBatteryLow(batteryPercent(batteryStatus))

/** [isLowWithoutCharger] on the real battery status. */
fun readLowWithoutCharger(context: Context): Boolean =
    isLowWithoutCharger(
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)),
    )

/** Tells the owner that songs wait because the battery setting is missing (decision 2a). */
interface BatteryNotice {
    /**
     * Shows the notice for [waiting] songs, [forGenre] of which only wait to be heard for their
     * genre (the rest wait for their alignment).
     */
    fun show(waiting: Int, forGenre: Int = 0)

    /** The setting is made or nothing waits; the notice goes away. */
    fun clear()
}

/**
 * [BatteryNotice] as one ordinary notification in the `notices` channel that opens the app's page
 * in Settings, where Battery is. Without POST_NOTIFICATIONS it is only logged.
 */
class BatteryNotifier(private val context: Context) : BatteryNotice {
    private val manager = NotificationManagerCompat.from(context)

    override fun show(waiting: Int, forGenre: Int) {
        // "Align" is true only while every song waits for its alignment.
        val plural =
            if (forGenre > 0) {
                R.plurals.notification_battery_title_genre
            } else {
                R.plurals.notification_battery_title
            }
        val title =
            context.resources.getQuantityString(
                plural,
                waiting,
                waiting,
            )
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        if (!granted) {
            Log.w(TAG, title)
            return
        }
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.channel_notices),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val text = context.getString(R.string.notification_battery_text)
        val notification =
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        0,
                        appSettingsIntent(context.packageName),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
                .build()
        manager.notify(ID, notification)
    }

    override fun clear() = manager.cancel(ID)

    private companion object {
        const val TAG = "TiggidyPipeline"
        const val CHANNEL = "notices"
        const val ID = 3
    }
}

/** What waits for the service, and whether the battery setting is made. */
data class BatteryState(val align: Int, val genre: Int, val exempt: Boolean)

/**
 * After each run of the job: with songs waiting for alignment or to be heard for their genre and
 * battery optimisation on, the notice says which setting is missing; otherwise it goes away.
 * Returns whether the service may run (pipeline-6 starts it only then).
 */
class BatteryCheck(
    private val waiting: () -> Int,
    private val exempt: () -> Boolean,
    private val notice: BatteryNotice,
    private val genreWaiting: () -> Int = { 0 },
) {
    /** Updates the notice and says what waits. */
    fun state(): BatteryState {
        val state = BatteryState(waiting(), genreWaiting(), exempt())
        if (state.align + state.genre > 0 && !state.exempt) {
            notice.show(state.align + state.genre, state.genre)
        } else {
            notice.clear()
        }
        return state
    }

    /** Updates the notice; true when songs wait and the service may be started. */
    fun update(): Boolean {
        val state = state()
        return state.align + state.genre > 0 && state.exempt
    }
}
