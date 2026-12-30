package ng.tshia.tiggidytaggidy.shell.duplicates

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.core.database.sqlite.transaction
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.core.qualityVerdict
import ng.tshia.tiggidytaggidy.duplicates.KeptDuplicates
import ng.tshia.tiggidytaggidy.duplicates.MediaStoreTrash
import ng.tshia.tiggidytaggidy.duplicates.SoundPrintMemory
import ng.tshia.tiggidytaggidy.duplicates.SystemTrash
import ng.tshia.tiggidytaggidy.duplicates.TrashedFiles
import ng.tshia.tiggidytaggidy.library.ActiveWrites
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.MediaIndex
import ng.tshia.tiggidytaggidy.library.MediaSource
import ng.tshia.tiggidytaggidy.library.MediaStoreFiles
import ng.tshia.tiggidytaggidy.library.MediaStoreSource
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.quality.deep
import ng.tshia.tiggidytaggidy.shell.awaitsMeasuring
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.index.songIndexer
import ng.tshia.tiggidytaggidy.shell.list.BarViews
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.shell.settings.snapshot

/** The songs of the index as files to compare, judged by the owner's bar. */
fun duplicateFiles(context: Context, database: QueueDatabase): () -> List<DuplicateFile> {
    val index = SongIndex(database)
    val queue = SongQueue(database)
    val quality = QualityMemory(database)
    val views = BarViews(quality::recall)
    val settings = settingsStore(context)
    return {
        val folders = queue.all().associate { it.uri to it.relativePath }
        val now = settings.snapshot()
        views.of(index.all(), now.barItems, now.coverQuality, now.coverSwitches).map { (song, view)
            ->
            val examined = quality.recall(song.uri, song.stamp)
            val verdict = qualityVerdict(song.file, examined.deep)
            val open = awaitsMeasuring(examined, song.file.codec, verdict.light)
            duplicateFile(song, folders[song.uri].orEmpty(), verdict, view, open)
        }
    }
}

/**
 * Songs came back from the trash (SPEC-duplicates 19): the volumes marked for it are read in full,
 * which queues them as songs the owner knows, and [index] reads each. A turn that had one of [uris]
 * when it went must not end it now, so it counts as put back by the owner's tap.
 */
suspend fun readBackIn(
    database: QueueDatabase,
    media: MediaSource,
    uris: List<Uri>,
    index: suspend (Song) -> Unit,
) {
    val queue = SongQueue(database)
    val found = MediaIndex(media, queue).readAgain()
    database.writableDatabase.transaction { for (uri in uris) queue.requeueIn(this, uri) }
    found.forEach { index(it) }
}

/** The duplicates on the app's own database, media index and trash. */
fun duplicatesSources(
    context: Context,
    system: SystemTrash = MediaStoreTrash(context),
): DuplicatesSources {
    val database = QueueDatabase.shared(context)
    val queue = SongQueue(database)
    val indexer = songIndexer(context)
    val writes = ActiveWrites.PROCESS
    return DuplicatesSources(
        files = duplicateFiles(context, database),
        sounds = SoundPrintMemory(database)::sounds,
        kept = KeptDuplicates(database),
        trashed = TrashedFiles(database),
        system = system,
        stamp = MediaStoreFiles(context)::stamp,
        claim = writes::claimWrite,
        release = writes::releaseWrite,
        gone = { uri ->
            queue.all().firstOrNull { it.uri == uri }?.let(queue::remove)
            indexer.remove(uri)
        },
        back = { uris ->
            readBackIn(database, MediaStoreSource(context), uris) { indexer.update(it) }
            LibraryScheduler(WorkManager.getInstance(context))
                .enqueueFollowUp(ExistingWorkPolicy.KEEP)
        },
        changed = RunSignal::emit,
    )
}

/** Holds the [DuplicatesController] across a turn of the screen. */
class DuplicatesViewModel(application: Application) : AndroidViewModel(application) {
    /** The duplicates on the real system. */
    val controller =
        DuplicatesController(viewModelScope, Dispatchers.IO, duplicatesSources(application))
}
