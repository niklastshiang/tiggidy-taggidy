package ng.tshia.tiggidytaggidy.shell.owner

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import ng.tshia.tiggidytaggidy.MainActivity
import ng.tshia.tiggidytaggidy.R

/**
 * The notification "n songs have suggestions" (SPEC-suggestions 16): one ordinary notification of
 * its own channel `suggestions`, id [ID], quiet (low importance, the owner can change that in the
 * system's settings, which the app never overrides), no song name in it, the lock-screen visibility
 * left to the system as for the other notices. A tap sends [ACTION_OPEN] to the activity, which
 * opens the list with the filter "With suggestions" (SPEC-app-shell, "The notification"). An
 * [update] is silent and only changes a notification that is up, so one the owner swept away does
 * not come back.
 */
class PlatformSuggestionNotifier(private val context: Context) : SuggestionNotifier {
    private val manager = context.getSystemService(NotificationManager::class.java)

    private fun active() = manager.activeNotifications.firstOrNull { it.id == ID }

    override fun isUp(): Boolean = active() != null

    override fun canShow(): Boolean = mayShow()

    override fun announce(songs: Int): Boolean {
        if (!mayShow()) {
            Log.i(TAG, "the notification cannot be shown (permission or channel switched off)")
            return false
        }
        manager.notify(ID, build(songs, silent = false, shownAt = null))
        return true
    }

    override fun update(songs: Int) {
        val up = active()?.notification ?: return
        val title = context.resources.getQuantityString(R.plurals.list_sugg_title, songs, songs)
        if (up.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() == title) return
        if (!mayShow()) return
        manager.notify(ID, build(songs, silent = true, shownAt = up.`when`))
    }

    override fun cancel() = manager.cancel(ID)

    /**
     * The permission is given, the app's notifications are on and the owner left the channel on.
     */
    private fun mayShow(): Boolean {
        if (
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        // Created only when it is not there: what the owner set for it stays as he set it.
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    context.getString(R.string.channel_suggestions),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL).importance !=
                NotificationManager.IMPORTANCE_NONE
    }

    private fun build(songs: Int, silent: Boolean, shownAt: Long?): Notification {
        val text = context.getString(R.string.notification_suggestions_text)
        val builder =
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(
                    context.resources.getQuantityString(R.plurals.list_sugg_title, songs, songs),
                )
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setSilent(silent)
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
        shownAt?.let { builder.setWhen(it) }
        return builder.build()
    }

    companion object {
        /** The id of the notification (1, 2 and 4 to 6 are the others'). */
        const val ID = 7
        const val CHANNEL = "suggestions"

        /** What the tap sends to the activity. */
        const val ACTION_OPEN = "ng.tshia.tiggidytaggidy.OPEN_SUGGESTIONS"
        private const val TAG = "TiggidyNotice"

        /** Whether [intent] is the tap on the notification. */
        fun opens(intent: Intent?): Boolean =
            intent?.action == ACTION_OPEN &&
                // An intent replayed from the recents after a restart is an ordinary start.
                intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
    }
}
