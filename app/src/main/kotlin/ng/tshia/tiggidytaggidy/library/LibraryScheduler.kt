package ng.tshia.tiggidytaggidy.library

import android.provider.MediaStore
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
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
     * manual as well.
     */
    fun enqueueFollowUp(
        policy: ExistingWorkPolicy,
        manual: Boolean = false,
        continuation: Boolean = false,
    ) {
        val constraints =
            Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()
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
     * Registers the one-time run that waits for the charger (SPEC-library, *Work that waits for the
     * charger starts when it comes*), with the job's network rule; [policy] KEEP leaves a waiting
     * one alone. A charging run that queues its successor passes APPEND_OR_REPLACE, as the trigger
     * run does, because a running unique work must not be replaced by itself.
     */
    fun enqueueWhenCharging(policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
        val constraints =
            Constraints.Builder()
                .setRequiredNetworkType(NetworkType.UNMETERED)
                .setRequiresCharging(true)
                .build()
        val request =
            OneTimeWorkRequestBuilder<LibraryWorker>()
                .setConstraints(constraints)
                .addTag(CHARGING_TAG)
                .build()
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
