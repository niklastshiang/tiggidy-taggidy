package ng.tshia.affinityprobe

import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.time.LocalTime

/**
 * A foreground service of the product's type that runs the probe on one thread of its own: it
 * waits `delay` seconds, lets the Rust library restrict the thread and open the session, then
 * computes until `seconds` have passed and reports every ten seconds.
 */
class ProbeService : Service() {
    private var worker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
        if (worker != null || intent == null) return START_NOT_STICKY
        val run = intent.getStringExtra(RUN).orEmpty().filter { it.isLetterOrDigit() }
        val delay = intent.getIntExtra(DELAY, 0)
        val seconds = intent.getIntExtra(SECONDS, 360)
        // The threads the session creates inherit this name, which tells them apart.
        worker = Thread({ probe(run, delay, seconds) }, "probe-pin").apply { start() }
        return START_NOT_STICKY
    }

    private fun probe(run: String, delay: Int, seconds: Int) {
        val file = File(getExternalFilesDir(null), "affinity-$run.txt")
        file.writeText("")
        val start = SystemClock.elapsedRealtime()
        fun since() = (SystemClock.elapsedRealtime() - start) / 1000
        fun report(step: String, lines: String) {
            val head = "[$run] t=${since()}s ${LocalTime.now().withNano(0)} ${state()} $step"
            for (line in lines.trimEnd().lines()) {
                Log.i(ProbeActivity.TAG, "$head | $line")
                file.appendText("$head | $line\n")
            }
        }
        try {
            report("cpus", Native.cpus())
            while (since() < delay) {
                Thread.sleep(5_000)
                report("waiting", "not restricted yet")
            }
            report("open", Native.open("libonnxruntime.so"))
            while (since() < seconds) {
                report("sample", Native.sample(10_000))
            }
            report("close", Native.close())
            report("end", "DONE")
        } catch (e: Exception) {
            report("error", "ERROR $e")
        } catch (e: LinkageError) {
            report("error", "ERROR $e")
        } finally {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    /** The phase, as the system tells it: screen, lock, the activity and the process. */
    private fun state(): String {
        val process = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(process)
        return "screen=${if (getSystemService(PowerManager::class.java).isInteractive) "on" else "off"} " +
            "locked=${getSystemService(KeyguardManager::class.java).isKeyguardLocked} " +
            "activity=${if (ProbeActivity.onScreen) "front" else "back"} " +
            "importance=${process.importance}"
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel("probe", "Probe", NotificationManager.IMPORTANCE_LOW),
            )
        return Notification.Builder(this, "probe")
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setContentTitle("Affinity probe")
            .build()
    }

    companion object {
        const val RUN = "run"
        const val DELAY = "delay"
        const val SECONDS = "seconds"
    }
}
