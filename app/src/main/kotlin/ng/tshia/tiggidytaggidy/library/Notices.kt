package ng.tshia.tiggidytaggidy.library

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ng.tshia.tiggidytaggidy.R

/** Shows how far the background job has got. */
interface Progress {
    /** [done] songs are finished in this run, [left] are still queued. */
    fun update(done: Int, left: Int)

    /** The run is over; the progress goes away. */
    fun clear()
}

/** [Progress] as one ordinary, ongoing, quiet notification (no foreground service). */
class ProgressNotifier(private val context: Context) : Progress {
    private val manager = NotificationManagerCompat.from(context)

    override fun update(done: Int, left: Int) {
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        if (!granted) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Progress", NotificationManager.IMPORTANCE_LOW),
        )
        val notification: Notification =
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Tagging songs")
                .setContentText("$done done, $left left")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()
        manager.notify(ID, notification)
    }

    override fun clear() = manager.cancel(ID)

    private companion object {
        const val CHANNEL = "progress"
        const val ID = 1
    }
}
