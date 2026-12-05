package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.TakeBackResult
import ng.tshia.tiggidytaggidy.pipeline.AligningNow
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
 * reads "queued"). The view's colours come from the cover ([hueOf], SPEC-expressive-look, 15): its
 * hue is found once, from the row's small cover when [show] is given one, else from the large one.
 * The index has no change signal: [show] builds again when the screen comes back and when a run of
 * the job or a finished song is reported ([runs]) (SPEC-app-shell, *The index*).
 */
class SongController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    /** The song this is the state holder of. */
    val uri: Uri,
    private val sources: SongSources,
    private val builder: SongStateBuilder,
    private val covers: CoverSource,
    private val decode: (ByteArray, Int) -> ImageBitmap?,
    private val retry: (Song) -> Unit,
    private val runs: Flow<Unit> = RunSignal.ended,
    private val takeBack: suspend (Song) -> TakeBackResult = { TakeBackResult.NOTHING },
    private val hueOf: (ImageBitmap) -> Int? = { null },
    private val aligning: StateFlow<AligningNow?> = MutableStateFlow(null),
) {
    /** True while this song is the one being aligned (SPEC-expressive-look, 6). */
    val beingAligned: StateFlow<Boolean> =
        aligning
            .map { it?.uri == uri.toString() }
            .stateIn(scope, SharingStarted.Eagerly, aligning.value?.uri == uri.toString())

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

    private class Request(val widthPx: Int, val standIn: ImageBitmap?)

    private val requests = Channel<Request>(Channel.CONFLATED)
    private val tone = MutableStateFlow<Int?>(null)
    private var hueSought = false
    private val built = MutableStateFlow<SongState?>(null)
    private val large = MutableStateFlow<ImageBitmap?>(null)
    private var coverLoaded = false
    private var shownAt: Int? = null

    /** The song to draw; null while it is read, or when the index does not know it. */
    val state: StateFlow<SongState?> = built

    /** The decoded large cover; null while it loads or when the song has none. */
    val cover: StateFlow<ImageBitmap?> = large

    /**
     * The hue the cover names, in degrees; null until it is found, or when the cover names none.
     */
    val coverHue: StateFlow<Int?> = tone

    init {
        scope.launch {
            for (request in requests) {
                // The row's small cover is there at once: with its hue found first, the view
                // comes in already in its colours.
                request.standIn?.let { seekHue(it) }
                val state = withContext(io) { build() }
                built.value = state
                if (state != null && state.hasCover && !coverLoaded) {
                    coverLoaded = true
                    val decoded = withContext(io) { loadCover(request.widthPx) }
                    decoded?.let { seekHue(it) }
                    large.value = decoded
                }
            }
        }
        // A finished run (or song) may have changed this one: build again once it was shown.
        scope.launch { runs.collect { shownAt?.let { show(it) } } }
    }

    /**
     * The screen is on show, [widthPx] wide: builds the state (again) and loads the cover once.
     * [standIn] is the row's small cover when the song was opened from the list.
     */
    fun show(widthPx: Int, standIn: ImageBitmap? = null) {
        shownAt = widthPx
        requests.trySend(Request(widthPx, standIn))
    }

    /** Finds the cover's hue in [picture], once for this screen: a rebuild does not look again. */
    private suspend fun seekHue(picture: ImageBitmap) {
        if (hueSought) return
        hueSought = true
        tone.value = withContext(io) { hueOf(picture) }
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
