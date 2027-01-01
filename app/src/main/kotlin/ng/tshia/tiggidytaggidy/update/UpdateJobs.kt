package ng.tshia.tiggidytaggidy.update

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.BuildConfig

/** What the switch and the sheet of a new version ask of the background. */
interface UpdateJobs {
    /** The daily job is there exactly while the switch is on ([wanted]). */
    fun follow(wanted: Boolean)

    /** The daily job begins anew and runs as soon as it may, whenever its last run was. */
    fun again()

    /** "Download" was tapped. */
    fun download()

    /** "Install" was tapped; [here]: the file is, so no network is needed. */
    fun install(here: Boolean)

    /** "Cancel" was tapped: the job of the owner ends. */
    fun stop()
}

/** [UpdateJobs] on WorkManager (SPEC-auto-update 3 and 5). */
class UpdateScheduler(private val workManager: WorkManager) : UpdateJobs {
    override fun follow(wanted: Boolean) {
        if (!wanted) {
            workManager.cancelUniqueWork(DAILY)
            return
        }
        daily(ExistingPeriodicWorkPolicy.KEEP)
    }

    override fun again() = daily(ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE)

    private fun daily(whenThere: ExistingPeriodicWorkPolicy) {
        val request =
            PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.UNMETERED)
                        .setRequiresCharging(true)
                        .build(),
                )
                // Time enough for a run over the songs, or for the owner, to come to an end.
                .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.MINUTES)
                .build()
        workManager.enqueueUniquePeriodicWork(DAILY, whenThere, request)
    }

    override fun download() = onTheOwnersWord(NetworkType.CONNECTED, install = false)

    override fun install(here: Boolean) =
        onTheOwnersWord(
            if (here) NetworkType.NOT_REQUIRED else NetworkType.CONNECTED,
            install = true,
        )

    override fun stop() {
        workManager.cancelUniqueWork(NOW)
    }

    private fun onTheOwnersWord(network: NetworkType, install: Boolean) {
        val request =
            OneTimeWorkRequestBuilder<UpdateWorker>()
                .setInputData(
                    workDataOf(UpdateWorker.BY_OWNER to true, UpdateWorker.INSTALLS to install),
                )
                .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
                // A song that is being written is done in seconds.
                .setBackoffCriteria(
                    BackoffPolicy.LINEAR,
                    WorkRequest.MIN_BACKOFF_MILLIS,
                    TimeUnit.MILLISECONDS,
                )
                .build()
        workManager.enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
    }

    companion object {
        /** The unique name of the daily job. */
        const val DAILY = "updates-daily"

        /** The unique name of the owner's job. */
        const val NOW = "updates-now"
    }
}

/**
 * A run that ended for want of Android's permission begins anew once the permission is there
 * (SPEC-auto-update 7). Called wherever the permission is read, because Android does not tell.
 */
internal fun catchUpMissed(store: UpdateStore, jobs: UpdateJobs, allowed: () -> Boolean) {
    if (!store.missed || !store.wanted || !allowed()) return
    jobs.again()
    store.missed = false
}

/** One download writes into the files at a time, and the start clears up between two of them. */
private val oneAtATime = Mutex()

/** One [UpdateRun] as a background job, by itself or, with [BY_OWNER], on the owner's word. */
class UpdateWorker(
    context: Context,
    params: WorkerParameters,
    private val run: UpdateRun,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val stopped = { isStopped }
        val step = oneAtATime.withLock {
            withContext(Dispatchers.IO) {
                when {
                    !inputData.getBoolean(BY_OWNER, false) -> run.byItself(runAttemptCount, stopped)
                    inputData.getBoolean(INSTALLS, false) -> run.byOwner(runAttemptCount, stopped)
                    else -> run.download(runAttemptCount, stopped)
                }
            }
        }
        return when (step) {
            Step.OVER -> Result.success()
            Step.LATER -> Result.retry()
        }
    }

    companion object {
        /** The input key of a job the owner asked for. */
        const val BY_OWNER = "by-owner"

        /** The input key of a job of the owner that installs as well. */
        const val INSTALLS = "installs"
    }
}

/** Builds [UpdateWorker] on the real app; other classes are left to WorkManager. */
class UpdateWorkerFactory(private val context: Context) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? {
        if (workerClassName != UpdateWorker::class.java.name) return null
        return UpdateWorker(appContext, workerParameters, updateRun(context))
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
    if (!on) {
        jobs.follow(false)
        return
    }
    val store = updateStore(context)
    oneAtATime.withLock {
        if (store.settled) {
            Log.i(TAG, "what was found before is installed")
            store.forget()
            clear(updateFolder(context), store)
            UpdateNotifier(context).cancel()
        }
    }
    jobs.follow(store.wanted)
    catchUpMissed(store, jobs) { mayInstall(context) }
}
