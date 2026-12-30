package ng.tshia.tiggidytaggidy

import android.content.Context
import androidx.work.Configuration
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.awaitCancellation

/** A job that starts and does not end by itself: it reads and writes nothing. */
private class HeldJob(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = awaitCancellation()
}

/**
 * A new WorkManager for a test that looks at which jobs are asked for. The library's runs wait for
 * nothing (SPEC-work-offline 1), so the test's WorkManager starts them at once, as a phone does;
 * here such a job then stays at work, as a run on a phone does for a while. A job with constraints
 * waits.
 */
fun heldWorkManager(context: Context): WorkManager {
    val factory =
        object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): ListenableWorker = HeldJob(appContext, workerParameters)
        }
    WorkManagerTestInitHelper.initializeTestWorkManager(
        context,
        Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .setWorkerFactory(factory)
            .build(),
    )
    return WorkManager.getInstance(context)
}
