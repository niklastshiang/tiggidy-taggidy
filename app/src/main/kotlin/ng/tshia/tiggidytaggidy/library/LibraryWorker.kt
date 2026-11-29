package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException

/**
 * The background job: one [LibraryRun], then the trigger is registered again. A failed run is
 * logged and still ends in success: the next trigger run is appended to this one and would be
 * dropped with it otherwise.
 */
class LibraryWorker(
    context: Context,
    params: WorkerParameters,
    private val newRun: () -> LibraryRun,
    private val scheduler: LibraryScheduler,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        try {
            newRun().run()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "library run failed: ${e.message}", e)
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
 * queue database serves every run of the process.
 */
class LibraryWorkerFactory(private val context: Context) : WorkerFactory() {
    private val queue by lazy { SongQueue(QueueDatabase(context)) }

    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? {
        if (workerClassName != LibraryWorker::class.java.name) return null
        val newRun = {
            LibraryRun(
                MediaIndex(MediaStoreSource(context), queue),
                queue,
                PlaceholderSongSink(),
                { readPermissionState(context) },
                { readPluggedIn(context) },
            )
        }
        return LibraryWorker(
            appContext,
            workerParameters,
            newRun,
            LibraryScheduler(WorkManager.getInstance(context)),
        )
    }
}
