package ng.tshia.tiggidytaggidy.shell.setup

import android.content.Context
import android.os.SystemClock
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.LibraryRun
import ng.tshia.tiggidytaggidy.library.MediaIndex
import ng.tshia.tiggidytaggidy.library.MediaStoreSource
import ng.tshia.tiggidytaggidy.library.ProgressNotifier
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.WorkBudget
import ng.tshia.tiggidytaggidy.library.readPermissionState
import ng.tshia.tiggidytaggidy.library.readPluggedIn
import ng.tshia.tiggidytaggidy.models.ModelGroup
import ng.tshia.tiggidytaggidy.models.followModelSwitch
import ng.tshia.tiggidytaggidy.models.genreMoodStore
import ng.tshia.tiggidytaggidy.models.modelDownloads
import ng.tshia.tiggidytaggidy.models.modelStore
import ng.tshia.tiggidytaggidy.shell.index.IndexScan
import ng.tshia.tiggidytaggidy.shell.index.songIndexer
import ng.tshia.tiggidytaggidy.shell.owner.GrantWorks
import ng.tshia.tiggidytaggidy.shell.owner.thenTakeGrants
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore

/**
 * The first scan on the real library. Its `refresh()` runs on a [LibraryRun] without the row
 * listener: with the listener the run would index every song inside the run's lock and the progress
 * would never show (app-shell-3). The run's sink is never asked, `refresh()` hands nothing over.
 */
fun firstScan(context: Context): FirstScan {
    val database = QueueDatabase.shared(context)
    val queue = SongQueue(database)
    val source = MediaStoreSource(context)
    val run =
        LibraryRun(
            MediaIndex(source, queue),
            queue,
            { SinkResult.NOT_READY },
            source::exists,
            { readPermissionState(context) },
            { readPluggedIn(context) },
            { WorkBudget(SystemClock::elapsedRealtime) },
            ProgressNotifier(context),
        )
    return IndexScan({ run.refresh() }, queue::all, songIndexer(context))
        .asFirstScan()
        .thenTakeGrants { GrantWorks.of(context).visible() }
}

/**
 * The setup flow on the real system: the facts from the device, its store, the first scan, and a
 * consent that is kept and schedules the model download (on an unmetered network, `models`).
 */
fun setupFlow(context: Context): SetupFlow {
    val app = context.applicationContext
    return SetupFlow(
        facts = { readSetupFacts(app) },
        store = setupStore(app),
        scan = firstScan(app),
        storedMode = {
            val settings = settingsStore(app)
            if (settings.writeModeChosen) settings.writeMode else null
        },
        storeMode = { settingsStore(app).storeWriteMode(it) },
        storedExisting = { settingsStore(app).workOnExisting },
        storeExisting = { settingsStore(app).workOnExisting = it },
        countSongs = { MediaStoreSource(app).countInScope() },
        storedBar = {
            val settings = settingsStore(app)
            // The cover's switch in the set is "Fill in missing covers"; "Improve" is the flag.
            BarChoice(
                BarItem.entries
                    .filter {
                        if (it == BarItem.COVER) settings.coverFill else settings.isOnBar(it)
                    }
                    .toSet(),
                settings.coverImprove,
            )
        },
        storeBar = { settingsStore(app).storeBar(it.items, it.improve) },
        storeModelsMetered = { settingsStore(app).modelsMetered = it },
        followModelSwitch = { followModelSwitch(app) },
        giveConsent = { consentToModels(app, it) },
        asksForBackup = true,
        skipGenreMood = { genreMoodStore(app).decide() },
    )
}

/**
 * The user's consent to the download of [group]'s models: keeps it and schedules the download (on
 * an unmetered network, unless the owner's switch allows any). The consent of the other group is
 * not touched and does not cover this one.
 */
fun consentToModels(context: Context, group: ModelGroup = ModelGroup.LYRICS) {
    val app = context.applicationContext
    modelStore(app, group).consent()
    modelDownloads(app, group).enqueue()
}
