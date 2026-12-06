package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.cover.ArchiveNote
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.Candidates
import ng.tshia.tiggidytaggidy.cover.Pictures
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
    /** The swipe's candidates for the song as indexed, with the file's cover (SPEC-cover 12). */
    private val candidates: suspend (IndexedSong, ByteArray?) -> Candidates = { _, _ ->
        Candidates(listOf(Candidate.PickPicture), null)
    },
    /** The bytes of a picture the owner picked; null when it cannot be read. */
    private val readPicture: (Uri) -> ByteArray? = { null },
    /** A picture's size; null when it cannot be read. */
    private val pictureSize: (ByteArray) -> CoverSize? = ::sizeOfPicture,
    /** Writes the cover the owner left the view with, beyond the view's life (SPEC-cover 13). */
    private val keepCover: (Candidate) -> Unit = {},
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
        fileHue = withContext(io) { hueOf(picture) }
        tone.value = fileHue
    }

    private val swiping = MutableStateFlow<SwipeView?>(null)
    private var swipeAsked = false
    private var fileHue: Int? = null
    private var settling: Job? = null
    private var shownPage = 0
    private var left = false

    /** The swipe's pages; null until the first swipe has loaded them (SPEC-cover 12). */
    val swipe: StateFlow<SwipeView?> = swiping

    /** The owner began to swipe: loads the candidates, once for this screen. */
    fun loadSwipe(widthPx: Int) {
        if (swipeAsked) return
        swipeAsked = true
        scope.launch {
            swiping.value =
                withContext(io) {
                    val row = sources.row(uri) ?: return@withContext null
                    val inFile = sources.entry(uri)?.let { covers.cover(it) }
                    val found = candidates(row, inFile)
                    val file = SwipePage(null, large.value, built.value?.coverSize)
                    val others =
                        found.list.filterNot { it is Candidate.InFile }.map { page(it, widthPx) }
                    SwipeView(listOf(file) + others, found.note)
                }
        }
    }

    /** The swipe settled on page [index]: the view takes its colours (expressive-look 15). */
    fun settle(index: Int) {
        val page = swiping.value?.pages?.getOrNull(index) ?: return
        shownPage = index
        settling?.cancel()
        settling = scope.launch {
            tone.value =
                when {
                    index == 0 -> fileHue
                    page.image == null -> null
                    else -> withContext(io) { hueOf(page.image) }
                }
        }
    }

    /**
     * The owner leaves the view (back to the list): the candidate shown, when it is a picture other
     * than the file's cover, is written, once. Not called when the app goes to the background.
     */
    fun leave() {
        if (left) return
        left = true
        val candidate = swiping.value?.pages?.getOrNull(shownPage)?.candidate ?: return
        if (candidate.isPicture) keepCover(candidate)
    }

    /**
     * The owner picked [picture] through the tile: it comes before the tile (in place of one picked
     * before) and, being shown, gives the colours.
     */
    fun picked(picture: Uri, widthPx: Int) {
        scope.launch {
            val page =
                withContext(io) {
                    readPicture(picture)?.let { bytes ->
                        page(Candidate.OwnPicture(bytes), widthPx).takeIf { it.image != null }
                    }
                } ?: return@launch
            val view = swiping.value ?: return@launch
            val pages =
                view.pages.filterNot { it.candidate is Candidate.OwnPicture }.toMutableList()
            val at = pages.indexOfFirst { it.candidate == Candidate.PickPicture }.coerceAtLeast(0)
            pages.add(at, page)
            swiping.value = SwipeView(pages, view.note)
            settle(at)
        }
    }

    private fun page(candidate: Candidate, widthPx: Int): SwipePage =
        when (candidate) {
            is Candidate.BeforeApp -> pictured(candidate, candidate.bytes, widthPx)
            is Candidate.OwnPicture -> pictured(candidate, candidate.bytes, widthPx)
            is Candidate.FromArchive ->
                SwipePage(candidate, decode(candidate.preview, widthPx), null)
            else -> SwipePage(candidate, null, null)
        }

    private fun pictured(candidate: Candidate, bytes: ByteArray, widthPx: Int) =
        SwipePage(candidate, decode(bytes, widthPx), pictureSize(bytes))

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

/**
 * A page of the cover swipe: its [candidate] (null for the file's cover, the first page), the
 * decoded [image] (null for a tile, or a file without a cover) and its [size] when known.
 */
class SwipePage(val candidate: Candidate?, val image: ImageBitmap?, val size: CoverSize?)

/** The swipe's pages and the line when the archive's candidates are missing (SPEC-cover 14). */
class SwipeView(val pages: List<SwipePage>, val note: ArchiveNote?)

private fun sizeOfPicture(bytes: ByteArray): CoverSize? =
    Pictures.facts(bytes)?.let { CoverSize(it.width.toInt(), it.height.toInt()) }

/** Whether the candidate is a picture to be written, not a tile. */
internal val Candidate.isPicture: Boolean
    get() =
        this is Candidate.BeforeApp || this is Candidate.FromArchive || this is Candidate.OwnPicture
