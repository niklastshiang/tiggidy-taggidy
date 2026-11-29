package ng.tshia.tiggidytaggidy.debug

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import ng.tshia.tiggidytaggidy.R

private const val CHANNEL = "model-bench"
private const val NOTIFICATION_ID = 4711

/**
 * Debug only: the foreground service (type mediaProcessing) a job tries to start in `fgs` mode. It
 * runs one bench case on its own thread and logs the usual result line and the cpuset around it.
 */
open class ModelBenchService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Model bench", NotificationManager.IMPORTANCE_LOW),
        )
        val notification =
            Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Model bench running")
                .build()
        try {
            enterForeground(notification)
        } catch (e: IllegalStateException) {
            Log.i(MODELS_TAG, formatFgsStartLine(e))
            stopSelf()
            return START_NOT_STICKY
        }
        val caseName = intent?.getStringExtra(EXTRA_CASE)
        val lean = intent?.getBooleanExtra(EXTRA_LEAN, false) ?: false
        val filesDir = applicationContext.filesDir
        Thread {
            runFgsBench(filesDir, caseName, lean, android.os.Process.myTid())
            finish()
        }
            .start()
        return START_NOT_STICKY
    }

    /** The one call the system may refuse; a seam for tests. */
    internal open fun enterForeground(notification: Notification) =
        startForeground(
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING,
        )

    /** The system ends a mediaProcessing service after its time limit; stop at once. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.i(MODELS_TAG, "mode=fgs timeout startId=$startId type=$fgsType")
        finish()
    }

    private fun finish() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        private const val EXTRA_CASE = "case"
        private const val EXTRA_LEAN = "lean"

        /** The intent that starts the service for [caseName]. */
        fun intent(context: Context, caseName: String?, lean: Boolean): Intent =
            Intent(context, ModelBenchService::class.java)
                .putExtra(EXTRA_CASE, caseName)
                .putExtra(EXTRA_LEAN, lean)
    }
}
