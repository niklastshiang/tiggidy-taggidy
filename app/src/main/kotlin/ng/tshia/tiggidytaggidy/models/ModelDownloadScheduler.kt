package ng.tshia.tiggidytaggidy.models

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.UUID
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore

/** Schedules the download of one [group]; nothing is scheduled without the user's consent. */
class ModelDownloadScheduler(
    private val workManager: WorkManager,
    private val store: ModelStore,
    private val group: ModelGroup = ModelGroup.LYRICS,
    /** The owner's switch "Download models on mobile data too" (SPEC-models-mobile). */
    private val metered: () -> Boolean = { false },
) {
    /** The network the owner's switch asks for. */
    private fun network() = if (metered()) NetworkType.CONNECTED else NetworkType.UNMETERED

    /**
     * Enqueues the download on the network the owner's switch allows, an unmetered one unless it is
     * on; a job already waiting or running is kept. Returns false, and enqueues nothing, without
     * consent.
     */
    fun enqueue(): Boolean = put(request(network(), byTheSwitch = true), ExistingWorkPolicy.KEEP)

    /**
     * Gives a job that waits or runs the network the switch asks for now; without one, or when it
     * has that network already, nothing happens. The job stays the same one: a running attempt goes
     * on and ends by itself when it may not ([ModelDownloadWorker]), so no second one ever writes
     * into its part file. Blocks until WorkManager has answered.
     */
    fun followSwitch() {
        val network = network()
        for (job in workManager.getWorkInfosForUniqueWork(group.workName).get()) {
            if (job.state.isFinished || job.constraints.requiredNetworkType == network) continue
            workManager.updateWork(request(network, byTheSwitch = true, job.id)).get()
        }
    }

    /**
     * Enqueues the job with [network] and [policy] under the group's unique name, with the group in
     * its input; needs consent. The lyrics' store records what the download has to fetch, for the
     * setup's step and the list's notice (SPEC-lyrics-speed 16).
     */
    fun enqueue(network: NetworkType, policy: ExistingWorkPolicy): Boolean =
        put(request(network, byTheSwitch = false), policy)

    /** The job on [network]; one [byTheSwitch] stops on a metered network once it is off. */
    private fun request(
        network: NetworkType,
        byTheSwitch: Boolean,
        id: UUID = UUID.randomUUID(),
    ): OneTimeWorkRequest {
        val asksSwitch = byTheSwitch && network == NetworkType.CONNECTED
        return OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setId(id)
            .setInputData(workDataOf(GROUP_KEY to group.id, ASKS_SWITCH_KEY to asksSwitch))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .build()
    }

    private fun put(request: OneTimeWorkRequest, policy: ExistingWorkPolicy): Boolean {
        if (!store.hasConsent) return false
        if (group == ModelGroup.LYRICS) store.noteAsked()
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

/** The download of [group] on the app's own WorkManager, store and settings. */
fun modelDownloads(context: Context, group: ModelGroup = ModelGroup.LYRICS) =
    ModelDownloadScheduler(
        WorkManager.getInstance(context),
        modelStore(context, group),
        group,
    ) {
        settingsStore(context).modelsMetered
    }

/**
 * The downloads of both groups follow the owner's switch "Download models on mobile data too":
 * after it was turned, after a restore, and at the start of the process, in case the last one ended
 * between the switch and its jobs. A failure is logged and left to the next start.
 */
fun followModelSwitch(context: Context) {
    for (group in ModelGroup.entries) {
        try {
            modelDownloads(context, group).followSwitch()
        } catch (e: Exception) {
            Log.w("TiggidyModels", "the download of ${group.id} kept its network: $e", e)
        }
    }
}
