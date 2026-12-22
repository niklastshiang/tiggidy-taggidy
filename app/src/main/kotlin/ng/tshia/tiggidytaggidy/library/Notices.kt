package ng.tshia.tiggidytaggidy.library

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

/** Shows how far the background job has got. */
interface Progress {
    /**
     * The run holds the lock and has not counted its songs yet (or cannot): [done] songs of its
     * stretch are finished. [handsOver]: it may hand songs over, so the notification shows too.
     */
    fun looking(done: Int, handsOver: Boolean) = Unit

    /** [done] songs of the stretch are finished; [total] is [done] plus what can still be taken. */
    fun update(done: Int, total: Int)

    /** The run is over; the progress goes away. */
    fun clear()
}

/** [Progress] as one ordinary, ongoing, quiet notification (no foreground service). */
class ProgressNotifier(private val context: Context) : Progress {
    private val manager = NotificationManagerCompat.from(context)

    override fun looking(done: Int, handsOver: Boolean) {
        // A run that only brings the queue up to date hands nothing over: no notification.
        if (!handsOver) return
        post(context.getString(R.string.progress_looking)) { setProgress(0, 0, true) }
    }

    override fun update(done: Int, total: Int) {
        val text =
            context.resources.getQuantityString(
                R.plurals.notification_progress_text,
                total,
                done,
                total,
            )
        post(text) { setProgress(total, done, false) }
    }

    private fun post(text: String, bar: NotificationCompat.Builder.() -> Unit) {
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        if (!granted) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.channel_progress),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        val notification: Notification =
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.notification_progress_title))
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .apply(bar)
                .build()
        manager.notify(ID, notification)
    }

    override fun clear() = manager.cancel(ID)

    private companion object {
        const val CHANNEL = "progress"
        const val ID = 1
    }
}

/** Tells the owner that the job is paused because a permission is missing. */
interface PermissionNotice {
    /** Shows the notice naming the [missing] requirements. */
    fun show(missing: List<Requirement>)

    /** The permissions are back; the notice goes away. */
    fun clear()
}

/**
 * [PermissionNotice] as one ordinary notification that opens the app. Without POST_NOTIFICATIONS
 * nothing can be posted, so the pause is only logged; the setup screen shows the state.
 */
class PermissionNotifier(private val context: Context) : PermissionNotice {
    private val manager = NotificationManagerCompat.from(context)

    override fun show(missing: List<Requirement>) {
        val blocking = missing.filter { it.blocksRuns }
        if (blocking.isEmpty()) return
        val names = blocking.joinToString(", ") { context.getString(it.label) }
        val text = context.getString(R.string.notification_paused_text, names)
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        if (!granted) {
            Log.w(TAG, "paused, missing: ${blocking.joinToString(", ") { it.name }}")
            return
        }
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.channel_notices),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val builder =
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.notification_paused_title))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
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
        manager.notify(ID, builder.build())
    }

    override fun clear() = manager.cancel(ID)

    private companion object {
        const val TAG = "TiggidyLibrary"
        const val CHANNEL = "notices"
        const val ID = 2
    }
}
