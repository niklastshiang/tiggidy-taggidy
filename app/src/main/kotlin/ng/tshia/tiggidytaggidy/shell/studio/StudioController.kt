package ng.tshia.tiggidytaggidy.shell.studio

import android.content.Context
import android.os.SystemClock
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.library.existingSongsStore
import ng.tshia.tiggidytaggidy.pipeline.AlignmentProgress
import ng.tshia.tiggidytaggidy.pipeline.EndedSong
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.SongAtWork
import ng.tshia.tiggidytaggidy.pipeline.canWriteNow
import ng.tshia.tiggidytaggidy.pipeline.ownTextsToTime
import ng.tshia.tiggidytaggidy.pipeline.suggestionStore
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.log.logStep
import ng.tshia.tiggidytaggidy.shell.status.networkWait
import ng.tshia.tiggidytaggidy.shell.status.realStatusSources

/**
 * The state holder of the view behind the status card (SPEC-studio-view 7). It reads on [io], only
 * when asked: once when the view opens and every second while it is open ([follow]). The song in
 * hand is read each time; the last songs and the counts only when a song ended or every
 * [RECENT_EVERY_MS], because they cost the database more.
 */
class StudioController(
    scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val reader: StudioReader,
    /** Milliseconds that only go forward. */
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    private class Read(val at: Long, val ended: List<EndedSong>, val recent: StudioRecent)

    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val current = MutableStateFlow<StudioState?>(null)
    private var last: Read? = null
    private var gapSince: Long? = null

    /**
     * What the view shows; null before the first reading since [open], and what was read stays
     * after a fault.
     */
    val state: StateFlow<StudioState?> = current.asStateFlow()

    init {
        scope.launch {
            for (request in requests) {
                try {
                    current.value = withContext(io) { read() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("TiggidyShell", "the view of the work could not be read: $e", e)
                }
            }
        }
    }

    private fun read(): StudioState {
        val ended = reader.ended()
        val before = last
        val fresh = before != null && before.ended == ended && clock() - before.at < RECENT_EVERY_MS
        val recent =
            if (before != null && fresh) before
            else Read(clock(), ended, reader.recent()).also { last = it }
        return StudioState(work(), recent.recent)
    }

    /**
     * What is in hand now. Between two songs nothing is for a moment: for [GAP_MS] what was shown
     * stays, or the view would blink from song to song.
     */
    private fun work(): StudioWork {
        val read = reader.work()
        val shown = current.value?.work
        if (read.current != null || shown?.current == null) {
            gapSince = null
            return read
        }
        val now = clock()
        val since = gapSince ?: now.also { gapSince = it }
        return if (now - since < GAP_MS) shown else read
    }

    /**
     * The view opens: what an earlier opening read is forgotten, or the view would show an old song
     * and replace it at once (SPEC-studio-view 8).
     */
    fun open() {
        current.value = null
        follow()
    }

    /** Reads what is in hand again, soon. */
    fun follow() {
        requests.trySend(Unit)
    }
}

/** How long the last songs and the counts stand while no song ends. */
internal const val RECENT_EVERY_MS = 15_000L

/** How long the last song in hand stays while no next one is. */
internal const val GAP_MS = 5_000L

/** The view's state holder on the real queue, index, undo data and progress. */
fun realStudioController(
    context: Context,
    scope: CoroutineScope,
    io: CoroutineDispatcher = Dispatchers.IO,
): StudioController =
    StudioController(scope, io, StudioReader(realStudioSources(context.applicationContext)))

/** The sources on the app's own tables; reading them starts no job and writes nothing. */
internal fun realStudioSources(app: Context): StudioSources {
    val database = QueueDatabase.shared(app)
    val queue = SongQueue(database)
    val memory = PipelineMemory(database)
    val undo = UndoSteps(database)
    val suggestions = suggestionStore(app, database)
    val existing = existingSongsStore(app)
    val status = realStatusSources(app)
    return StudioSources(
        atWork = { SongAtWork.shared.current.value },
        ended = { SongAtWork.shared.ended.value },
        service = { AlignmentProgress.now.value },
        row = SongIndex(database)::get,
        queue = { limit -> queue.next(limit, existing.workOnExisting) },
        queued = { queue.toHandOver(existing.workOnExisting) },
        toTime = {
            val canWrite = canWriteNow(app)
            val backlog = existing.workOnExisting
            // The service's own order: the texts the owner pasted come first (SPEC-own-lyrics 5).
            ownTextsToTime(app, database).asSequence().map { it.song } +
                (memory.waiting(backlog).asSequence().map { it.song } +
                        memory.checks(backlog).asSequence().map { it.song })
                    .filter(canWrite)
        },
        changes = { limit -> undo.newestFirst(limit, ::logStep) },
        newestChange = { uri -> undo.newest(uri)?.let(::logStep) },
        suggested = { song -> suggestions.of(song.uri, song.stamp).isNotEmpty() },
        network = { networkWait(status.networkWaiting(), status.lookups()) },
    )
}
