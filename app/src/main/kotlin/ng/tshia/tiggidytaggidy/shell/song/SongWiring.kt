package ng.tshia.tiggidytaggidy.shell.song

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.cover.BeforeCovers
import ng.tshia.tiggidytaggidy.cover.CoverArchiveClient
import ng.tshia.tiggidytaggidy.cover.CoverCandidates
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.HttpPictureHttp
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.MediaStoreFiles
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.library.undoTaker
import ng.tshia.tiggidytaggidy.library.writeGuard
import ng.tshia.tiggidytaggidy.pipeline.AlignmentProgress
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.undoFollow
import ng.tshia.tiggidytaggidy.shell.cleanup.cleanUpRun
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.index.songIndexer
import ng.tshia.tiggidytaggidy.shell.owner.OwnersChoice
import ng.tshia.tiggidytaggidy.shell.owner.OwnersNote
import ng.tshia.tiggidytaggidy.shell.owner.OwnersWrite
import ng.tshia.tiggidytaggidy.shell.owner.OwnersWrites
import ng.tshia.tiggidytaggidy.shell.owner.memoriesFollow
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.shell.settings.snapshot
import ng.tshia.tiggidytaggidy.shell.theme.coverHueOf
import ng.tshia.tiggidytaggidy.tempo.TempoMemory

/** One song's state holder on the real index, queue, memory and library. */
fun songController(
    context: Context,
    uri: Uri,
    scope: CoroutineScope,
    io: CoroutineDispatcher = Dispatchers.IO,
): SongController {
    val app = context.applicationContext
    val database = QueueDatabase.shared(app)
    val index = SongIndex(database)
    val queue = SongQueue(database)
    val memory = PipelineMemory(database)
    val settings = settingsStore(app)
    val retry =
        SongRetry(
            memory,
            IdentityMemory(database),
            CoverMemory(database),
            TempoMemory(database),
            queue,
            LibraryScheduler(WorkManager.getInstance(app)),
        )
    return SongController(
        scope = scope,
        io = io,
        uri = uri,
        sources =
            SongSources(
                row = index::get,
                entry = { wanted -> queue.all().firstOrNull { it.uri == wanted } },
                queued = { it in queue.queuedUris() },
                settings = settings::snapshot,
            ),
        builder =
            SongStateBuilder(
                takenBack = memory::isTakenBack,
                undoWrittenAt = { UndoSteps(database).newest(it)?.createdAt },
                identity = IdentityMemory(database)::recall,
                cover = CoverMemory(database)::recall,
                tempo = TempoMemory(database)::recall,
                recall = memory::recall,
            ),
        covers = LibraryCoverSource(MediaLibrary(MediaStoreFiles(app), queue, writeGuard(app))),
        decode = ::decodeCover,
        retry = retry::retry,
        takeBack = songUndo(app)::takeBack,
        hueOf = ::coverHueOf,
        aligning = AlignmentProgress.now,
        candidates = { row, inFile ->
            withContext(io) {
                CoverCandidates(
                        CoverArchiveClient(HttpPictureHttp()),
                        BeforeCovers(File(app.filesDir, "covers/before"))::get,
                        IdentityMemory(database)::recall,
                    )
                    .load(row.uri, row.stamp, inFile)
            }
        },
        readPicture = { readPicked(app, it) },
        keep = { choice -> keepOwnersChoice(app, uri, choice) },
        // In the process's scope: a write that began is finished when the view is left.
        cleanUp = { song -> OwnersWrites.scope.async { cleanUpRun(app).cleanOne(song) }.await() },
    )
}

/**
 * Writes [choice] into [uri] in the process's scope (SPEC-cover 13, SPEC-explicit 5): through the
 * library and its undo step, then the index learns of it and the list says what became of it.
 */
private fun keepOwnersChoice(app: Context, uri: Uri, choice: OwnersChoice) {
    OwnersWrites.scope.launch {
        val database = QueueDatabase.shared(app)
        val queue = SongQueue(database)
        val song = queue.all().firstOrNull { it.uri == uri } ?: return@launch
        val row = SongIndex(database).get(uri) ?: return@launch
        val library = MediaLibrary(MediaStoreFiles(app), queue, writeGuard(app))
        val owners =
            OwnersWrite(
                CoverArchiveClient(HttpPictureHttp()),
                LibraryCoverSource(library)::cover,
                BeforeCovers(File(app.filesDir, "covers/before"))::keep,
                CoverMemory(database)::remember,
                TempoMemory(database)::rememberOwners,
                write = { result ->
                    val outcome = library.write(listOf(result))
                    (outcome.results[uri] ?: WriteResult.FAILED) to outcome.after[uri]
                },
                follow = memoriesFollow(database),
            )
        val result = owners.keep(song, row.stamp, choice) ?: return@launch
        songIndexer(app).update(song)
        RunSignal.emit()
        OwnersWrites.tell(
            OwnersNote(uri, row.title?.takeIf { it.isNotBlank() } ?: row.displayName, result),
        )
    }
}

/** A picture the owner picked, at most as large as a download may be (SPEC-cover 10). */
private fun readPicked(context: Context, picture: Uri): ByteArray? =
    try {
        context.contentResolver.openInputStream(picture)?.use { input ->
            input.readNBytes(CoverArchiveClient.MAX_BYTES + 1).takeIf {
                it.size <= CoverArchiveClient.MAX_BYTES
            }
        }
    } catch (_: java.io.IOException) {
        null
    } catch (_: SecurityException) {
        null
    }

/** "Take back change" on the real files, memory and index; the list's action uses it too. */
fun songUndo(context: Context): SongUndo {
    val app = context.applicationContext
    val database = QueueDatabase.shared(app)
    val memory = PipelineMemory(database)
    // The memory learns of the undo before the file changes (SPEC-undo, 9).
    val taker =
        undoTaker(app, memory::rememberTakingBack, undoFollow(database)) {
            AlignmentProgress.now.value != null
        }
    val indexer = songIndexer(app)
    return SongUndo(taker::takeBack, memory, { indexer.update(it) })
}

/** Holds the screen's [SongController] across a turn of the screen; one song at a time. */
class SongViewModel(application: Application) : AndroidViewModel(application) {
    private var current: Pair<Uri, SongController>? = null

    /**
     * The owner leaves the view of [uri]: its controller writes what was changed and is dropped, so
     * the song opened again starts with what its file has.
     */
    fun leave(uri: Uri) {
        current?.takeIf { it.first == uri }?.second?.leave()
        current = null
    }

    /** The controller of [uri]; the one of the song before is dropped. */
    fun controller(uri: Uri): SongController {
        current
            ?.takeIf { it.first == uri }
            ?.let {
                return it.second
            }
        return songController(getApplication(), uri, viewModelScope).also { current = uri to it }
    }
}
