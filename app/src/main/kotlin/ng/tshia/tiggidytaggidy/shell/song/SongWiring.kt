package ng.tshia.tiggidytaggidy.shell.song

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.cover.BeforeCovers
import ng.tshia.tiggidytaggidy.cover.CoverArchiveClient
import ng.tshia.tiggidytaggidy.cover.CoverCandidates
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.cover.HttpPictureHttp
import ng.tshia.tiggidytaggidy.cover.Pictures
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.library.ActiveWrites
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.MediaFiles
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.MediaStoreFiles
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.WaitingKind
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.library.readPluggedIn
import ng.tshia.tiggidytaggidy.library.undoTaker
import ng.tshia.tiggidytaggidy.library.writeGuard
import ng.tshia.tiggidytaggidy.loudness.LoudnessMemory
import ng.tshia.tiggidytaggidy.pipeline.AlignmentProgress
import ng.tshia.tiggidytaggidy.pipeline.AskAgain
import ng.tshia.tiggidytaggidy.pipeline.AssignedSong
import ng.tshia.tiggidytaggidy.pipeline.NewName
import ng.tshia.tiggidytaggidy.pipeline.OwnersLyrics
import ng.tshia.tiggidytaggidy.pipeline.OwnersWords
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.differs
import ng.tshia.tiggidytaggidy.pipeline.itemsThere
import ng.tshia.tiggidytaggidy.pipeline.lookupClaim
import ng.tshia.tiggidytaggidy.pipeline.moodModels
import ng.tshia.tiggidytaggidy.pipeline.ownersItemsEnd
import ng.tshia.tiggidytaggidy.pipeline.songExtras
import ng.tshia.tiggidytaggidy.pipeline.songLookup
import ng.tshia.tiggidytaggidy.pipeline.suggestionStore
import ng.tshia.tiggidytaggidy.pipeline.undoFollow
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.cleanup.cleanUpRun
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.index.songIndexer
import ng.tshia.tiggidytaggidy.shell.leaveout.leaveSongOut
import ng.tshia.tiggidytaggidy.shell.owner.AcceptSuggestions
import ng.tshia.tiggidytaggidy.shell.owner.ChangedPart
import ng.tshia.tiggidytaggidy.shell.owner.OwnersChoice
import ng.tshia.tiggidytaggidy.shell.owner.OwnersNote
import ng.tshia.tiggidytaggidy.shell.owner.OwnersWrite
import ng.tshia.tiggidytaggidy.shell.owner.OwnersWrites
import ng.tshia.tiggidytaggidy.shell.owner.TakeBack
import ng.tshia.tiggidytaggidy.shell.owner.acceptAllAtWork
import ng.tshia.tiggidytaggidy.shell.owner.keepOwnText
import ng.tshia.tiggidytaggidy.shell.owner.memoriesFollow
import ng.tshia.tiggidytaggidy.shell.parts.UndoCardState
import ng.tshia.tiggidytaggidy.shell.settings.SettingsStore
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
    /** The media store the way back reads the file's stamp from; the system's by default. */
    files: MediaFiles = MediaStoreFiles(context.applicationContext),
    /** The follow-up run after a way back: one run of the job, as Start over asks for it. */
    startFollowUp: () -> Unit = {
        LibraryScheduler(WorkManager.getInstance(context.applicationContext))
            .enqueueFollowUp(ExistingWorkPolicy.KEEP)
    },
    /** Whether the phone is plugged in now; the job hands songs over only then. */
    pluggedIn: () -> Boolean = { readPluggedIn(context.applicationContext) },
): SongController {
    val app = context.applicationContext
    val database = QueueDatabase.shared(app)
    val index = SongIndex(database)
    val queue = SongQueue(database)
    val memory = PipelineMemory(database)
    val settings = settingsStore(app)
    // The card reads the steps and the file's stamp and nothing else: it takes nothing back.
    val cards =
        undoTaker(app, takingBack = {}, moved = { _, _, _ -> }, working = { false }, files = files)
    val coversFound =
        CoversFound(database, File(app.filesDir, "covers/found"), prepare = preparing(settings))
    val lyricsThere = itemsThere(app, database)
    val retry =
        SongRetry(
            MediaLibrary(files, queue, writeGuard(app)),
            database,
            memory,
            IdentityMemory(database),
            CoverMemory(database),
            TempoMemory(database),
            QualityMemory(database),
            GenreMoodMemory(database),
            coversFound,
            suggestionStore(app, database),
            queue,
            startFollowUp,
            ActiveWrites.PROCESS::whileIdle,
            pluggedIn,
            io,
        )
    val lookup =
        songLookup(app, database, queue) { work ->
            lookupClaim({ AlignmentProgress.now.value != null }, { acceptAllAtWork(app) }, work)
        }
    // The way back reads the file's stamp through the library and writes only the database: its
    // library never asks for write access (SPEC-standings 12, 14).
    val takeBackNo =
        TakeBack(
            library = MediaLibrary(files, queue, writeGuard(app)),
            database = database,
            queue = queue,
            askAgain =
                AskAgain(
                    memory,
                    IdentityMemory(database),
                    CoverMemory(database),
                    GenreMoodMemory(database),
                ),
            suggestions = suggestionStore(app, database),
            held = ActiveWrites.PROCESS::whileIdle,
            followUp = startFollowUp,
            pluggedIn = pluggedIn,
            leftAlone = memory::isLeftAlone,
            judge = { differs(app, database).sync(it) },
            io = io,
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
                lyricsSettled = { wanted ->
                    index.get(wanted)?.let {
                        lyricsThere(wanted, it.stamp, SuggestionItem.LYRICS)
                    } == true
                },
            ),
        builder =
            SongStateBuilder(
                takenBack = memory::isTakenBack,
                undoCard = { uri -> cards.cardOf(uri)?.let(UndoCardState::of) },
                identity = IdentityMemory(database)::recall,
                cover = CoverMemory(database)::recall,
                tempo = TempoMemory(database)::recall,
                loudness = LoudnessMemory(database)::recall,
                examined = QualityMemory(database)::recall,
                genreMood = GenreMoodMemory(database)::recall,
                moodModelsReady = { moodModels(app) != null },
                declined = Declined(database)::of,
                waiting = { song ->
                    suggestionStore(app, database).of(song.uri, song.stamp).map {
                        WaitingKind(it.uri, it.stamp, it.item, it.kind)
                    }
                },
                ownText = { OwnersLyrics(database).of(it)?.state },
                recall = memory::recall,
            ),
        covers = LibraryCoverSource(MediaLibrary(MediaStoreFiles(app), queue, writeGuard(app))),
        decode = ::decodeCover,
        starter = retry::startOver,
        takeBack = { song -> OwnersWrites.inTurn { songUndo(app).takeBack(song) } },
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
        keep = { choice, picture -> keepOwnersChoice(app, uri, choice, picture) },
        cleanUp = { song -> OwnersWrites.inTurn { cleanUpRun(app).cleanOne(song) } },
        desk =
            suggestionDesk(
                suggestionStore(app, database),
                lazy { acceptSuggestions(app, atTheTap = true, files = files) },
                differs(app, database)::sync,
                RunSignal::emit,
            ),
        kept = coversFound,
        beforeApp = BeforeCovers(File(app.filesDir, "covers/before"))::get,
        wayBack = takeBackNo::takeBack,
        lookup = { song ->
            // In the owner's turn, in the place of a run of the job, never beside the alignment or
            // "Accept all" (SPEC-suggestions 17); the screens read again when it is over.
            OwnersWrites.inTurn { lookup.lookUp(song) }.also { RunSignal.emit() }
        },
        keepOwnText = { keepOwnText(app, uri) },
        leaveOut = { song -> OwnersWrites.scope.launch { leaveSongOut(app, song) } },
    )
}

