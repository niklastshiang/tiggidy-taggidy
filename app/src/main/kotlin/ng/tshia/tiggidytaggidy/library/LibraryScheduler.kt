package ng.tshia.tiggidytaggidy.library

import android.provider.MediaStore
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkRequest
import java.util.concurrent.TimeUnit

/**
 * Registers the library's background jobs: a one-time run on a content-URI trigger and a periodic
 * run, neither waiting for the charger, and the one-time runs after them: a follow-up, one that
 * waits for the charger (SPEC-library), and one for the lookups that waits for a network. Only the
 * last one asks for a network; every other run works without one (SPEC-work-offline 1).
 */
class LibraryScheduler(private val workManager: WorkManager) {

    /** Registers the trigger run; [policy] KEEP leaves a waiting one alone. */
    fun enqueueTrigger(policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
        val constraints =
            Constraints.Builder()
                .addContentUriTrigger(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true)
                .build()
        val request =
            OneTimeWorkRequestBuilder<LibraryWorker>()
                .setConstraints(constraints)
                .addTag(TRIGGER_TAG)
                .build()
        workManager.enqueueUniqueWork(TRIGGER_WORK, policy, request)
    }

    /**
     * Registers a one-time run for the songs a budget-limited run left, for Retry and for
     * "Synchronise now"; [policy] as for the trigger. A [manual] run, the owner's "Synchronise
     * now", carries [MANUAL_TAG] (a tag belongs to this request only), and the worker's step after
     * the run then lets the alignment service start unplugged too; a follow-up of a manual run is
     * manual as well.
     */
    fun enqueueFollowUp(
        policy: ExistingWorkPolicy,
        manual: Boolean = false,
        continuation: Boolean = false,
    ) {
        val builder = OneTimeWorkRequestBuilder<LibraryWorker>().addTag(FOLLOW_UP_TAG)
        if (manual) builder.addTag(MANUAL_TAG)
        if (continuation) builder.addTag(CONTINUATION_TAG)
        val request = builder.build()
        workManager.enqueueUniqueWork(FOLLOW_UP_WORK, policy, request)
    }

    /** Registers the owner's "Work on songs now", behind a follow-up that waits or runs. */
    fun enqueueManual() = enqueueFollowUp(ExistingWorkPolicy.APPEND_OR_REPLACE, manual = true)

