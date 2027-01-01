package ng.tshia.tiggidytaggidy

import android.app.Application
import android.util.Log
import androidx.work.Configuration
import androidx.work.WorkManager
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.WrapCounts
import ng.tshia.tiggidytaggidy.library.catchUpRunAtStart
import ng.tshia.tiggidytaggidy.library.checkIntervalStore
import ng.tshia.tiggidytaggidy.library.restoreInterruptedWrites
import ng.tshia.tiggidytaggidy.models.followModelSwitch
import ng.tshia.tiggidytaggidy.models.lyricsModelUpkeep
import ng.tshia.tiggidytaggidy.pipeline.differs
import ng.tshia.tiggidytaggidy.pipeline.followNetworkRule
import ng.tshia.tiggidytaggidy.shell.backup.restoreOn
import ng.tshia.tiggidytaggidy.shell.owner.resumeAcceptAll
import ng.tshia.tiggidytaggidy.shell.wrapup.WrapUpScheduler
import ng.tshia.tiggidytaggidy.update.followUpdates

/** The application: configures WorkManager and starts the library's background jobs. */
class TiggidyApp : Application(), Configuration.Provider {

    /** The coroutine of the catch-up run at the start (library-43); a test waits for its end. */
    internal lateinit var catchUpJob: Job

    /** The coroutine that looks after the lyrics' models (models-49); a test waits for its end. */
    internal lateinit var modelsJob: Job

    /** The coroutine that compares the updates with their switch; a test waits for its end. */
    internal lateinit var updatesJob: Job

    /** What the start calls to go on with an unfinished "Accept all" run; a test puts its own. */
    internal var resumeRun: (Application) -> Unit = ::resumeAcceptAll

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(TiggidyWorkerFactory(this)).build()

    override fun onCreate() {
        super.onCreate()
        // A write that did not end is undone first; the job and the service call it again before
        // their own work, and a second call finds nothing left to do (library-15).
        CoroutineScope(Dispatchers.IO).launch {
            try {
                restoreInterruptedWrites(this@TiggidyApp)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("TiggidyApp", "unfinished writes could not be undone: $e", e)
            }
        }
        // What release 6 remembered of swapped or misspelt names, and what is remembered of an
        // album, a year or a track number that differs, becomes suggestions (no request). Only the
        // end of a run of the job announces suggestions (app-shell-77), so this never does.
        CoroutineScope(Dispatchers.IO).launch {
            try {
                differs(this@TiggidyApp, QueueDatabase.shared(this@TiggidyApp)).syncAll {
                    RunSignal.emit()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("TiggidyApp", "the names to suggest could not be read: $e", e)
            }
        }
        val scheduler = LibraryScheduler(WorkManager.getInstance(this))
        scheduler.start(checkIntervalStore(this).interval)
        // One run without a trigger (library-43): always after a user-requested exit of the process
        // (WorkManager then cancels the trigger job this process was started for), otherwise at
        // most once in 24 hours. Off the main thread: it reads the system's exit records and writes
        // preferences; its end can be waited for ([catchUpJob]).
        catchUpJob =
            CoroutineScope(Dispatchers.IO).launch {
                // A process that died while it restored a backup finishes the settings first
                // (SPEC-backup 13): the run is to follow them.
                try {
                    restoreOn(this@TiggidyApp).applySettings()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("TiggidyApp", "restored settings could not be applied: $e", e)
                }
                followNetworkRule(this@TiggidyApp)
                try {
                    catchUpRunAtStart(this@TiggidyApp, scheduler)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("TiggidyApp", "the catch-up run could not be asked for: $e", e)
                }
                // The one job of 21 June, and the improvements from before they were counted
                // (SPEC-wrap-up 5, 15).
                try {
                    WrapUpScheduler(WorkManager.getInstance(this@TiggidyApp)).enqueue()
                    WrapCounts(QueueDatabase.shared(this@TiggidyApp)).catchUp()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("TiggidyApp", "the Wrap-Up could not be prepared: $e", e)
                }
            }
        // The old model's file goes and a missing one is asked for (models-48, 49). It catches its
        // own failures: the next start or run of the library job tries again.
        modelsJob =
            CoroutineScope(Dispatchers.IO).launch {
                followModelSwitch(this@TiggidyApp)
                lyricsModelUpkeep(this@TiggidyApp).run()
            }
        // An update that is installed by now is forgotten, and its daily job follows the switch
        // (SPEC-auto-update); the next start tries again.
        updatesJob =
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    followUpdates(this@TiggidyApp)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("TiggidyApp", "the updates could not be looked after: $e", e)
                }
            }
        // A run of "Accept all" that was not finished (a killed process, a reboot) goes on.
        // Like every call above, it may not take the start of the process down: the run waits for
        // the next start (WorkManager or the run's files can fail).
        try {
            resumeRun(this)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("TiggidyApp", "an unfinished run of Accept all could not be resumed: $e", e)
        }
    }
}
