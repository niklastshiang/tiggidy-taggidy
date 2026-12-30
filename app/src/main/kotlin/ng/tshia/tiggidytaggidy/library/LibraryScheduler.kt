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
import java.util.concurrent.TimeUnit

/**
 * Registers the library's background jobs: a one-time run on a content-URI trigger and a periodic
 * run, both on an unmetered network and never charging, and the one-time runs after them: a
 * follow-up, and one that waits for the charger (SPEC-library).
 */
class LibraryScheduler(private val workManager: WorkManager) {

    /** Registers the trigger run; [policy] KEEP leaves a waiting one alone. */
    fun enqueueTrigger(policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
        val constraints =
            Constraints.Builder()
                .setRequiredNetworkType(NetworkType.UNMETERED)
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
     * manual as well. A manual run the owner allowed to use a network with a data limit
     * (SPEC-status F6, the switch "Work on songs now may use mobile data") asks for [anyNetwork]:
     * any connected network; every other run waits for one without a data limit.
     */
    fun enqueueFollowUp(
        policy: ExistingWorkPolicy,
        manual: Boolean = false,
        continuation: Boolean = false,
        anyNetwork: Boolean = false,
    ) {
        val constraints =
            Constraints.Builder()
                .setRequiredNetworkType(
                    if (anyNetwork) NetworkType.CONNECTED else NetworkType.UNMETERED,
                )
                .build()
        val builder =
            OneTimeWorkRequestBuilder<LibraryWorker>()
                .setConstraints(constraints)
                .addTag(FOLLOW_UP_TAG)
        if (manual) builder.addTag(MANUAL_TAG)
        if (continuation) builder.addTag(CONTINUATION_TAG)
        val request = builder.build()
        workManager.enqueueUniqueWork(FOLLOW_UP_WORK, policy, request)
    }

    /**
     * Registers the owner's "Work on songs now". One that may use [anyNetwork] takes the place of a
     * follow-up that only waits: behind it, it would wait for a network without a data limit after
     * all (seen on the phone, 2026-12-30), and it does that one's work, too. Behind a run that is
     * at work it queues, as every other manual run does. Reads WorkManager's state: call it off the
     * main thread.
     */
    fun enqueueManual(anyNetwork: Boolean) {
        val onlyWaiting =
            anyNetwork &&
                workManager.getWorkInfosForUniqueWork(FOLLOW_UP_WORK).get().none {
                    it.state == WorkInfo.State.RUNNING
                }
        enqueueFollowUp(
            if (onlyWaiting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE,
            manual = true,
            anyNetwork = anyNetwork,
        )
    }

    /**
     * Registers the one-time run that waits for the charger (SPEC-library, *Work that waits for the
     * charger starts when it comes*), with the job's network rule; a waiting one is left alone. A
     * charging run queues its [successor] behind itself, because a running unique work must not be
     * replaced by itself, and with a delay: WorkManager goes by the battery's status and the run by
     * the plug, and where they differ it would start itself again at once. A run that retries a
     * service that did not answer, or the service's own end with work left, asks for the same wait
     * with [delayed] (and is kept if one waits, as an undelayed one is): the wait bounds how often
     * it comes back (library-36, pipeline-30). The wait is [delayMinutes]; the retries of those two
     * ask for the next of [RetryChain.DELAYS_MINUTES] and stop after the last.
     */
    fun enqueueWhenCharging(
        successor: Boolean = false,
        delayed: Boolean = successor,
        delayMinutes: Long = SUCCESSOR_DELAY_MINUTES,
    ) {
        val constraints =
            Constraints.Builder()
                .setRequiredNetworkType(NetworkType.UNMETERED)
                .setRequiresCharging(true)
                .build()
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
        val constraints =
            Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()
        val request =
            PeriodicWorkRequestBuilder<LibraryWorker>(interval.minutes, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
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

        /** How long the successor of a run that waited for the charger waits at least. */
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