    /**
     * Registers the one-time run for the songs whose lookups wait for a network (SPEC-work-offline
     * 4): on one without a data limit, or on [anyNetwork], and at the charger; a [manual] one,
     * after a run the owner started, waits for the network only. A waiting one is kept, except that
     * a manual one takes the place of one that only waits, because it does that one's work sooner.
     * Such a run queues its [successor] behind itself, with a delay: should WorkManager and the run
     * judge the network differently, it would start itself again at once. With [manual] it reads
     * WorkManager's state: call it off the main thread.
     */
    fun enqueueForLookups(
        manual: Boolean = false,
        successor: Boolean = false,
        anyNetwork: Boolean = false,
    ) {
        val builder =
            OneTimeWorkRequestBuilder<LibraryWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(networkFor(anyNetwork))
                        .setRequiresCharging(!manual)
                        .build(),
                )
                .setInitialDelay(
                    if (successor) SUCCESSOR_DELAY_MINUTES else 0,
                    TimeUnit.MINUTES,
                )
                .addTag(LOOKUPS_TAG)
        if (manual) builder.addTag(MANUAL_TAG)
        val policy =
            when {
                successor -> ExistingWorkPolicy.APPEND_OR_REPLACE
                !manual -> ExistingWorkPolicy.KEEP
                infos(LOOKUPS_WORK).any { it.state == WorkInfo.State.RUNNING } ->
                    ExistingWorkPolicy.APPEND_OR_REPLACE
                else -> ExistingWorkPolicy.REPLACE
            }
        workManager.enqueueUniqueWork(LOOKUPS_WORK, policy, builder.build())
    }

    private fun networkFor(anyNetwork: Boolean) =
        if (anyNetwork) NetworkType.CONNECTED else NetworkType.UNMETERED

    private fun infos(work: String) = workManager.getWorkInfosForUniqueWork(work).get()

    /**
     * Gives every job that waits or runs the network it is to ask for now (SPEC-work-offline 6, 8):
     * the runs for the lookups the one [anyNetwork] says for a manual run and for an automatic one,
     * every other job none, also one an older version queued. The job stays the same one, with its
     * charger rule, its trigger, its wait and its tags. Blocks until WorkManager has answered.
     */
    fun followNetworkRule(anyNetwork: (manual: Boolean) -> Boolean) {
        for (work in
            listOf(TRIGGER_WORK, PERIODIC_WORK, FOLLOW_UP_WORK, CHARGING_WORK, LOOKUPS_WORK)) {
            for (info in infos(work)) {
                val network =
                    if (work == LOOKUPS_WORK) networkFor(anyNetwork(MANUAL_TAG in info.tags))
                    else NetworkType.NOT_REQUIRED
                if (info.state.isFinished || info.constraints.requiredNetworkType == network) {
                    continue
                }
                workManager.updateWork(again(info, network)).get()
            }
        }
    }

    /** The request of [info] with another [network]. */
    private fun again(info: WorkInfo, network: NetworkType): WorkRequest {
        val constraints =
            Constraints.Builder()
                .setRequiredNetworkType(network)
                .setRequiresCharging(info.constraints.requiresCharging())
        for (trigger in info.constraints.contentUriTriggers) {
            constraints.addContentUriTrigger(trigger.uri, trigger.isTriggeredForDescendants)
        }
        val interval = info.periodicityInfo?.repeatIntervalMillis
        val builder: WorkRequest.Builder<*, *> =
            if (interval == null) OneTimeWorkRequestBuilder<LibraryWorker>()
            else PeriodicWorkRequestBuilder<LibraryWorker>(interval, TimeUnit.MILLISECONDS)
        builder.setId(info.id)
        builder.setConstraints(constraints.build())
        builder.setInitialDelay(info.initialDelayMillis, TimeUnit.MILLISECONDS)
        for (tag in info.tags) builder.addTag(tag)
        return builder.build()
    }

    /**
     * Registers the one-time run that waits for the charger (SPEC-library, *Work that waits for the
     * charger starts when it comes*); a waiting one is left alone. A charging run queues its
     * [successor] behind itself, because a running unique work must not be replaced by itself, and
     * with a delay: WorkManager goes by the battery's status and the run by the plug, and where
     * they differ it would start itself again at once. A run that retries a service that did not
     * answer, or the service's own end with work left, asks for the same wait with [delayed] (and
     * is kept if one waits, as an undelayed one is): the wait bounds how often it comes back
     * (library-36, pipeline-30). The wait is [delayMinutes]; the retries of those two ask for the
     * next of [RetryChain.DELAYS_MINUTES] and stop after the last.
     */
    fun enqueueWhenCharging(
        successor: Boolean = false,
        delayed: Boolean = successor,
        delayMinutes: Long = SUCCESSOR_DELAY_MINUTES,
    ) {
        val constraints = Constraints.Builder().setRequiresCharging(true).build()
        val request =
            OneTimeWorkRequestBuilder<LibraryWorker>()
                .setConstraints(constraints)
                .setInitialDelay(if (delayed) delayMinutes else 0, TimeUnit.MINUTES)
                .addTag(CHARGING_TAG)
                .build()
        val policy =
            if (successor) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP
        workManager.enqueueUniqueWork(CHARGING_WORK, policy, request)
    }

    /** Registers the periodic run at [interval]. */
    fun schedulePeriodic(interval: CheckInterval, policy: ExistingPeriodicWorkPolicy) {
        val request =
            PeriodicWorkRequestBuilder<LibraryWorker>(interval.minutes, TimeUnit.MINUTES).build()
        workManager.enqueueUniquePeriodicWork(PERIODIC_WORK, policy, request)
    }

    /** Makes sure both jobs exist; existing ones are kept. */
    fun start(interval: CheckInterval) {
        enqueueTrigger(ExistingWorkPolicy.KEEP)
        schedulePeriodic(interval, ExistingPeriodicWorkPolicy.KEEP)
    }

    /** Stores [interval] and re-schedules the periodic run at once. */
    fun changeInterval(store: CheckIntervalStore, interval: CheckInterval) {
        store.interval = interval
        schedulePeriodic(interval, ExistingPeriodicWorkPolicy.UPDATE)
    }

    companion object {
        /** Unique name of the trigger run. */
        const val TRIGGER_WORK = "library-trigger"

        /** Unique name of the periodic run. */
        const val PERIODIC_WORK = "library-periodic"

        /** Unique name of the follow-up run. */
        const val FOLLOW_UP_WORK = "library-follow-up"

        /** Unique name of the run that waits for the charger. */
        const val CHARGING_WORK = "library-charging"

        /** Unique name of the run for the lookups, which waits for a network. */
        const val LOOKUPS_WORK = "library-network"

        /** Tag that marks a run as coming from the work for the lookups. */
        const val LOOKUPS_TAG = "library-network"

        /** How long the successor of a run that waited for charger or network waits at least. */
        private const val SUCCESSOR_DELAY_MINUTES = 15L

        /** Tag that marks a run as coming from the work that waits for the charger. */
        const val CHARGING_TAG = "library-charging"

        /** Tag that marks a one-time run as started by the owner's "Synchronise now". */
        const val MANUAL_TAG = "library-manual"

        /**
         * Tag that marks a follow-up run as the continuation of a run the work budget cut short:
         * the same work goes on, so skipped songs are not queued again (SPEC-library).
         */
        const val CONTINUATION_TAG = "library-continuation"

        /** Tag that marks a run as coming from the follow-up work. */
        const val FOLLOW_UP_TAG = "library-follow-up"

        /** Tag that marks a run as coming from the trigger work. */
        const val TRIGGER_TAG = "library-trigger"
    }
}
