package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import ng.tshia.tiggidytaggidy.lyrics.HttpLrclibHttp
import ng.tshia.tiggidytaggidy.lyrics.LrclibClient
import ng.tshia.tiggidytaggidy.models.FileState
import ng.tshia.tiggidytaggidy.models.modelStore
import ng.tshia.tiggidytaggidy.pipeline.AfterRun
import ng.tshia.tiggidytaggidy.pipeline.AlignmentService
import ng.tshia.tiggidytaggidy.pipeline.BatteryCheck
import ng.tshia.tiggidytaggidy.pipeline.BatteryNotifier
import ng.tshia.tiggidytaggidy.pipeline.Pipeline
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.readBatteryExempt
import ng.tshia.tiggidytaggidy.shell.index.IndexRowListener
import ng.tshia.tiggidytaggidy.shell.index.IndexingLibrary
import ng.tshia.tiggidytaggidy.shell.index.songIndexer
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore

/**
 * The background job: one [LibraryRun], a follow-up run when the work budget cut it short, then the
 * trigger is registered again. A failed run is logged and still ends in success: the next trigger
 * run is appended to this one and would be dropped with it otherwise.
 */
class LibraryWorker(
    context: Context,
    params: WorkerParameters,
    private val newRun: () -> LibraryRun,
    private val scheduler: LibraryScheduler,
    private val notice: PermissionNotice,
    private val afterRun: () -> Unit = {},
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        var outcome: RunOutcome? = null
        try {
            outcome = newRun().run()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "library run failed: ${e.message}", e)
        }
        when (outcome) {
            null -> Unit
            is RunOutcome.PermissionMissing -> notice.show(outcome.missing)
            else -> {
                notice.clear()
                // `pipeline`'s step after a run: the battery notice (later the alignment service).
                afterRun()
            }
        }
        if (outcome is RunOutcome.HandedOver && outcome.stop == StopReason.BUDGET) {
            // A running unique work must not be replaced by itself.
            val policy =
                if (LibraryScheduler.FOLLOW_UP_TAG in tags) {
                    ExistingWorkPolicy.APPEND_OR_REPLACE
                } else {
                    ExistingWorkPolicy.KEEP
                }
            scheduler.enqueueFollowUp(policy)
        }
        if (LibraryScheduler.TRIGGER_TAG in tags) {
            // The trigger work is running now, so it must not be replaced by itself.
            scheduler.enqueueTrigger(ExistingWorkPolicy.APPEND_OR_REPLACE)
        } else {
            // A periodic run brings back a trigger that was lost (KEEP leaves a waiting one alone).
            scheduler.enqueueTrigger(ExistingWorkPolicy.KEEP)
        }
        return Result.success()
    }

    private companion object {
        const val TAG = "TiggidyLibrary"
    }
}

/**
 * Builds [LibraryWorker] with the real dependencies; other classes are left to WorkManager. One
 * queue database (the queue and `pipeline`'s memory) and one LRCLIB client (its rate limit spans
 * lookups) serve every run of the process.
 */
class LibraryWorkerFactory(private val context: Context) : WorkerFactory() {
    private val database by lazy { QueueDatabase.shared(context) }
    private val queue by lazy { SongQueue(database) }
    private val progress by lazy { ProgressNotifier(context) }
    private val notice by lazy { PermissionNotifier(context) }
    private val mediaSource by lazy { MediaStoreSource(context) }
    private val memory by lazy { PipelineMemory(database) }
    private val indexer by lazy { songIndexer(context) }
    private val pipeline by lazy {
        val lrclib = LrclibClient(HttpLrclibHttp())
        Pipeline(
            IndexingLibrary(MediaLibrary(MediaStoreFiles(context)), indexer),
            lrclib::lookup,
            memory,
            lyricsWanted = { settingsStore(context).lyricsWanted },
        )
    }
    private val afterRun by lazy {
        AfterRun(
            BatteryCheck(
                { memory.waiting().size },
                { readBatteryExempt(context) },
                BatteryNotifier(context),
            ),
            { readPluggedIn(context) },
            { modelStore(context).state().values.all { it == FileState.Ready } },
            { AlignmentService.start(context) },
            { settingsStore(context).lyricsWanted },
        )
    }

    /** The variant sink (debug switch on) or `pipeline`; read again for every new run. */
    internal fun currentSink(): SongSink = variantSongSink(context) ?: pipeline

    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? {
        if (workerClassName != LibraryWorker::class.java.name) return null
        val newRun = {
            LibraryRun(
                MediaIndex(mediaSource, queue),
                queue,
                currentSink(),
                mediaSource::exists,
                { readPermissionState(context) },
                { readPluggedIn(context) },
                { WorkBudget(SystemClock::elapsedRealtime) },
                progress,
                { existingSongsStore(context).workOnExisting },
                IndexRowListener(indexer),
            )
        }
        return LibraryWorker(
            appContext,
            workerParameters,
            newRun,
            LibraryScheduler(WorkManager.getInstance(context)),
            notice,
        ) {
            afterRun.run()
        }
    }
}
