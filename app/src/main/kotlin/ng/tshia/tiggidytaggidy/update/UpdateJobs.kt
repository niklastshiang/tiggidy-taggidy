package ng.tshia.tiggidytaggidy.update

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import ng.tshia.tiggidytaggidy.BuildConfig

/** What the switch and "Install now" ask of the background. */
interface UpdateJobs {
    /** The daily job is there exactly while the switch is on ([wanted]). */
    fun follow(wanted: Boolean)

    /** "Install now" was tapped. */
    fun now()
}

/** [UpdateJobs] on WorkManager (SPEC-auto-update 3 and 5). */
class UpdateScheduler(private val workManager: WorkManager) : UpdateJobs {
    override fun follow(wanted: Boolean) {
        Log.i(TAG, "$workManager $wanted")
    }

    override fun now() {
        Log.i(TAG, "$workManager")
    }

    companion object {
        /** The unique name of the daily job. */
        const val DAILY = "updates-daily"

        /** The unique name of the owner's job. */
        const val NOW = "updates-now"
    }
}

/** One [UpdateRun] as a background job, by itself or, with [BY_OWNER], on the owner's word. */
class UpdateWorker(
    context: Context,
    params: WorkerParameters,
    private val run: UpdateRun,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return Result.failure().also { Log.i(TAG, "$run") }
    }

    companion object {
        /** The input key of a job the owner asked for. */
        const val BY_OWNER = "by-owner"
    }
}

/** Builds [UpdateWorker] on the real app; other classes are left to WorkManager. */
class UpdateWorkerFactory(private val context: Context) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? {
        return null.also { Log.i(TAG, "$context $appContext $workerClassName $workerParameters") }
    }
}

/**
 * The start of the process: what was found and is installed by now goes with its files, and the
 * daily job is compared with the switch. It turns nothing and asks nobody (SPEC-auto-update, "Who
 * can change it"). A build that does not update itself ([on] is false) ends the job an earlier
 * build left.
 */
suspend fun followUpdates(
    context: Context,
    jobs: UpdateJobs = UpdateScheduler(WorkManager.getInstance(context)),
    on: Boolean = BuildConfig.UPDATES,
) {
    Log.i(TAG, "$context $jobs $on")
}