/**
 * Writes [choice] into [uri] in the process's scope (SPEC-cover 13, SPEC-explicit 5): through the
 * library and its undo step, then the index learns of it and the list says what became of it. The
 * list shows a chosen cover's [picture] meanwhile.
 */
fun keepOwnersChoice(
    app: Context,
    uri: Uri,
    choice: OwnersChoice,
    picture: ImageBitmap?,
    /** The file the owner chose for; a changed one is not written. Null: as the index has it. */
    shownFor: FileStamp? = null,
) {
    picture?.let { OwnersWrites.coverChosen(uri, it) }
    OwnersWrites.scope.launch {
        var before: IndexedSong? = null
        var written = false
        try {
            OwnersWrites.inTurn {
                before = SongIndex(QueueDatabase.shared(app)).get(uri)
                written = before?.let { writeOwnersChoice(app, it, choice, shownFor) } ?: false
            }
        } finally {
            picture?.let {
                if (written) OwnersWrites.coverWritten(uri, it, before?.thumbnail)
                else OwnersWrites.letCoverGo(uri, it)
            }
        }
    }
}

/** The owner's own write over [library], with the memories of the song view's choices. */
private fun ownersWrite(
    app: Context,
    database: QueueDatabase,
    queue: SongQueue,
    library: MediaLibrary,
): OwnersWrite {
    val assignedSong =
        AssignedSong(
            database,
            PipelineMemory(database),
            IdentityMemory(database),
            CoverMemory(database),
            GenreMoodMemory(database),
            queue,
            OwnersWords.PROCESS,
        ) {
            LibraryScheduler(WorkManager.getInstance(app)).enqueueFollowUp(ExistingWorkPolicy.KEEP)
        }
    return OwnersWrite(
        CoverArchiveClient(HttpPictureHttp()),
        LibraryCoverSource(library)::cover,
        BeforeCovers(File(app.filesDir, "covers/before"))::keep,
        CoverMemory(database)::remember,
        TempoMemory(database)::rememberOwners,
        write = { result ->
            val outcome = library.write(listOf(result))
            (outcome.results[result.song.uri] ?: WriteResult.FAILED) to
                outcome.after[result.song.uri]
        },
        follow = memoriesFollow(database),
        prepare = preparing(settingsStore(app)),
        ended = ownersItemsEnd(database),
        assigned = { song, after, said ->
            assignedSong.written(song, after, said.identity, said.declined)
        },
        newName =
            NewName(
                PipelineMemory(database),
                IdentityMemory(database),
                CoverMemory(database),
                GenreMoodMemory(database),
                queue::requeue,
            ) {
                LibraryScheduler(WorkManager.getInstance(app))
                    .enqueueFollowUp(ExistingWorkPolicy.KEEP)
            }::written,
    )
}

