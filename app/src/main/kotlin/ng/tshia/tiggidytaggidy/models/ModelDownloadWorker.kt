package ng.tshia.tiggidytaggidy.models

import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore

/** Bytes done and in total over all files, as the job reports them. */
data class Progress(val done: Long, val total: Long)

/** The job's progress as WorkManager [Data]. */
fun progressData(done: Long, total: Long): Data =
    Data.Builder().putLong(KEY_DONE, done).putLong(KEY_TOTAL, total).build()

/** The progress in [data], or null when it carries none. */
fun parseProgress(data: Data): Progress? =
    if (
        data.hasKeyWithValueOfType(KEY_DONE, Long::class.javaObjectType) &&
            data.hasKeyWithValueOfType(KEY_TOTAL, Long::class.javaObjectType)
    ) {
        Progress(data.getLong(KEY_DONE, 0), data.getLong(KEY_TOTAL, 0))
    } else {
        null
    }

/** The input key that names the group to download; a job without it is the lyrics' one. */
const val GROUP_KEY = "group"

/** The input key of a job that may use a metered network only while the owner's switch is on. */
const val ASKS_SWITCH_KEY = "asks-switch"

private const val KEY_DONE = "done"
private const val KEY_TOTAL = "total"

/** Tells when a progress report is worth sending: every [step] bytes and at the end. */
class ProgressThrottle(private val step: Long) {
    private var last = -1L

    /** True when [done] of [total] should be reported now. */
    fun due(done: Long, total: Long): Boolean {
        if (last >= 0 && done != total && done - last < step) return false
        last = done
        return true
    }
}

/**
 * The model download as a background job (SPEC-models): everything [ModelStore.download] does, on
 * the network the job was scheduled for. Success when every file is ready; a retry with backoff for
 * an I/O failure or an error status; a failure when a file's hash did not match (the state keeps
 * the reason). A stopped job ends at the next chunk, keeping the part files, and so does one that
 * was queued for any network because of the owner's switch when [mayGoOn] says no (the switch is
 * off again and the network metered): its next attempt waits for the network it has by then.
 * [allReady] is called once a job has ended with every file ready; what it throws is logged, the
 * files are there.
 */
class ModelDownloadWorker(
    context: Context,
    params: WorkerParameters,
    private val store: ModelStore,
    private val source: ModelSource,
    private val mayGoOn: () -> Boolean = { true },
    private val allReady: () -> Unit = {},
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val asksSwitch = inputData.getBoolean(ASKS_SWITCH_KEY, false)
        // Before the first request too, so that not even that one uses the metered network.
        if (asksSwitch && !mayGoOn()) return Result.retry()
        val throttle = ProgressThrottle(PROGRESS_STEP)
        val result =
            try {
                withContext(Dispatchers.IO) {
                    store.download(source) { done, total ->
                        if (isStopped || (asksSwitch && !mayGoOn())) throw DownloadStopped()
                        if (throttle.due(done, total)) setProgressAsync(progressData(done, total))
                    }
                }
            } catch (e: DownloadStopped) {
                Log.i(TAG, "download stopped; the part files stay")
                return Result.retry()
            }
        return when {
            result is DownloadResult.NoConsent -> Result.failure()
            result is DownloadResult.Finished && result.allReady -> {
                tellReady()
                Result.success()
            }
            result is DownloadResult.Finished && result.files.values.any { it.isPermanent() } -> {
                Log.w(TAG, "download failed for good: ${result.files}")
                Result.failure()
            }
            else -> Result.retry()
        }
    }

    private fun tellReady() {
        try {
            allReady()
        } catch (e: Exception) {
            Log.w(TAG, "the step after the download failed: $e", e)
        }
    }

    private fun FileState.isPermanent() = this is FileState.Failed && permanent

    private companion object {
        const val TAG = "TiggidyModels"
        const val PROGRESS_STEP = 1L shl 20
    }
}

/**
 * Builds [ModelDownloadWorker] on the store of the group in its input; other classes are left to
 * WorkManager. After the lyrics' models one run of the library job is asked for ([lyricsReady]), so
 * that the songs that waited for them are timed without waiting for the next trigger
 * (SPEC-lyrics-speed 15).
 */
class ModelDownloadWorkerFactory(
    private val context: Context,
    private val source: ModelSource = httpModelSource(),
    private val lyricsReady: () -> Unit = {
        LibraryScheduler(WorkManager.getInstance(context))
            .enqueueFollowUp(ExistingWorkPolicy.APPEND_OR_REPLACE, manual = false)
    },
) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? {
        if (workerClassName != ModelDownloadWorker::class.java.name) return null
        val id = workerParameters.inputData.getString(GROUP_KEY) ?: ModelGroup.LYRICS.id
        val group = ModelGroup.byId(id) ?: return null
        val settings = settingsStore(context)
        return ModelDownloadWorker(
            appContext,
            workerParameters,
            modelStore(context, group),
            source,
            { settings.modelsMetered || !onMeteredNetwork(context) },
            if (group == ModelGroup.LYRICS) lyricsReady else ({}),
        )
    }
}

/** Whether the network in use has a data limit; no network, or no answer, counts as one. */
private fun onMeteredNetwork(context: Context): Boolean =
    context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered != false
