// proc-fd: throwaway spike. SPEC-tags decision 1C: Kotlin hands the Rust core a descriptor number
// (ParcelFileDescriptor.fd, Kotlin keeps it open) and the core reopens the file by the path
// /proc/self/fd/<n> with a normal open(2). RandomAccessFile does the same open(2), so no Rust here.
// Does that work for files behind the media FUSE layer, read and write, in the foreground and from a job?
// Log: files/procfd.log and logcat (tag ProcFd).
package ng.tshia.tiggidytaggidy.spike.procfd

import android.app.Activity
import android.app.ActivityOptions
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.system.Os
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.concurrent.thread

private const val TAG = "ProcFd"
private const val LOG_FILE = "procfd.log"
private const val PREFIX = "tiggidy-fd-"
private const val JOB_ID = 201
private const val JOB_LATENCY_MS = 30_000L
private const val BYTES = 4096
private const val TRIES = 10
private const val RETRY_MS = 1000L

private val AUDIO_URI = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
private val clock: DateTimeFormatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME.withZone(ZoneId.systemDefault())
private val logLock = Any()

private class Row(val uri: Uri, val relativePath: String, val name: String, val size: Long)

private fun logLine(context: Context, where: String, line: String) {
    val text = "${clock.format(Instant.now())} [$where] $line"
    Log.i(TAG, text)
    synchronized(logLock) { File(context.filesDir, LOG_FILE).appendText("$text\n") }
}

/** Runs [block]; a failure becomes one log line instead of a crash. */
private fun step(context: Context, where: String, label: String, block: () -> String) {
    val result = try {
        block()
    } catch (e: Exception) {
        "${e.javaClass.name}: ${e.message}"
    }
    logLine(context, where, "$label: $result")
}

private fun findRows(context: Context): List<Row> {
    val rows = mutableListOf<Row>()
    val projection = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.RELATIVE_PATH,
        MediaStore.Audio.Media.DISPLAY_NAME,
        MediaStore.Audio.Media.SIZE,
    )
    context.contentResolver.query(
        AUDIO_URI,
        projection,
        "${MediaStore.Audio.Media.DISPLAY_NAME} LIKE ?",
        arrayOf("$PREFIX%"),
        "${MediaStore.Audio.Media.DISPLAY_NAME} ASC",
    )?.use { c ->
        while (c.moveToNext()) {
            rows += Row(ContentUris.withAppendedId(AUDIO_URI, c.getLong(0)), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3))
        }
    }
    return rows
}

private fun procPath(pfd: ParcelFileDescriptor) = "/proc/self/fd/${pfd.fd}"

private fun readlink(pfd: ParcelFileDescriptor): String = Os.readlink(procPath(pfd))

/** The first [BYTES] bytes through the descriptor itself, at position 0, without moving it. */
private fun readViaDescriptor(pfd: ParcelFileDescriptor): ByteArray {
    val buffer = ByteBuffer.allocate(BYTES)
    FileInputStream(pfd.fileDescriptor).channel.read(buffer, 0)
    return buffer.array().copyOf(buffer.position())
}

private fun readViaProc(pfd: ParcelFileDescriptor): ByteArray =
    RandomAccessFile(procPath(pfd), "r").use { file ->
        val bytes = ByteArray(BYTES)
        val n = file.read(bytes)
        if (n < 0) ByteArray(0) else bytes.copyOf(n)
    }

private fun describeDifference(viaFd: ByteArray, viaProc: ByteArray): String {
    if (viaFd.contentEquals(viaProc)) return "same bytes (${viaFd.size})"
    val common = minOf(viaFd.size, viaProc.size)
    var first = 0
    while (first < common && viaFd[first] == viaProc[first]) first++
    return "DIFFERENT: descriptor ${viaFd.size} bytes, reopen ${viaProc.size} bytes, first difference at $first"
}

private fun sendWriteRequest(context: Context, uri: Uri): String {
    val request = MediaStore.createWriteRequest(context.contentResolver, listOf(uri))
    val options = ActivityOptions.makeBasic()
        .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS)
        .toBundle()
    return try {
        request.send(context, 0, null, null, null, null, options)
        "sent"
    } catch (e: PendingIntent.CanceledException) {
        "send failed: ${e.javaClass.name}: ${e.message}"
    }
}

/** Opens "rw" once a second, up to [TRIES] times; returns the descriptor and the tries used. */
private fun openWriteWithRetries(context: Context, uri: Uri): Pair<ParcelFileDescriptor?, Int> {
    repeat(TRIES) { attempt ->
        try {
            context.contentResolver.openFileDescriptor(uri, "rw")?.let { return it to attempt + 1 }
        } catch (_: SecurityException) {
            // refused for now; the grant may still arrive
        }
        if (attempt < TRIES - 1) Thread.sleep(RETRY_MS)
    }
    return null to TRIES
}

private fun probeRead(context: Context, where: String, row: Row) {
    val resolver = context.contentResolver
    var pfd: ParcelFileDescriptor? = null
    try {
        pfd = resolver.openFileDescriptor(row.uri, "r")
        if (pfd == null) {
            logLine(context, where, "READ ${row.name}: openFileDescriptor returned null")
            return
        }
        val open = pfd
        step(context, where, "READ ${row.name} readlink") { readlink(open) }
        var viaFd: ByteArray? = null
        step(context, where, "READ ${row.name} descriptor channel.read(buf, 0)") {
            viaFd = readViaDescriptor(open)
            "${viaFd?.size} bytes"
        }
        step(context, where, "READ ${row.name} RandomAccessFile(/proc/self/fd/${open.fd}, r)") {
            val bytes = readViaProc(open)
            val reference = viaFd
            if (reference == null) "${bytes.size} bytes, no reference to compare" else describeDifference(reference, bytes)
        }
    } catch (e: Exception) {
        logLine(context, where, "READ ${row.name}: ${e.javaClass.name}: ${e.message}")
    } finally {
        try {
            pfd?.close()
        } catch (e: Exception) {
            logLine(context, where, "READ ${row.name} close: ${e.javaClass.name}: ${e.message}")
        }
    }
}

