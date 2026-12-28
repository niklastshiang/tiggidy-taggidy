package ng.tshia.tiggidytaggidy.shell.owner

import android.content.Context
import android.os.SystemClock
import android.provider.MediaStore
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import java.io.File
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.library.WorkBudget
import ng.tshia.tiggidytaggidy.library.allocatableBytes
import ng.tshia.tiggidytaggidy.library.restoreInterruptedWrites
import ng.tshia.tiggidytaggidy.library.takeGrantsAtTheTap
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.readLowWithoutCharger
import ng.tshia.tiggidytaggidy.pipeline.suggestionStore
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.shell.song.acceptSuggestions

/**
 * "Accept all" on the real files (library-32); the buttons, the question and the card are
 * app-shell-75. A screen asks the question with [askAcceptAll] (its `numbers`), starts the plan it
 * showed with [startAcceptAll], stops it with [cancelAcceptAll], and reads how far it is from
 * [AcceptAllProgress.SHARED] (or [acceptAllState] when the process began anew).
 */

/** The record of the run, in the app's files. */
fun acceptAllStore(context: Context): AcceptAllStore =
    AcceptAllStore(File(context.applicationContext.filesDir, "accept-all"))

/** The question's plan from the real suggestions, the index and the queue: one query, no file. */
fun askAcceptAll(context: Context): AcceptAllPlan {
    val app = context.applicationContext
    return askAcceptAll(
        suggestionStore(app, QueueDatabase.shared(app)),
        settingsStore(app).coverSwitches,
    )
}

/**
 * Begins the run for [plan], the plan the owner was shown; started twice it is one run. Asks
 * WorkManager once whether the work of an unfinished run is still queued: call it off the main
 * thread.
 */
fun startAcceptAll(context: Context, plan: AcceptAllPlan): Started {
    val app = context.applicationContext
    return AcceptAllStarter(
            acceptAllStore(app),
            UndoSteps(QueueDatabase.shared(app)),
            { AcceptAllScheduler(WorkManager.getInstance(app)).enqueue() },
            workQueued = { acceptAllWorkQueued(app) },
            takeGrants = { uris -> takeGrantsAtTheTap(app, uris) },
        )
        .start(plan)
}

/**
 * Whether WorkManager has work of the run that is waiting or running (false when it cannot say).
 */
private fun acceptAllWorkQueued(app: Context): Boolean =
    try {
        WorkManager.getInstance(app).getWorkInfosForUniqueWork(AcceptAllScheduler.WORK).get().any {
            !it.state.isFinished
        }
    } catch (e: Exception) {
        false
    }

/** "Cancel": the run stops between two songs; what was written stays. */
fun cancelAcceptAll(context: Context) = acceptAllStore(context).requestCancel()

/** How far the run is as the files say it, for a process that began anew; null when none. */
fun acceptAllState(context: Context): AcceptAllState? = acceptAllStore(context).state()

/** Whether a run was begun and has not ended: nothing is taken back meanwhile (SPEC-undo 6). */
fun acceptAllAtWork(context: Context): Boolean = acceptAllStore(context).unfinished()

/** At the app's start: a run that was not finished goes on (a killed process, a reboot). */
fun resumeAcceptAll(context: Context) {
    if (acceptAllAtWork(context)) {
        AcceptAllScheduler(WorkManager.getInstance(context.applicationContext)).enqueue()
    }
}

/**
 * The run on the real files: [AcceptSuggestions] with the job's own bookkeeping, the songs of the
 * queue, the stamps of the index, the phone's charge, and one follow-up run of the job at the end
 * for the names that were accepted. The screens are told every 25 songs and at the end.
 */
internal fun acceptAllRunner(context: Context): AcceptAllRunner {
    val app = context.applicationContext
    val database = QueueDatabase.shared(app)
    val followUp = FollowUpOnce {
        LibraryScheduler(WorkManager.getInstance(app)).enqueueFollowUp(ExistingWorkPolicy.KEEP)
    }
    val index = SongIndex(database)
    val songs by lazy { SongQueue(database).all().associateBy { it.uri } }
    var told = 0
    val run =
        AcceptAllRun(
            store = acceptAllStore(app),
            steps = UndoSteps(database),
            suggestions = suggestionStore(app, database),
            accepting = acceptSuggestions(app, atTheTap = true, followUp::wanted) {},
            songOf = { songs[it] },
            stampOf = { index.get(it)?.stamp },
            titleOf = { uri ->
                index.get(uri)?.let { it.title?.takeIf(String::isNotBlank) ?: it.displayName }
            },
            permitted = { MediaStore.canManageMedia(app) },
            lowBattery = { readLowWithoutCharger(app) },
            budget = { WorkBudget(SystemClock::elapsedRealtime) },
            progress = AcceptAllProgress.SHARED,
            tell = { if (++told % SIGNAL_EVERY == 0) RunSignal.emit() },
            spaceLeft = { allocatableBytes(app, app.filesDir) },
        )
    return AcceptAllRunner {
        try {
            run.run()
        } finally {
            followUp.flush()
            RunSignal.emit()
            // The notification's number is made true, or it goes; this run announces nothing.
            noticeRefresh(app)
        }
    }
}

private const val SIGNAL_EVERY = 25

/**
 * The automatic mode's write of what waits, at the start of a run of the job (app-shell-76): the
 * [AutomaticSweep] on the real stores. [mayContinue] is the run's own rule (charger, work budget).
 * The one follow-up run that an accepted new name asks for is asked once at the end, as in "Accept
 * all"; the screens are told that songs changed.
 */
suspend fun sweepWhatWaits(context: Context, mayContinue: () -> Boolean): SweepResult {
    val app = context.applicationContext
    val database = QueueDatabase.shared(app)
    val followUp = FollowUpOnce {
        LibraryScheduler(WorkManager.getInstance(app)).enqueueFollowUp(ExistingWorkPolicy.KEEP)
    }
    val index = SongIndex(database)
    val memory = PipelineMemory(database)
    val songs by lazy { SongQueue(database).all().associateBy { it.uri } }
    val sweep =
        AutomaticSweep(
            mode = { settingsStore(app).writeMode },
            suggestions = suggestionStore(app, database),
            accepting = acceptSuggestions(app, atTheTap = false, followUp::wanted) {},
            songOf = { songs[it] },
            stampOf = { index.get(it)?.stamp },
            leftAlone = { uri, stamp ->
                memory.recall(uri, stamp) == Memory.Failed || memory.isTakenBack(uri, stamp)
            },
            acceptAllAtWork = { acceptAllAtWork(app) },
            permitted = { MediaStore.canManageMedia(app) },
            switches = { settingsStore(app).coverSwitches },
        )
    return try {
        sweep.sweep(mayContinue)
    } finally {
        followUp.flush()
        RunSignal.emit()
    }
}

/** Builds [AcceptAllWorker] with the real dependencies; other classes are left to WorkManager. */
class AcceptAllWorkerFactory(private val context: Context) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? {
        if (workerClassName != AcceptAllWorker::class.java.name) return null
        return AcceptAllWorker(
            appContext,
            workerParameters,
            { acceptAllRunner(context) },
            AcceptAllScheduler(WorkManager.getInstance(context)),
            { restoreInterruptedWrites(context) },
        )
    }
}
