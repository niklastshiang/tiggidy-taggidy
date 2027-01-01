package ng.tshia.tiggidytaggidy.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import ng.tshia.tiggidytaggidy.R

/** The notification that leads to Android's question about an update (SPEC-auto-update 8). */
internal class UpdateNotifier(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    /** Says that [release] is there; a tap opens [question]. */
    fun show(release: Release, question: Intent) {
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        if (!granted) {
            Log.w(TAG, "Android asks about ${release.number}, and nobody can be told")
            return
        }
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.channel_notices),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val tap =
            PendingIntent.getActivity(
                context,
                ID,
                question,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val text = context.getString(R.string.updates_notice_text)
        manager.notify(
            ID,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.updates_found, "${release.number}"))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(tap)
                .build(),
        )
    }

    fun cancel() = manager.cancel(ID)

    companion object {
        /** The id of the notification (1 to 9 are the others'). */
        const val ID = 10

        /** The channel of what needs the owner, as `PermissionNotifier` makes it. */
        private const val CHANNEL = "notices"
    }
}
