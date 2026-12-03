package ng.tshia.tiggidytaggidy.models

import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager

/** Schedules the model download; nothing is scheduled without the user's consent. */
class ModelDownloadScheduler(
    private val workManager: WorkManager,
    private val store: ModelStore,
) {
    /**
     * Enqueues the download on an unmetered network; a job already waiting or running is kept.
     * Returns false, and enqueues nothing, without consent.
     */
    fun enqueue(): Boolean = enqueue(NetworkType.UNMETERED, ExistingWorkPolicy.KEEP)

    /** Enqueues the job with [network] and [policy] under the one unique name; needs consent. */
    fun enqueue(network: NetworkType, policy: ExistingWorkPolicy): Boolean {
        if (!store.hasConsent) return false
        val request: OneTimeWorkRequest =
            OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
                .build()
        workManager.enqueueUniqueWork(WORK, policy, request)
        return true
    }

    /** Cancels a waiting or running download job. */
    fun cancel() {
        workManager.cancelUniqueWork(WORK)
    }

    companion object {
        /** Unique name of the download job. */
        const val WORK = "models-download"
    }
}
