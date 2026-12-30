package ng.tshia.tiggidytaggidy.shell.settings

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.identify.acoustIdKeys
import ng.tshia.tiggidytaggidy.identify.acoustIdLinker
import ng.tshia.tiggidytaggidy.identify.linkDevice
import ng.tshia.tiggidytaggidy.library.LeftOut
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.library.checkIntervalStore
import ng.tshia.tiggidytaggidy.library.undoStore
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.models.ModelDownloadScheduler
import ng.tshia.tiggidytaggidy.models.ModelGroup
import ng.tshia.tiggidytaggidy.models.genreMoodStore
import ng.tshia.tiggidytaggidy.models.modelStore
import ng.tshia.tiggidytaggidy.pipeline.followNetworkRule
import ng.tshia.tiggidytaggidy.shell.backup.BackupStore
import ng.tshia.tiggidytaggidy.shell.backup.restoreOn
import ng.tshia.tiggidytaggidy.shell.leaveout.LeaveOutController
import ng.tshia.tiggidytaggidy.shell.leaveout.leaveOutSources
import ng.tshia.tiggidytaggidy.shell.owner.acceptAllAtWork
import ng.tshia.tiggidytaggidy.shell.owner.askAcceptAll
import ng.tshia.tiggidytaggidy.shell.owner.startAcceptAll
import ng.tshia.tiggidytaggidy.shell.setup.FixTracker
import ng.tshia.tiggidytaggidy.shell.setup.consentToModels
import ng.tshia.tiggidytaggidy.shell.setup.readSetupFacts
import ng.tshia.tiggidytaggidy.shell.setup.setupStore
import ng.tshia.tiggidytaggidy.shell.setup.stepStatuses
import ng.tshia.tiggidytaggidy.shell.status.StatusDetailsController
import ng.tshia.tiggidytaggidy.shell.status.StatusDetailsReader
import ng.tshia.tiggidytaggidy.shell.status.realStatusDetailsSources

/** The settings' state holder on the real stores, scheduler and model files. */
fun settingsController(
    context: Context,
    scope: CoroutineScope,
    io: CoroutineDispatcher = Dispatchers.IO,
): SettingsController {
    val app = context.applicationContext
    val store = settingsStore(app)
    val intervals = checkIntervalStore(app)
    val models = modelStore(app)
    val genreMood = genreMoodStore(app)
    val setup = setupStore(app)
    val steps = { stepStatuses(readSetupFacts(app), setup::refusals) }
    val undo = undoStore(app)
    val undoSteps = UndoSteps(QueueDatabase.shared(app))
    val leftOut = LeftOut(QueueDatabase.shared(app))
    val backups = BackupStore(app)
    val restore = restoreOn(app)
    val linker = acoustIdLinker(app)
    val keys = acoustIdKeys(app)
    return SettingsController(
        scope = scope,
        io = io,
        store = store,
        read = {
            SettingsInput(
                settings = store.snapshot(),
                interval = store.interval,
                files = models.state(),
                consented = models.hasConsent,
                manifest = Manifest.PINNED,
                steps = steps(),
                genreMoodFiles = genreMood.state(),
                genreMoodConsented = genreMood.hasConsent,
                undoSteps = undoSteps.all().size,
                undoBytes = undo.bytes(),
                leftOutFolders = leftOut.folders().size,
                leftOutSongs = leftOut.songs().size,
                backupSaved = backups.saved,
                openFolders = restore.left()?.openFolders?.size ?: 0,
                acoustId = linker?.let { keys.standing },
            )
        },
        actions =
            SettingsActions(
                changeInterval = {
                    LibraryScheduler(WorkManager.getInstance(app)).changeInterval(intervals, it)
                },
                download = { consentToModels(app) },
                deleteModels = {
                    // The job first, so it cannot write a part file after the delete.
                    ModelDownloadScheduler(WorkManager.getInstance(app), models).cancel()
                    models.delete()
                },
                downloadGenreMood = { consentToModels(app, ModelGroup.GENRE_MOOD) },
                deleteGenreMood = {
                    ModelDownloadScheduler(
                            WorkManager.getInstance(app),
                            genreMood,
                            ModelGroup.GENRE_MOOD,
                        )
                        .cancel()
                    genreMood.delete()
                },
                followNetworkRule = { followNetworkRule(app) },
                deleteUndo = undo::clear,
                linker = linker,
                device = linkDevice,
                askAcceptAll = { askAcceptAll(app) },
                startAcceptAll = { startAcceptAll(app, it) },
                acceptAllAtWork = { acceptAllAtWork(app) },
                requestRun = {
                    LibraryScheduler(WorkManager.getInstance(app))
                        .enqueueFollowUp(ExistingWorkPolicy.KEEP)
                },
            ),
        fixes = FixTracker(steps, setup::recordRefusal),
    )
}

/** Holds the [SettingsController] across a turn of the screen. */
class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    /** The settings on the real system. */
    val controller: SettingsController = settingsController(application, viewModelScope)

    /** The page "Leave out", on the real media index and queue. */
    val leaveOut = LeaveOutController(viewModelScope, Dispatchers.IO, leaveOutSources(application))

    /** The section "What the app is doing", read on the real system. */
    val details =
        StatusDetailsController(
            viewModelScope,
            Dispatchers.IO,
            StatusDetailsReader(realStatusDetailsSources(application)),
        )
}
