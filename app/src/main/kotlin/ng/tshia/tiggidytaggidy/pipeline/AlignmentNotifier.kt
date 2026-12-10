package ng.tshia.tiggidytaggidy.pipeline

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ng.tshia.tiggidytaggidy.R

/**
 * [AlignmentNotice] as the foreground service's notification (channel `alignment`, quiet, ongoing,
 * id [ID]): "Aligning lyrics: <title> (<n> of <m>)" with a progress bar and a Cancel action that
 * sends [cancel]. A model problem and a stop at a low charge are separate notices in the `notices`
 * channel; the latter goes away when the service starts again. Without POST_NOTIFICATIONS the
 * system still shows the service's notification in the task manager; the notices are then only
 * logged.
 */
class AlignmentNotifier(private val context: Context, private val cancel: PendingIntent) :
    AlignmentNotice {
    private val manager = NotificationManagerCompat.from(context)
    private var title = ""

    /** The notification the service starts in the foreground with, before the first song. */
    fun starting(): Notification {
        manager.cancel(LOW_BATTERY_ID)
        return build(context.getString(R.string.notification_aligning), 0, 0)
    }

    override fun aligning(title: String, n: Int, m: Int, uri: String) {
        this.title = context.getString(R.string.notification_aligning_song, title, n, m)
        post(build(this.title, 0, 0))
    }

    override fun hearing(title: String, n: Int, m: Int, uri: String) {
        this.title = context.getString(R.string.notification_hearing_song, title, n, m)
        post(build(this.title, 0, 0))
    }

    override fun progress(done: Int, total: Int) = post(build(title, done, total))

    override fun modelProblem(reason: String) {
        val text = context.getString(R.string.notification_models_text, reason)
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        if (!granted) {
            Log.w(TAG, text)
            return
        }
        manager.createNotificationChannel(
            NotificationChannel(
                NOTICES,
                context.getString(R.string.channel_notices),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        manager.notify(
            MODEL_ID,
            NotificationCompat.Builder(context, NOTICES)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(context.getString(R.string.notification_models_title))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .build(),
        )
    }

    override fun batteryLow(waiting: Int) {
        val title = context.getString(R.string.notification_low_battery_title, LOW_BATTERY_PERCENT)
        val text =
            context.resources.getQuantityString(
                R.plurals.notification_low_battery_text,
                waiting,
                waiting,
            )
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        if (!granted) {
            Log.w(TAG, text)
            return
        }
        manager.createNotificationChannel(
            NotificationChannel(
                NOTICES,
                context.getString(R.string.channel_notices),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val builder =
            NotificationCompat.Builder(context, NOTICES)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            builder.setContentIntent(
                PendingIntent.getActivity(
                    context,
                    0,
                    it,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
        }
        manager.notify(LOW_BATTERY_ID, builder.build())
    }

    override fun clear() = manager.cancel(ID)

    private fun build(title: String, done: Int, total: Int): Notification {
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.channel_alignment),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(total, done, total == 0)
            .addAction(0, context.getString(R.string.notification_cancel), cancel)
            .build()
    }

    private fun post(notification: Notification) {
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        if (granted) manager.notify(ID, notification)
    }

    companion object {
        /** The id of the service's notification. */
        const val ID = 4
        private const val MODEL_ID = 5

        /** The id of the notice "alignment paused at 20 % battery". */
        const val LOW_BATTERY_ID = 6
        private const val CHANNEL = "alignment"
        private const val NOTICES = "notices"
        private const val TAG = "TiggidyPipeline"
    }
}
