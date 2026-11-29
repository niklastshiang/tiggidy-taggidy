// job-start: throwaway spike. The main app's WorkManager jobs never start on their own on the
// owner's phone (Android 17, GrapheneOS) although JobScheduler lists every constraint as satisfied.
// This app schedules several job variants side by side; each logs when it runs, then finishes.
// Log: files/jobstart.log and logcat (tag JobStart).
package ng.tshia.tiggidytaggidy.spike.jobstart

import android.app.Activity
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val TAG = "JobStart"
private const val PREFS = "jobstart"
private const val LOG_FILE = "jobstart.log"
private const val KEY_VARIANT = "variant"
private const val LATENCY_MS = 30_000L

private val AUDIO_URI = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
private val JOB_VARIANTS = mapOf("J1" to 101, "J2" to 102, "J3" to 103, "J4" to 104, "J5" to 105, "J6" to 106)
private val WORK_VARIANTS = listOf("W1", "W2", "W3", "W4")

private val clock: DateTimeFormatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME.withZone(ZoneId.systemDefault())

private fun stamp(millis: Long): String = clock.format(Instant.ofEpochMilli(millis))

private fun logLine(context: Context, line: String) {
    Log.i(TAG, line)
    File(context.filesDir, LOG_FILE).appendText("$line\n")
}

private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

private fun recordArmed(context: Context, variant: String) {
    val now = System.currentTimeMillis()
    prefs(context).edit().putLong(variant, now).apply()
    logLine(context, "${stamp(now)} armed $variant")
}

private fun logRun(context: Context, variant: String, triggered: Int) {
    val now = System.currentTimeMillis()
    val armedAt = prefs(context).getLong(variant, now)
    val delay = (now - armedAt) / 1000
    logLine(context, "${stamp(now)} $variant ran (scheduled at ${stamp(armedAt)}, delay $delay s, triggered URIs: $triggered)")
}

private fun jobInfo(context: Context, variant: String, id: Int): JobInfo {
    val builder = JobInfo.Builder(id, ComponentName(context, ProbeJobService::class.java))
    val trigger = JobInfo.TriggerContentUri(AUDIO_URI, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS)
    when (variant) {
        "J1" -> builder.setMinimumLatency(LATENCY_MS)
        "J2" -> builder.setMinimumLatency(LATENCY_MS).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
        "J3" -> builder.setMinimumLatency(LATENCY_MS).setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
        "J4" -> builder.addTriggerContentUri(trigger)
        "J5" -> builder.addTriggerContentUri(trigger).setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
        else -> builder
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
            .setPriority(JobInfo.PRIORITY_HIGH)
            .setMinimumLatency(LATENCY_MS)
    }
    return builder.build()
}

private fun workConstraints(variant: String): Constraints {
    val builder = Constraints.Builder()
    when (variant) {
        "W1" -> builder.setRequiredNetworkType(NetworkType.UNMETERED)
        "W2" -> builder.setRequiredNetworkType(NetworkType.UNMETERED).addContentUriTrigger(AUDIO_URI, true)
        "W3" -> builder.setRequiredNetworkType(NetworkType.CONNECTED).addContentUriTrigger(AUDIO_URI, true)
        else -> builder.setRequiredNetworkType(NetworkType.CONNECTED)
    }
    return builder.build()
}

fun armAll(context: Context) {
    val scheduler = context.getSystemService(JobScheduler::class.java)
    scheduler.cancelAll()
    val work = WorkManager.getInstance(context)
    work.cancelAllWork()
    for ((variant, id) in JOB_VARIANTS) {
        recordArmed(context, variant)
        val result = scheduler.schedule(jobInfo(context, variant, id))
        if (result != JobScheduler.RESULT_SUCCESS) logLine(context, "${stamp(System.currentTimeMillis())} schedule $variant refused")
    }
    for (variant in WORK_VARIANTS) {
        recordArmed(context, variant)
        val request = OneTimeWorkRequestBuilder<ProbeWorker>()
            .setConstraints(workConstraints(variant))
            .setInputData(Data.Builder().putString(KEY_VARIANT, variant).build())
            .build()
        work.enqueueUniqueWork(variant, ExistingWorkPolicy.REPLACE, request)
    }
}

class ProbeJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val variant = JOB_VARIANTS.entries.firstOrNull { it.value == params.jobId }?.key ?: "job${params.jobId}"
        logRun(this, variant, params.triggeredContentUris?.size ?: 0)
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}

class ProbeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val variant = inputData.getString(KEY_VARIANT) ?: "W?"
        logRun(applicationContext, variant, triggeredContentUris.size)
        return Result.success()
    }
}

class JobStartActivity : Activity() {
    private lateinit var logView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val arm = Button(this).apply {
            text = "Arm all"
            setOnClickListener {
                armAll(this@JobStartActivity)
                refresh()
            }
        }
        val clear = Button(this).apply {
            text = "Clear log"
            setOnClickListener {
                File(filesDir, LOG_FILE).delete()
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
            addView(arm)
            addView(clear)
            addView(logView)
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        val root = ScrollView(this).apply {
            addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                android.view.WindowInsets.CONSUMED
            }
        }
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val file = File(filesDir, LOG_FILE)
        logView.text = if (file.exists()) file.readText() else "(log is empty)"
    }
}
