package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.readPluggedIn
import ng.tshia.tiggidytaggidy.models.FileState
import ng.tshia.tiggidytaggidy.models.modelStore
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore

/**
 * `pipeline`'s step after each run of the job with the real battery check, plug state, model files,
 * lyrics setting and service start.
 */
fun alignmentStep(context: Context, memory: PipelineMemory): AfterRun =
    AfterRun(
        BatteryCheck(
            { memory.waiting().size },
            { readBatteryExempt(context) },
            BatteryNotifier(context),
        ),
        { readPluggedIn(context) },
        { modelStore(context).state().values.all { it == FileState.Ready } },
        { manual -> AlignmentService.start(context, manual) },
        { settingsStore(context).lyricsWanted },
    )

/**
 * The owner's "Synchronise now" (SPEC-app-shell, *The list*; SPEC-pipeline, *The service's loop*).
 * The manual run is a state that lives in two places and nowhere else: the one-time run of the job
 * ([LibraryScheduler.enqueueFollowUp] with `manual`, its own network rules stay), whose step after
 * the run may start the alignment service unplugged, and the service's start intent, which tells
 * its loop to go on unplugged until the charge is low. Both end by themselves, the service with its
 * loop, the work request with the work; nothing is stored, so no restart can leave it on. The
 * alignment of the songs that already wait starts at once, without waiting for the job's network.
 */
class ManualSync(private val scheduler: LibraryScheduler, private val alignment: AfterRun) {
    /**
     * Starts the run. [AfterRun] may touch the database, so call this off the main thread. Songs
     * that get their text from this run's lookups are aligned too: the service reads the memory
     * before every song, and the job's own step starts it again if it has already ended.
     */
    fun start() {
        scheduler.enqueueFollowUp(ExistingWorkPolicy.APPEND_OR_REPLACE, manual = true)
        alignment.run(manual = true)
    }

    companion object {
        /** [ManualSync] on the real work manager and the real alignment step. */
        fun of(context: Context, memory: PipelineMemory): ManualSync =
            ManualSync(
                LibraryScheduler(WorkManager.getInstance(context)),
                alignmentStep(context, memory),
            )
    }
}
