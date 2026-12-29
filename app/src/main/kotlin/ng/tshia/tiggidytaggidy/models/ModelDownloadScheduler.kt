package ng.tshia.tiggidytaggidy.models

import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf

/** Schedules the download of one [group]; nothing is scheduled without the user's consent. */
class ModelDownloadScheduler(
    private val workManager: WorkManager,
    private val store: ModelStore,
    private val group: ModelGroup = ModelGroup.LYRICS,
) {
    /**
     * Enqueues the download on an unmetered network; a job already waiting or running is kept.
     * Returns false, and enqueues nothing, without consent.
     */
    fun enqueue(): Boolean = enqueue(NetworkType.UNMETERED, ExistingWorkPolicy.KEEP)

    /**
     * Enqueues the job with [network] and [policy] under the group's unique name, with the group in
     * its input; needs consent. The lyrics' store records what the download has to fetch, for the
     * setup's step and the list's notice (SPEC-lyrics-speed 16).
     */
    fun enqueue(network: NetworkType, policy: ExistingWorkPolicy): Boolean {
        if (!store.hasConsent) return false
        if (group == ModelGroup.LYRICS) store.noteAsked()
        val request: OneTimeWorkRequest =
            OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .setInputData(workDataOf(GROUP_KEY to group.id))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
                .build()
        workManager.enqueueUniqueWork(group.workName, policy, request)
        return true
    }

    /** Cancels a waiting or running download job. */
    fun cancel() {
        workManager.cancelUniqueWork(group.workName)
    }

    companion object {
        /** Unique name of the lyrics' download job (the one of release 4). */
        const val WORK = "models-download"
    }
}
