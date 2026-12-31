package ng.tshia.tiggidytaggidy.shell.list

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.LeftOut
import ng.tshia.tiggidytaggidy.library.MediaStoreSource
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.RunProgress
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.library.WrapCounts
import ng.tshia.tiggidytaggidy.library.storageShort
import ng.tshia.tiggidytaggidy.library.undoTaker
import ng.tshia.tiggidytaggidy.models.ModelGroup
import ng.tshia.tiggidytaggidy.models.genreMoodStore
import ng.tshia.tiggidytaggidy.pipeline.AlignmentProgress
import ng.tshia.tiggidytaggidy.pipeline.AlignmentService
import ng.tshia.tiggidytaggidy.pipeline.ManualSync
import ng.tshia.tiggidytaggidy.pipeline.OwnersLyrics
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.suggestionStore
import ng.tshia.tiggidytaggidy.pipeline.undoFollow
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.Answers
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.index.songIndexer
import ng.tshia.tiggidytaggidy.shell.index.thumbnailFolder
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllProgress
import ng.tshia.tiggidytaggidy.shell.owner.GrantPassOutcome
import ng.tshia.tiggidytaggidy.shell.owner.GrantWorks
import ng.tshia.tiggidytaggidy.shell.owner.acceptAllAtWork
import ng.tshia.tiggidytaggidy.shell.owner.acceptAllStore
import ng.tshia.tiggidytaggidy.shell.owner.askAcceptAll
import ng.tshia.tiggidytaggidy.shell.owner.cancelAcceptAll
import ng.tshia.tiggidytaggidy.shell.owner.dropIfTakenBack
import ng.tshia.tiggidytaggidy.shell.owner.startAcceptAll
import ng.tshia.tiggidytaggidy.shell.owner.stateUnlessTakenBack
import ng.tshia.tiggidytaggidy.shell.settings.foldStore
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.shell.settings.snapshot
import ng.tshia.tiggidytaggidy.shell.setup.consentToModels
import ng.tshia.tiggidytaggidy.shell.setup.firstScan
import ng.tshia.tiggidytaggidy.shell.setup.readSetupFacts
import ng.tshia.tiggidytaggidy.shell.setup.setupStore
import ng.tshia.tiggidytaggidy.shell.setup.stepStatuses
import ng.tshia.tiggidytaggidy.shell.status.StatusController
import ng.tshia.tiggidytaggidy.shell.status.StatusReader
import ng.tshia.tiggidytaggidy.shell.status.realStatusSources
import ng.tshia.tiggidytaggidy.shell.unfillableFrom

/** What the owner opened stays open until the process ends (SPEC-long-list 8). */
private val processFolds = GroupFolds()

