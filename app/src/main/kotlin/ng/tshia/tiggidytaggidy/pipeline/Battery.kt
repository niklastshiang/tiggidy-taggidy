package ng.tshia.tiggidytaggidy.pipeline

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.appSettingsIntent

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

/** Tells the owner that songs wait because the battery setting is missing (decision 2a). */
interface BatteryNotice {
    /** Shows the notice for [waiting] songs. */
    fun show(waiting: Int)

    /** The setting is made or nothing waits; the notice goes away. */
    fun clear()
}

/**
 * [BatteryNotice] as one ordinary notification in the `notices` channel that opens the app's page
 * in Settings, where Battery is. Without POST_NOTIFICATIONS it is only logged.
 */
class BatteryNotifier(private val context: Context) : BatteryNotice {
    private val manager = NotificationManagerCompat.from(context)

    override fun show(waiting: Int) {
        val title =
            context.resources.getQuantityString(
                R.plurals.notification_battery_title,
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
                .setSmallIcon(R.drawable.ic_launcher_foreground)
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

/**
 * After each run of the job: with songs waiting for alignment and battery optimisation on, the
 * notice says which setting is missing; otherwise it goes away. Returns whether alignment may run
 * (pipeline-6 starts the service only then).
 */
class BatteryCheck(
    private val waiting: () -> Int,
    private val exempt: () -> Boolean,
    private val notice: BatteryNotice,
) {
    /** Updates the notice; true when songs wait and the service may be started. */
    fun update(): Boolean {
        val count = waiting()
        val allowed = exempt()
        if (count > 0 && !allowed) notice.show(count) else notice.clear()
        return count > 0 && allowed
    }
}
