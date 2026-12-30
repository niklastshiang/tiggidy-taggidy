package ng.tshia.tiggidytaggidy.shell.backup

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.backup.BackupFiles
import ng.tshia.tiggidytaggidy.backup.BackupSettings
import ng.tshia.tiggidytaggidy.backup.Restore
import ng.tshia.tiggidytaggidy.identify.acoustIdKeys
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.MediaStoreSource
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.checkIntervalStore
import ng.tshia.tiggidytaggidy.models.followModelSwitch
import ng.tshia.tiggidytaggidy.pipeline.followNetworkRule
import ng.tshia.tiggidytaggidy.shell.leaveout.leaveOutSources
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.shell.setup.setupStore

/** Restoring on the real stores; the interval also changes the periodic run. */
fun restoreOn(context: Context): Restore {
    val app = context.applicationContext
    val store = settingsStore(app)
    return Restore(
        QueueDatabase.shared(app),
        MediaStoreSource(app),
        store,
        BackupSettings(store, { followNetworkRule(app) }, { followModelSwitch(app) }) {
            LibraryScheduler(WorkManager.getInstance(app))
                .changeInterval(checkIntervalStore(app), it)
        },
        acoustIdKeys(app),
    )
}

/**
 * At the start of a run: a folder of the restored backup that has songs by now is not open any more
 * (SPEC-backup 11). A failure is logged and waits for the next run; it stops nothing.
 */
fun settleRestoredFolders(
    context: Context,
    settle: () -> Boolean = restoreOn(context)::settleFolders,
) {
    try {
        val _ = settle()
    } catch (e: RuntimeException) {
        Log.w("TiggidyBackup", "the open folders could not be settled: $e", e)
    }
}

/** When the last backup was saved, in the app's "backup" preferences. */
class BackupStore(context: Context) {
    private val prefs = context.getSharedPreferences("backup", Context.MODE_PRIVATE)

    /** In milliseconds; null: never. */
    var saved: Long?
        get() = prefs.getLong(SAVED_KEY, 0).takeIf { it > 0 }
        set(value) = prefs.edit { putLong(SAVED_KEY, value ?: 0) }

    private companion object {
        const val SAVED_KEY = "saved"
    }
}

/** What saving and restoring touch on the real system. */
fun backupSources(context: Context): BackupSources {
    val app = context.applicationContext
    val outside = leaveOutSources(app)
    val store = BackupStore(app)
    return BackupSources(
        restore = restoreOn(app),
        files = BackupFiles(app.contentResolver),
        version = BuildConfig.VERSION_NAME,
        now = System::currentTimeMillis,
        saved = { store.saved },
        keepSaved = { store.saved = it },
        keyThere = { acoustIdKeys(app).userKey != null },
        folders = { outside.folders()?.keys },
        drop = outside.drop,
        // Before the setup is over nothing runs; its first scan reads the songs.
        readAgain = { if (setupStore(app).finished) outside.readAgain() else emptyList() },
        index = outside.index,
        startRun = { if (setupStore(app).finished) outside.startRun() },
        changed = outside.changed,
    )
}

/** Holds the [BackupController] across a turn of the screen. */
class BackupViewModel(application: Application) : AndroidViewModel(application) {
    /** Saving and restoring on the real system. */
    val controller = BackupController(viewModelScope, Dispatchers.IO, backupSources(application))
}
