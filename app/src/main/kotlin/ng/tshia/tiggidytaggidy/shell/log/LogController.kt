package ng.tshia.tiggidytaggidy.shell.log

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.time.Clock
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.duplicates.MediaStoreTrash
import ng.tshia.tiggidytaggidy.duplicates.SystemTrash
import ng.tshia.tiggidytaggidy.duplicates.TrashedFiles
import ng.tshia.tiggidytaggidy.duplicates.Whereabouts
import ng.tshia.tiggidytaggidy.library.LeftOut
import ng.tshia.tiggidytaggidy.library.MediaStoreSource
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.shell.index.SongIndex

/**
 * The state holder of the log (SPEC-settings-tiles 15 to 18). It only reads: on [io], when asked
 * ([reload]) and at the end of a run while it is [follow]ed. Requests that arrive while it reads
 * are merged into one more read.
 */
class LogController(
    scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val sources: LogSources,
    private val runs: Flow<Unit> = RunSignal.ended,
    /** The clock of each read: the time zone may change while the app is open. */
    private val clock: () -> Clock = Clock::systemDefaultZone,
) {
    private val shown = MutableStateFlow<LogState?>(null)
    private val requests = Channel<Unit>(Channel.CONFLATED)

    /** The log to draw; null until it was read once. */
    val state: StateFlow<LogState?> = shown

    init {
        scope.launch { for (request in requests) read() }
    }

    /** Reads the log again, soon. */
    fun reload() {
        requests.trySend(Unit)
    }

    /** Reads again at the end of every run, until cancelled. */
    suspend fun follow() {
        runs.collect { reload() }
    }

    private suspend fun read() {
        val read =
            withContext(io) {
                try {
                    readLog(sources, clock())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("TiggidyLog", "read the log: $e", e)
                    null
                }
            }
        // A read that failed takes nothing away.
        shown.value = read ?: (shown.value ?: LogState()).copy(unreadable = true)
    }
}

/** The log on the app's own database. */
fun logSources(context: Context): LogSources {
    val database = QueueDatabase.shared(context.applicationContext)
    val undo = UndoSteps(database)
    val queue = SongQueue(database)
    val media = MediaStoreSource(context.applicationContext)
    val leftOut = LeftOut(database)
    val trash = MediaStoreTrash(context.applicationContext)
    return LogSources(
        steps = { limit -> undo.newestFirst(limit, ::logStep) },
        songs = SongIndex(database)::all,
        names = { queue.all().associate { it.uri to it.displayName } },
        leftOut = { leftOut.songOf(it, media)?.displayName },
        trashed = { logTrashed(TrashedFiles(database), trash) },
    )
}

/** What the log says of the files the owner put away: not of one that is at its place again. */
internal fun logTrashed(files: TrashedFiles, system: SystemTrash): List<LogTrashed> {
    val rows = files.all().filter { it.done }
    if (rows.isEmpty()) return emptyList()
    val where = system.where(rows.map { it.file.uri })
    return rows
        .map {
            val now = where[it.file.uri] ?: Whereabouts.UNKNOWN
            LogTrashed(it.file.uri, it.at, it.file.title, it.file.artist, it.file.path, now)
        }
        .filter { it.where != Whereabouts.THERE }
}

/** Holds the [LogController] across a turn of the screen. */
class LogViewModel(application: Application) : AndroidViewModel(application) {
    /** The log on the real system. */
    val controller = LogController(viewModelScope, Dispatchers.IO, logSources(application))
}