/** Writes [choice] into the song of [row]; whether its cover is in the file now. */
private suspend fun writeOwnersChoice(
    app: Context,
    row: IndexedSong,
    choice: OwnersChoice,
    shownFor: FileStamp?,
): Boolean {
    val uri = row.uri
    val database = QueueDatabase.shared(app)
    val queue = SongQueue(database)
    val song = queue.all().firstOrNull { it.uri == uri } ?: return false
    val library = MediaLibrary(MediaStoreFiles(app), queue, writeGuard(app), atTheTap = true)
    val owners = ownersWrite(app, database, queue, library)
    val result =
        if (shownFor == null || shownFor == row.stamp) owners.keep(song, row.stamp, choice)
        else owners.behind(choice)
    if (result == null) return false
    songIndexer(app).update(song)
    RunSignal.emit()
    OwnersWrites.tell(
        OwnersNote(uri, row.title?.takeIf { it.isNotBlank() } ?: row.displayName, result),
    )
    return ChangedPart.COVER in result.written
}

/**
 * "Accept" for one song (library-30): the real library with its guard, the job's own extras and
 * memories, the new-name lookups and the index. No screen uses it yet (app-shell-74).
 */
fun acceptSuggestions(
    app: Context,
    /**
     * The owner's tap starts the writes (the song view, "Accept all"); false for the automatic
     * sweep, which sends no write request without the permission to manage media
     * (SPEC-write-grants, "R4").
     */
    atTheTap: Boolean,
    /** The new-name lookups are to run: by default one follow-up run of the job, at once. */
    startFollowUp: () -> Unit = {
        LibraryScheduler(WorkManager.getInstance(app)).enqueueFollowUp(ExistingWorkPolicy.KEEP)
    },
    /** The media store the file's stamp and bytes are read from; the system's by default. */
    files: MediaFiles = MediaStoreFiles(app),
    /** Tells the screens that a song changed, after the index has read it again. */
    signal: () -> Unit = RunSignal::emit,
): AcceptSuggestions {
    val database = QueueDatabase.shared(app)
    val queue = SongQueue(database)
    val index = SongIndex(database)
    val active = ActiveWrites.PROCESS
    val library = MediaLibrary(files, queue, writeGuard(app), atTheTap = atTheTap)
    return AcceptSuggestions(
        library = library,
        suggestions = suggestionStore(app, database),
        indexed = index::get,
        memory = PipelineMemory(database),
        extras = songExtras(app, database, queue),
        checkWanted = { settingsStore(app).checkLyrics },
        newName = { song, after ->
            NewName(
                    PipelineMemory(database),
                    IdentityMemory(database),
                    CoverMemory(database),
                    GenreMoodMemory(database),
                    queue::requeue,
                    startFollowUp,
                )
                .written(song, after)
        },
        reindex = { song ->
            songIndexer(app).update(song)
            signal()
        },
        busy = active::hasUri,
        held = active::whileIdle,
        followPending = { SafetyRows(database).following(it).isNotEmpty() },
        follow = memoriesFollow(database),
        owners = ownersWrite(app, database, queue, library),
        settle = { writeGuard(app).settlePending(it, MediaStoreFiles(app)) },
    )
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
            AlignmentProgress.now.value != null || acceptAllAtWork(app)
        }
    val indexer = songIndexer(app)
    return SongUndo(taker::takeBack, memory, { indexer.update(it) })
}

/** Holds the screen's [SongController] across a turn of the screen; one song at a time. */
class SongViewModel(application: Application) : AndroidViewModel(application) {
    /** The open song's controller, and the scope it lives in, which ends with the view. */
    private class Open(val uri: Uri, val controller: SongController, val scope: CoroutineScope)

    private var current: Open? = null

    /**
     * The owner leaves the view of [uri]: its controller writes what was changed and is dropped, so
     * the song opened again starts with what its file has.
     */
    fun leave(uri: Uri) {
        current?.takeIf { it.uri == uri }?.controller?.leave()
        drop()
    }

    private fun drop() {
        current?.scope?.cancel()
        current = null
    }

    /** The controller of [uri]; the one of the song before is dropped. */
    fun controller(uri: Uri): SongController {
        current
            ?.takeIf { it.uri == uri }
            ?.let {
                return it.controller
            }
        drop()
        val views = viewModelScope.coroutineContext
        val scope = CoroutineScope(views + SupervisorJob(views[Job]))
        val controller = songController(getApplication(), uri, scope)
        current = Open(uri, controller, scope)
        return controller
    }
}

/** A picture as a write takes it, within the limit the owner has at that moment. */
private fun preparing(settings: SettingsStore): (ByteArray) -> ByteArray? = {
    Pictures.prepared(it, settings.coverMaxSide)
}
