package ng.tshia.tiggidytaggidy.shell.cleanup

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.MediaStoreFiles
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.library.writeGuard
import ng.tshia.tiggidytaggidy.pipeline.AlignmentProgress
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.ownersItemsEnd
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.index.songIndexer
import ng.tshia.tiggidytaggidy.shell.owner.OwnersWrites
import ng.tshia.tiggidytaggidy.shell.owner.memoriesFollow

/** The process's one clean-up; see [cleanUpRun]. */
private object Shared {
    @Volatile var run: CleanUpRun? = null
}

/** The process's one clean-up, on the real files: the page and the song view share it. */
fun cleanUpRun(context: Context): CleanUpRun =
    Shared.run
        ?: synchronized(Shared) {
            Shared.run ?: newCleanUpRun(context.applicationContext).also { Shared.run = it }
        }

internal fun newCleanUpRun(app: Context): CleanUpRun {
    val database = QueueDatabase.shared(app)
    val queue = SongQueue(database)
    val files = MediaStoreFiles(app)
    val indexer = songIndexer(app)
    val cleanUp =
        LyricsCleanUp(
            MediaLibrary(files, queue, writeGuard(app), atTheTap = true),
            { uri -> queue.all().firstOrNull { it.uri == uri } },
            { ownLrcText(files, it) },
            memoriesFollow(database),
            PipelineMemory(database),
            { indexer.update(it) },
            ownersItemsEnd(database),
        )
    return CleanUpRun(
        OwnersWrites.scope,
        cleanUp::clean,
        { AlignmentProgress.now.value != null },
        { UndoSteps(database).nextRun() },
        RunSignal::emit,
    )
}

/**
 * Every song of the index in whose lyrics something is found, by its heading; those the owner took
 * back are left out (SPEC-lyrics-cleanup 12).
 */
fun songsToClean(database: QueueDatabase): List<SongToClean> {
    val memory = PipelineMemory(database)
    return SongIndex(database)
        .all()
        .mapNotNull(::songToClean)
        .filterNot { memory.isTakenBack(it.uri, it.stamp) }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.heading })
}

/** The page's state holder on the real index. */
fun cleanUpController(
    context: Context,
    scope: CoroutineScope,
    io: CoroutineDispatcher = Dispatchers.IO,
): CleanUpController {
    val database = QueueDatabase.shared(context)
    return CleanUpController(scope, io, { songsToClean(database) }, cleanUpRun(context))
}

/** Holds the [CleanUpController] across a turn of the screen; it looks at nothing before. */
class CleanUpViewModel(application: Application) : AndroidViewModel(application) {
    /** The clean-up on the real system. */
    val controller: CleanUpController by lazy { cleanUpController(application, viewModelScope) }
}
