package ng.tshia.tiggidytaggidy.spike.grants

import android.app.ActivityOptions
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.widget.TextView
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

const val TAG = "GrantSpike"
const val DIR = "Music/TiggidySpikeGrants/"

class Row(val uri: Uri, val name: String)

/** The spike's own test files (never another folder), in name order g000.wav, g001.wav, ... */
fun rows(context: Context): List<Row> {
    val out = ArrayList<Row>()
    context.contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
        "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
        arrayOf(DIR),
        "${MediaStore.MediaColumns.DISPLAY_NAME} ASC",
    )?.use {
        while (it.moveToNext()) {
            out += Row(
                android.content.ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it.getLong(0)),
                it.getString(1),
            )
        }
    }
    return out
}

fun modified(context: Context, uri: Uri): Long =
    context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATE_MODIFIED), null, null, null)
        ?.use { if (it.moveToFirst()) it.getLong(0) else -1 } ?: -1

fun hasGrant(context: Context, uri: Uri): Boolean =
    context.checkUriPermission(uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_WRITE_URI_PERMISSION) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED

/** The activity registers itself here while it is alive, for the "batch" command. */
object Host {
    @Volatile var activity: SpikeActivity? = null
    @Volatile var latch: CountDownLatch? = null
    @Volatile var lastResult = Int.MIN_VALUE
}

/**
 * Runs a ";"-separated list of commands. "host" is only written to the log (activity, job, service, shell).
 *  mark TEXT                  a line in the log
 *  sleep MS
 *  req A|B|C FROM TO          one createWriteRequest for rows FROM..TO, sent with ALLOW_ALWAYS (A),
 *                             MODE_BACKGROUND_ACTIVITY_START_ALLOWED (B) or no options (C); then waits up to 5 s for the grant
 *  check FROM TO              how many of the rows the process holds a write grant for (no write)
 *  write FROM TO [rw|w]       opens each row, changes one byte, and reports whether date_modified moved
 *  batch FROM TO              (activity only) startIntentSenderForResult with one createWriteRequest, logs result and time
 *  finish                     (activity only) finish the activity
 *  awake MS                   hold the screen on for MS (wake lock, so that the phone does not lock during long waits)
 *  exit                       Process.killProcess(self)
 */
fun runSeq(context: Context, host: String, seq: String) {
    Log.i(TAG, "SEQ start host=$host pid=${Process.myPid()} seq=$seq")
    val all = rows(context)
    for (raw in seq.split(";")) {
        val c = raw.trim().split(" ")
        if (c[0].isEmpty()) continue
        try {
            when (c[0]) {
                "mark" -> Log.i(TAG, "MARK ${raw.trim()}")
                "sleep" -> Thread.sleep(c[1].toLong())
                "req" -> request(context, host, c[1], all.subList(c[2].toInt(), c[3].toInt() + 1))
                "check" -> {
                    val sub = all.subList(c[1].toInt(), c[2].toInt() + 1)
                    Log.i(TAG, "CHECK host=$host ${c[1]}..${c[2]} grants=${sub.count { hasGrant(context, it.uri) }}/${sub.size}")
                }
                "write" -> write(context, host, all.subList(c[1].toInt(), c[2].toInt() + 1), c.getOrElse(3) { "rw" })
                "batch" -> batch(host, all.subList(c[1].toInt(), c[2].toInt() + 1))
                "finish" -> Host.activity?.runOnUiThread { Host.activity?.finish() }
                "awake" -> {
                    val lock = (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
                        .newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "spike:awake")
                    lock.acquire(c[1].toLong())
                }
                "exit" -> Process.killProcess(Process.myPid())
                else -> Log.w(TAG, "unknown command $raw")
            }
        } catch (e: Exception) {
            Log.w(TAG, "command '$raw' failed on host=$host: $e")
        }
    }
    Log.i(TAG, "SEQ end host=$host")
}

fun request(context: Context, host: String, mode: String, sub: List<Row>) {
    val pi = MediaStore.createWriteRequest(context.contentResolver, sub.map { it.uri })
    val options: Bundle? = when (mode) {
        "A" -> ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS).toBundle()
        "B" -> ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()
        else -> null
    }
    val before = hasGrant(context, sub[0].uri)
    val t0 = SystemClock.elapsedRealtime()
    Log.i(TAG, "REQ host=$host mode=$mode ${sub.first().name}..${sub.last().name} grantBefore=$before")
    try {
        pi.send(context, 0, null, null, null, null, options)
    } catch (e: PendingIntent.CanceledException) {
        Log.w(TAG, "REQ send failed: $e")
        return
    }
    while (SystemClock.elapsedRealtime() - t0 < 5000 && !hasGrant(context, sub[0].uri)) Thread.sleep(100)
    val ok = hasGrant(context, sub[0].uri)
    Log.i(TAG, "REQ host=$host mode=$mode grantAfter=$ok after ${SystemClock.elapsedRealtime() - t0} ms")
}

