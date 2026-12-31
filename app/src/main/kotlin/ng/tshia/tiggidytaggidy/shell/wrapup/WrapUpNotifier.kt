package ng.tshia.tiggidytaggidy.shell.wrapup

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import ng.tshia.tiggidytaggidy.MainActivity
import ng.tshia.tiggidytaggidy.R

/**
 * The one notification of the year (SPEC-wrap-up 15), quiet, in a channel of its own that the owner
 * can switch off. A tap sends [ACTION_OPEN] to the activity, which opens the pages.
 */
class WrapUpNotifier(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    /** Shows it; false when the permission is missing or it is switched off. */
    fun announce(): Boolean {
        if (!mayShow()) return false
        val text = context.getString(R.string.wrap_notice_text)
        manager.notify(
            ID,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.wrap_notice_title))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        0,
                        Intent(context, MainActivity::class.java)
                            .setAction(ACTION_OPEN)
                            .addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                            ),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
                .build(),
        )
        return true
    }

    fun cancel() = manager.cancel(ID)

    private fun mayShow(): Boolean {
        if (
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        // Created only when it is not there: what the owner set for it stays as set.
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    context.getString(R.string.channel_wrap_up),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
        }
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL).importance !=
                NotificationManager.IMPORTANCE_NONE
    }

    companion object {
        /** The id of the notification (1 to 8 are the others'). */
        const val ID = 9
        const val CHANNEL = "wrap_up"

        /** What the tap sends to the activity. */
        const val ACTION_OPEN = "ng.tshia.tiggidytaggidy.OPEN_WRAP_UP"

        /**
         * Whether [intent] is the tap on the notification, and not one replayed from the recents.
         */
        fun opens(intent: Intent?): Boolean =
            intent?.action == ACTION_OPEN &&
                intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
    }
}
