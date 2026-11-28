// library-1: throwaway spike. Answers SPEC-library's open question on the owner's phone:
// (a) background write without a dialog, (b) foreground service from the job, (c) .lrc creation,
// (d) the content-URI trigger, (e) audio in Download/ in MediaStore.Audio.
// It writes only to files whose name starts with "tiggidy-spike", and writes back the byte
// it read, so no song changes. Every observation goes to spike.log and to logcat (tag TiggidySpike).
package ng.tshia.tiggidytaggidy.spike

import android.Manifest
import android.app.Activity
import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private const val TAG = "TiggidySpike"
private const val CHANNEL = "spike"
private const val PREFIX = "tiggidy-spike"

fun log(context: Context, line: String) {
    val stamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date())
    Log.i(TAG, line)
    File(context.filesDir, "spike.log").appendText("$stamp $line\n")
}

fun channel(context: Context) {
    context.getSystemService(NotificationManager::class.java)
        .createNotificationChannel(NotificationChannel(CHANNEL, "Spike", NotificationManager.IMPORTANCE_LOW))
}

fun notification(context: Context, text: String): Notification =
    Notification.Builder(context, CHANNEL)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle("Tiggidy spike")
        .setContentText(text)
        .build()

data class Row(val uri: Uri, val path: String, val name: String, val mime: String, val pending: Int, val generation: Long)

/** (e) Audio rows above a generation, wherever they lie. */
fun audioRowsSince(context: Context, generation: Long): List<Row> {
    val rows = mutableListOf<Row>()
    val projection = arrayOf(
        MediaStore.Audio.Media._ID, MediaStore.Audio.Media.RELATIVE_PATH, MediaStore.Audio.Media.DISPLAY_NAME,
        MediaStore.Audio.Media.MIME_TYPE, MediaStore.Audio.Media.IS_PENDING, MediaStore.Audio.Media.GENERATION_ADDED,
    )
    val uri = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    val args = Bundle().apply {
        putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.Audio.Media.GENERATION_ADDED} > ?")
        putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf(generation.toString()))
        putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
    }
    context.contentResolver.query(uri, projection, args, null)?.use { c ->
        while (c.moveToNext()) {
            rows += Row(
                Uri.withAppendedPath(uri, c.getLong(0).toString()), c.getString(1) ?: "", c.getString(2) ?: "",
                c.getString(3) ?: "", c.getInt(4), c.getLong(5),
            )
        }
    }
    return rows
}

/** Opens the song "rw" and writes back its first byte; true if the write went through. */
fun tryWrite(context: Context, uri: Uri): Boolean =
    try {
        context.contentResolver.openFileDescriptor(uri, "rw")!!.use { pfd ->
            java.io.FileInputStream(pfd.fileDescriptor).channel.use { ch ->
                val b = java.nio.ByteBuffer.allocate(1)
                ch.read(b, 0)
                b.flip()
                java.io.FileOutputStream(pfd.fileDescriptor).channel.use { out -> out.write(b, 0) }
            }
        }
        true
    } catch (e: SecurityException) {
        log(context, "write: SecurityException ${e.message}")
        false
    }

/** (a) From wherever this is called: a write request for one song, sent without an activity. */
suspend fun backgroundWriteTest(context: Context, row: Row) {
    log(context, "(a) write before request: ${tryWrite(context, row.uri)}")
    val pi = MediaStore.createWriteRequest(context.contentResolver, listOf(row.uri))
    try {
        val options = ActivityOptions.makeBasic()
            .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        pi.send(context, 0, null, null, null, null, options.toBundle())
        log(context, "(a) PendingIntent sent")
    } catch (e: Exception) {
        log(context, "(a) send failed: ${e.javaClass.simpleName} ${e.message}")
    }
    repeat(10) { i ->
        delay(1000)
        if (tryWrite(context, row.uri)) {
            log(context, "(a) write after request OK after ${i + 1} s")
            return
        }
    }
    log(context, "(a) write after request still refused after 10 s")
}

/** (c) A .lrc next to the song, through the media index. */
fun lrcTest(context: Context, row: Row) {
    val base = row.name.substringBeforeLast('.')
    val inDownload = row.path.startsWith("Download/")
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "$base.lrc")
        put(MediaStore.MediaColumns.RELATIVE_PATH, row.path)
        put(MediaStore.MediaColumns.MIME_TYPE, "application/lrc")
    }
    val collection = if (inDownload) MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    else MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    try {
        val uri = context.contentResolver.insert(collection, values)!!
        context.contentResolver.openOutputStream(uri)!!.use { it.write("[00:00.00]Tiggidy spike\n".toByteArray()) }
        log(context, "(c) .lrc created in ${row.path} via ${if (inDownload) "Downloads" else "Files"}: $uri")
    } catch (e: Exception) {
        log(context, "(c) .lrc in ${row.path} failed: ${e.javaClass.simpleName} ${e.message}")
    }
}

class TriggerWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val prefs = ctx.getSharedPreferences("spike", Context.MODE_PRIVATE)
        log(ctx, "(d) job ran; triggered URIs: ${triggeredContentUris.size} ${triggeredContentUris.take(3)}")
        // (b) variant 2: WorkManager's own foreground service of type mediaProcessing.
        try {
            setForeground(ForegroundInfo(2, notification(ctx, "job in foreground"), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING))
            log(ctx, "(b2) setForeground(mediaProcessing) OK")
        } catch (e: Exception) {
            log(ctx, "(b2) setForeground failed: ${e.javaClass.simpleName} ${e.message}")
        }
        // (b) variant 1: our own service.
        try {
            ctx.startForegroundService(Intent(ctx, SpikeService::class.java))
            log(ctx, "(b1) startForegroundService called")
        } catch (e: Exception) {
            log(ctx, "(b1) startForegroundService failed: ${e.javaClass.simpleName} ${e.message}")
        }
        // (b) variant 3: an expedited job, started from here, tries the service.
        WorkManager.getInstance(ctx).enqueue(
            OneTimeWorkRequestBuilder<ExpeditedProbe>()
                .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build(),
        )
        val since = prefs.getLong("generation", 0)
        val rows = audioRowsSince(ctx, since)
        log(ctx, "(e) ${rows.size} audio rows above generation $since")
        for (r in rows.filter { it.name.startsWith(PREFIX) || it.path.startsWith("Download/") }.take(20)) {
            log(ctx, "(e) new audio: ${r.path}${r.name} ${r.mime} pending=${r.pending} gen=${r.generation}")
        }
        for (r in rows.filter { it.name.startsWith(PREFIX) && it.pending == 0 }) {
            backgroundWriteTest(ctx, r)
            lrcTest(ctx, r)
        }
        // (c) in Music/: the media-index rule for application/lrc, without a song next to it.
        if (!prefs.getBoolean("musicLrcDone", false)) {
            lrcTest(ctx, Row(Uri.EMPTY, "Music/TiggidySpike/", "probe.mp3", "audio/mpeg", 0, 0))
            prefs.edit().putBoolean("musicLrcDone", true).apply()
        }
        rows.maxOfOrNull { it.generation }?.let { prefs.edit().putLong("generation", it).apply() }
        arm(ctx)
        return Result.success()
    }

    companion object {
        fun arm(context: Context) {
            val prefs = context.getSharedPreferences("spike", Context.MODE_PRIVATE)
            if (!prefs.contains("generation")) {
                val generation = MediaStore.getGeneration(context, MediaStore.VOLUME_EXTERNAL_PRIMARY)
                prefs.edit().putLong("generation", generation).apply()
                log(context, "(e) generation stored at arming: $generation")
            }
            val constraints = Constraints.Builder()
                .addContentUriTrigger(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true)
                .setRequiresCharging(true)
                .setRequiredNetworkType(NetworkType.UNMETERED)
                .build()
            val request = OneTimeWorkRequestBuilder<TriggerWorker>().setConstraints(constraints).build()
            WorkManager.getInstance(context).enqueueUniqueWork("trigger", ExistingWorkPolicy.REPLACE, request)
            log(context, "(d) job armed (charging, unmetered, trigger on audio)")
        }
    }
}

class ExpeditedProbe(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun getForegroundInfo() =
        ForegroundInfo(3, notification(applicationContext, "expedited"), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        log(ctx, "(b3) expedited job ran")
        try {
            ctx.startForegroundService(Intent(ctx, SpikeService::class.java))
            log(ctx, "(b3) startForegroundService from the expedited job called")
        } catch (e: Exception) {
            log(ctx, "(b3) startForegroundService from the expedited job failed: ${e.javaClass.simpleName} ${e.message}")
        }
        return Result.success()
    }
}

class SpikeService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForeground(1, notification(this, "own service"), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
            log(this, "(b1) own service in foreground (mediaProcessing) OK")
        } catch (e: Exception) {
            log(this, "(b1) own service startForeground failed: ${e.javaClass.simpleName} ${e.message}")
        }
        stopSelf()
        return START_NOT_STICKY
    }
}

class SpikeActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var logView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        channel(this)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 96, 32, 32) }
        status = TextView(this)
        logView = TextView(this).apply { textSize = 11f; setTextIsSelectable(true) }
        fun button(label: String, action: () -> Unit) =
            column.addView(Button(this).apply { text = label; setOnClickListener { action(); refresh() } })
        column.addView(status)
        button("1. Ask runtime permissions") {
            requestPermissions(arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.ACCESS_MEDIA_LOCATION, Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        button("2. Open 'Media management apps'") {
            startActivity(Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA, Uri.parse("package:$packageName")))
        }
        button("3. Arm the job, then leave the app") { TriggerWorker.arm(this) }
        button("Control: write request from the open app") {
            val row = audioRowsSince(this, 0).firstOrNull { it.name.startsWith(PREFIX) }
            if (row == null) log(this, "control: no $PREFIX file found")
            else {
                log(this, "control: write before request: ${tryWrite(this, row.uri)}")
                startIntentSenderForResult(MediaStore.createWriteRequest(contentResolver, listOf(row.uri)).intentSender, 7, null, 0, 0, 0)
            }
        }
        button("Clear log") { File(filesDir, "spike.log").delete() }
        column.addView(logView)
        setContentView(ScrollView(this).apply { addView(column) })
        log(this, "device: ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), build ${Build.DISPLAY}")
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == 7) {
            log(this, "control: write request result ${if (resultCode == RESULT_OK) "OK" else "refused"}")
            val row = audioRowsSince(this, 0).firstOrNull { it.name.startsWith(PREFIX) }
            if (row != null) log(this, "control: write after request: ${tryWrite(this, row.uri)}")
        }
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        status.text = "READ_MEDIA_AUDIO ${granted(Manifest.permission.READ_MEDIA_AUDIO)}\n" +
            "ACCESS_MEDIA_LOCATION ${granted(Manifest.permission.ACCESS_MEDIA_LOCATION)}\n" +
            "POST_NOTIFICATIONS ${granted(Manifest.permission.POST_NOTIFICATIONS)}\n" +
            "MANAGE_MEDIA ${MediaStore.canManageMedia(this)}"
        logView.text = File(filesDir, "spike.log").takeIf { it.exists() }?.readText() ?: "(no log yet)"
    }
}