/** The list's state holder on the real index, memory, settings and alignment service. */
fun listController(
    context: Context,
    scope: CoroutineScope,
    io: CoroutineDispatcher = Dispatchers.IO,
): ListController {
    val app = context.applicationContext
    val database = QueueDatabase.shared(app)
    val index = SongIndex(database)
    val queue = SongQueue(database)
    val memory = PipelineMemory(database)
    val settings = settingsStore(app)
    val setup = setupStore(app)
    val scan = firstScan(app)
    val short = storageShort(app)
    val taker =
        undoTaker(app, memory::rememberTakingBack, undoFollow(database)) {
            AlignmentProgress.now.value != null || acceptAllAtWork(app)
        }
    val genreMood = genreMoodStore(app)
    val indexer = songIndexer(app)
    val media = MediaStoreSource(app)
    val leftOut = LeftOut(database)
    val leftOutSong = { uri: Uri -> leftOut.songOf(uri, media) }
    val lastRun =
        LastRunUndo(
            taker::takeBackLastRun,
            queue::all,
            memory,
            { indexer.update(it) },
            taker::takeBackRun,
            leftOut = leftOutSong,
        )
    return ListController(
        scope = scope,
        io = io,
        sources =
            ListSources(
                songs = index::all,
                queued = queue::queuedUris,
                settings = settings::snapshot,
                steps = { stepStatuses(readSetupFacts(app), setup::refusals) },
                toCheck = { memory.checks(settings.workOnExisting).size },
                storageShort = short::isShort,
                lastRunSongs = taker::songsOfLastRun,
                lastRunId = taker::lastRunId,
                lastRunList = { run ->
                    val known = queue.all().associateByTo(mutableMapOf()) { it.uri }
                    taker
                        .songsOfRunList(run) { uri ->
                            known[uri] ?: leftOutSong(uri)?.also { known[uri] = it }
                        }
                        ?.let { songs ->
                            runRows(songs, known, index.all().associateBy { it.uri })
                        }
                },
                answers = {
                    val suggestions = suggestionStore(app, database)
                    Answers(suggestions.waitingKinds(), Declined(database).all())
                },
                genreMoodOpen = genreMood::offerOpen,
                grantsLeft = GrantPassOutcome::songsLeft,
                unseen = queue::unseen,
                ownTexts = OwnersLyrics(database)::states,
                keepShare = { done, total ->
                    WrapCounts(database).keepShare(LocalDate.now(), done, total)
                },
            ),
        builder =
            ListStateBuilder(
                memory::recall,
                takenBack = memory::isTakenBack,
                folds = processFolds,
                views = BarViews(QualityMemory(database)::recall, unfillableFrom(database)),
            ),
        fold = foldStore(app),
        aligning = AlignmentProgress.now,
        scan = scan::run,
        cancelAlignment = { AlignmentService.cancelIntent(app).send() },
        synchroniseNow = ManualSync.of(app, memory)::start,
        recordRefusal = setup::recordRefusal,
        takeBackLastRun = lastRun::takeBack,
        songsOfRun = taker::songsOfRun,
        takeBackRun = lastRun::takeBackRun,
        acceptGenreMood = { consentToModels(app, ModelGroup.GENRE_MOOD) },
        declineGenreMood = genreMood::decide,
        acceptAll = realAcceptAllDesk(app),
        // Only the owner's tap starts a pass from the list; it runs on the pass's own scope.
        startGrantPass = { GrantWorks.of(app).visible() },
        markSeen = queue::markSeen,
        status =
            StatusController(
                scope,
                io,
                StatusReader(realStatusSources(app)),
                triggers = statusTriggers(),
            ),
    )
}

/**
 * What makes the status card read its facts again besides the list (SPEC-status 5): a run's end,
 * and the run's progress, at most once a second.
 */
private fun statusTriggers(): Flow<Unit> =
    merge(
        RunSignal.ended,
        RunProgress.shared.state.transform {
            emit(Unit)
            delay(PROGRESS_REST_MS)
        },
    )

private const val PROGRESS_REST_MS = 1_000L

/** "Accept all" on the real suggestions, files and WorkManager (library-32). */
fun realAcceptAllDesk(app: Context): AcceptAllDesk {
    val progress = AcceptAllProgress.SHARED
    return AcceptAllDesk(
        ask = { askAcceptAll(app) },
        start = { plan ->
            // What a run that ended left in this process is not the new one's state.
            if (progress.now.value?.end != null) progress.set(null)
            startAcceptAll(app, plan)
        },
        cancel = { cancelAcceptAll(app) },
        dismiss = {
            acceptAllStore(app).forget()
            if (progress.now.value?.end != null) progress.set(null)
        },
        live = progress.now,
        stored = {
            val undo = UndoSteps(QueueDatabase.shared(app))
            val steps = { run: Long -> undo.hasStepOfRun(run) }
            // The card of this process goes too when its songs were taken back one by one.
            progress.dropIfTakenBack(steps)
            acceptAllStore(app).stateUnlessTakenBack(steps)
        },
    )
}

/** [ThumbnailLoader] on the cache folder: [BitmapFactory] decodes the small file on [io]. */
class CacheThumbnailLoader(
    private val folder: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ThumbnailLoader {
    override suspend fun load(name: String): ImageBitmap? =
        withContext(io) {
            File(folder, name)
                .takeIf { it.isFile }
                ?.let { BitmapFactory.decodeFile(it.path) }
                ?.asImageBitmap()
        }
}

/** The thumbnail loader on the real cache folder. */
fun thumbnailLoader(context: Context): ThumbnailLoader =
    CacheThumbnailLoader(thumbnailFolder(context))