/** Reopening "rw" through /proc/self/fd on a fresh read-only descriptor; expected to be refused. */
private fun probeReopenReadOnly(context: Context, where: String, row: Row) {
    var pfd: ParcelFileDescriptor? = null
    try {
        pfd = context.contentResolver.openFileDescriptor(row.uri, "r")
        val open = pfd
        if (open == null) {
            logLine(context, where, "REOPEN-RW-ON-R ${row.name}: openFileDescriptor returned null")
            return
        }
        step(context, where, "REOPEN-RW-ON-R ${row.name} RandomAccessFile(/proc/self/fd/${open.fd}, rw)") {
            RandomAccessFile(procPath(open), "rw").use { "OPENED (not refused)" }
        }
    } catch (e: Exception) {
        logLine(context, where, "REOPEN-RW-ON-R ${row.name}: ${e.javaClass.name}: ${e.message}")
    } finally {
        try {
            pfd?.close()
        } catch (e: Exception) {
            logLine(context, where, "REOPEN-RW-ON-R ${row.name} close: ${e.javaClass.name}: ${e.message}")
        }
    }
}

private fun probeWrite(context: Context, where: String, row: Row) {
    var pfd: ParcelFileDescriptor? = null
    try {
        var sent = ""
        step(context, where, "WRITE ${row.name} createWriteRequest") {
            sent = sendWriteRequest(context, row.uri)
            sent
        }
        val (opened, tries) = openWriteWithRetries(context, row.uri)
        pfd = opened
        val open = pfd
        if (open == null) {
            logLine(context, where, "WRITE ${row.name}: openFileDescriptor rw refused after $tries tries (request $sent)")
            return
        }
        logLine(context, where, "WRITE ${row.name}: openFileDescriptor rw opened on try $tries")
        step(context, where, "WRITE ${row.name} readlink") { readlink(open) }
        step(context, where, "WRITE ${row.name} RandomAccessFile(/proc/self/fd/${open.fd}, rw) read byte 0, seek 0, write back") {
            RandomAccessFile(procPath(open), "rw").use { file ->
                val first = file.read()
                if (first < 0) {
                    "file is empty, nothing written"
                } else {
                    file.seek(0)
                    file.write(first)
                    "ok (byte 0 = $first written back)"
                }
            }
        }
    } catch (e: Exception) {
        logLine(context, where, "WRITE ${row.name}: ${e.javaClass.name}: ${e.message}")
    } finally {
        try {
            pfd?.close()
        } catch (e: Exception) {
            logLine(context, where, "WRITE ${row.name} close: ${e.javaClass.name}: ${e.message}")
        }
    }
}

fun runProbe(context: Context, where: String) {
    logLine(context, where, "probe start")
    val rows = try {
        findRows(context)
    } catch (e: Exception) {
        logLine(context, where, "query failed: ${e.javaClass.name}: ${e.message}")
        emptyList()
    }
    if (rows.isEmpty()) logLine(context, where, "no audio row named $PREFIX* in the media index")
    for (row in rows) {
        logLine(context, where, "FILE ${row.relativePath}${row.name} size=${row.size} ${row.uri}")
        probeRead(context, where, row)
        probeReopenReadOnly(context, where, row)
        probeWrite(context, where, row)
    }
    logLine(context, where, "probe end")
}

class ProbeJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val context = applicationContext
        thread(name = "procfd-job") {
            try {
                runProbe(context, "job")
            } catch (e: Exception) {
                logLine(context, "job", "probe failed: ${e.javaClass.name}: ${e.message}")
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}

class ProcFdActivity : Activity() {
    private lateinit var logView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val runNow = Button(this).apply {
            text = "Run now"
            setOnClickListener {
                val context = applicationContext
                thread(name = "procfd-foreground") {
                    try {
                        runProbe(context, "foreground")
                    } catch (e: Exception) {
                        logLine(context, "foreground", "probe failed: ${e.javaClass.name}: ${e.message}")
                    }
                }
            }
        }
        val schedule = Button(this).apply {
            text = "Run in 30 s from a job"
            setOnClickListener {
                val info = JobInfo.Builder(JOB_ID, ComponentName(this@ProcFdActivity, ProbeJobService::class.java))
                    .setMinimumLatency(JOB_LATENCY_MS)
                    .build()
                val result = getSystemService(JobScheduler::class.java).schedule(info)
                logLine(applicationContext, "foreground", if (result == JobScheduler.RESULT_SUCCESS) "job scheduled (30 s)" else "job schedule refused")
                refresh()
            }
        }
        val refreshButton = Button(this).apply {
            text = "Refresh log"
            setOnClickListener { refresh() }
        }
        val clear = Button(this).apply {
            text = "Clear log"
            setOnClickListener {
                synchronized(logLock) { File(filesDir, LOG_FILE).delete() }
                refresh()
            }
        }
        logView = TextView(this).apply {
            textSize = 11f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START
            addView(runNow)
            addView(schedule)
            addView(refreshButton)
            addView(clear)
            addView(logView)
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        val root = ScrollView(this).apply {
            addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                WindowInsets.CONSUMED
            }
        }
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val text = synchronized(logLock) {
            val file = File(filesDir, LOG_FILE)
            if (file.exists()) file.readText() else "(log is empty)"
        }
        logView.text = text
    }
}