fun write(context: Context, host: String, sub: List<Row>, openMode: String) {
    var ok = 0
    var fail = 0
    val before = sub.map { modified(context, it.uri) }
    var firstFail: String? = null
    for (row in sub) {
        try {
            context.contentResolver.openFileDescriptor(row.uri, openMode)!!.use { fd ->
                val s = java.io.FileInputStream(fd.fileDescriptor)
                val o = java.io.FileOutputStream(fd.fileDescriptor)
                if (openMode == "rw") {
                    s.channel.position(100)
                    val b = s.read()
                    o.channel.position(100)
                    o.write(b xor 1)
                } else {
                    o.write(1)
                }
            }
            ok++
        } catch (e: Exception) {
            fail++
            if (firstFail == null) firstFail = e.toString().take(160)
        }
    }
    Thread.sleep(1500)
    val moved = sub.indices.count { modified(context, sub[it].uri) > before[it] }
    Log.i(TAG, "WRITE host=$host mode=$openMode ${sub.first().name}..${sub.last().name} ok=$ok fail=$fail dateModifiedMoved=$moved first=$firstFail")
}

/** Waits (up to 60 s) for the dialog-less or dialog result of one request from the visible activity. */
fun batch(host: String, sub: List<Row>) {
    val a = Host.activity ?: run { Log.w(TAG, "BATCH no activity"); return }
    Host.latch = CountDownLatch(1)
    val t0 = SystemClock.elapsedRealtime()
    a.runOnUiThread {
        val pi = MediaStore.createWriteRequest(a.contentResolver, sub.map { it.uri })
        Log.i(TAG, "BATCH send n=${sub.size} from=${sub.first().name}")
        a.startIntentSenderForResult(pi.intentSender, 7, null, 0, 0, 0)
    }
    val done = Host.latch!!.await(60, TimeUnit.SECONDS)
    Log.i(TAG, "BATCH n=${sub.size} done=$done resultCode=${Host.lastResult} (RESULT_OK=-1) after ${SystemClock.elapsedRealtime() - t0} ms")
}

class SpikeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply { text = "Grants spike: driven by adb"; textSize = 24f })
        Host.activity = this
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        Host.activity = this
        handle(intent)
    }

    private fun handle(i: Intent?) {
        i?.getStringExtra("seq")?.let { s -> Thread { runSeq(applicationContext, "activity", s) }.start() }
        i?.getStringExtra("svc")?.let { s ->
            startForegroundService(Intent(this, SpikeService::class.java).putExtra("seq", s))
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        Host.lastResult = resultCode
        Host.latch?.countDown()
    }

    override fun onStart() { super.onStart(); Log.i(TAG, "LIFECYCLE onStart") }
    override fun onStop() { super.onStop(); Log.i(TAG, "LIFECYCLE onStop") }
    override fun onDestroy() {
        super.onDestroy()
        Log.i(TAG, "LIFECYCLE onDestroy finishing=$isFinishing")
        if (Host.activity === this) Host.activity = null
    }
}

class CmdReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val seq = intent.getStringExtra("seq") ?: return
        val delay = intent.getIntExtra("delay", 0)
        val builder = OneTimeWorkRequestBuilder<SpikeWorker>()
            .setInputData(Data.Builder().putString("seq", seq).build())
        // exp=1: expedited work as the app's "Accept all" uses it (cannot be delayed)
        if (intent.getIntExtra("exp", 0) == 1) {
            builder.setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        } else {
            builder.setInitialDelay(delay.toLong(), TimeUnit.SECONDS)
        }
        val req = builder.build()
        WorkManager.getInstance(context).enqueue(req)
        Log.i(TAG, "JOB queued delay=$delay seq=$seq")
    }
}

class SpikeWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        runSeq(applicationContext, "job", inputData.getString("seq") ?: "")
        return Result.success()
    }
}

class SpikeService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("spike", "spike", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "spike").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Grants spike").build()
        startForeground(1, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
        val seq = intent?.getStringExtra("seq") ?: ""
        Thread {
            runSeq(applicationContext, "service", seq)
            stopSelf(startId)
        }.start()
        return START_NOT_STICKY
    }
}
