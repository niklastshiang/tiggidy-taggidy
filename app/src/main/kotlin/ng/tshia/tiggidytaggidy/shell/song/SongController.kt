package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.TakeBackResult
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot

/** Where a song's values come from; each is read off the main thread. */
class SongSources(
    val row: (Uri) -> IndexedSong?,
    val entry: (Uri) -> Song?,
    val queued: (Uri) -> Boolean,
    val settings: () -> SettingsSnapshot,
)

/**
 * The state holder of one song's screen, without Compose: builds [SongState] with [builder] off the
 * main thread from [sources], loads the large cover through [covers] and [decode]s it sampled down
 * to the screen's width, and carries out Retry ([retry], then builds again, so the lyrics line
 * reads "queued"). The index has no change signal: [show] builds again when the screen comes back
 * and when a run of the job or a finished song is reported ([runs]) (SPEC-app-shell, *The index*).
 */
class SongController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val uri: Uri,
    private val sources: SongSources,
    private val builder: SongStateBuilder,
    private val covers: CoverSource,
    private val decode: (ByteArray, Int) -> ImageBitmap?,
    private val retry: (Song) -> Unit,
    private val runs: Flow<Unit> = RunSignal.ended,
    private val takeBack: suspend (Song) -> TakeBackResult = { TakeBackResult.NOTHING },
) {
    private val undone = MutableStateFlow<TakeBackResult?>(null)

    /** What became of the last "Take back change" on this screen; null before the first. */
    val undoResult: StateFlow<TakeBackResult?> = undone

    /** "Take back change" was confirmed: takes the newest write back, then builds again. */
    fun takeBack(widthPx: Int) {
        scope.launch {
            undone.value =
                withContext(io) { sources.entry(uri)?.let { takeBack(it) } }
                    ?: TakeBackResult.NOTHING
            show(widthPx)
        }
    }

    private val requests = Channel<Int>(Channel.CONFLATED)
    private val built = MutableStateFlow<SongState?>(null)
    private val large = MutableStateFlow<ImageBitmap?>(null)
    private var coverLoaded = false
    private var shownAt: Int? = null

    /** The song to draw; null while it is read, or when the index does not know it. */
    val state: StateFlow<SongState?> = built

    /** The decoded large cover; null while it loads or when the song has none. */
    val cover: StateFlow<ImageBitmap?> = large

    init {
        scope.launch {
            for (widthPx in requests) {
                val state = withContext(io) { build() }
                built.value = state
                if (state != null && state.hasCover && !coverLoaded) {
                    coverLoaded = true
                    large.value = withContext(io) { loadCover(widthPx) }
                }
            }
        }
        // A finished run (or song) may have changed this one: build again once it was shown.
        scope.launch { runs.collect { shownAt?.let(::show) } }
    }

    /** The screen is on show, [widthPx] wide: builds the state (again) and loads the cover once. */
    fun show(widthPx: Int) {
        shownAt = widthPx
        requests.trySend(widthPx)
    }

    /** Retry was pressed: clears the song's memory, queues it again, then builds again. */
    fun retry(widthPx: Int) {
        scope.launch {
            withContext(io) { sources.entry(uri)?.let(retry) }
            show(widthPx)
        }
    }

    private fun build(): SongState? {
        val row = sources.row(uri) ?: return null
        val entry = sources.entry(uri) ?: return null
        return builder.build(row, entry, sources.queued(uri), sources.settings())
    }

    private suspend fun loadCover(widthPx: Int): ImageBitmap? {
        val entry = sources.entry(uri) ?: return null
        val bytes = covers.cover(entry) ?: return null
        return decode(bytes, widthPx)
    }
}
