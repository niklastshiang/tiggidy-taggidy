package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.core.Suggestion
import ng.tshia.tiggidytaggidy.cover.ArchiveNote
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.Candidates
import ng.tshia.tiggidytaggidy.cover.Pictures
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.TakeBackResult
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.pipeline.AligningNow
import ng.tshia.tiggidytaggidy.shell.cleanup.SongToClean
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.owner.OwnersChoice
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
        Candidates(emptyList(), null)
    },
    /** The bytes of a picture the owner picked; null when it cannot be read. */
    private val readPicture: (Uri) -> ByteArray? = { null },
    /** A picture's size; null when it cannot be read. */
    private val pictureSize: (ByteArray) -> CoverSize? = ::sizeOfPicture,
    /**
     * Writes what the owner changed in this visit, beyond the view's life (SPEC-cover 13,
     * SPEC-explicit 5); with a cover comes its picture as shown.
     */
    private val keep: (OwnersChoice, ImageBitmap?) -> Unit = { _, _ -> },
    /** Cleans the song's lyrics up (SPEC-lyrics-cleanup 11); null while other work goes on. */
    private val cleanUp: suspend (SongToClean) -> WriteResult? = { null },
    /** Remembers that the owner keeps this title and artist for the song (SPEC-names 8). */
    private val keepName: (Uri, String, String) -> Unit = { _, _, _ -> },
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
                withContext(io + NonCancellable) { sources.entry(uri)?.let { takeBack(it) } }
                    ?: TakeBackResult.NOTHING
            show(widthPx)
        }
    }

    private val cleaned = MutableStateFlow<CleanedUp?>(null)

    /** What became of the last "Clean up" on this screen; null before the first. */
    val cleanUpResult: StateFlow<CleanedUp?> = cleaned

    /** "Clean up" was tapped below the lines of [song]: writes it, then builds again. */
    fun cleanUp(song: SongToClean, widthPx: Int) {
        scope.launch {
            cleaned.value = CleanedUp(withContext(io + NonCancellable) { cleanUp(song) })
            show(widthPx)
        }
    }

    private class Request(val widthPx: Int, val standIn: ImageBitmap?)

    private val requests = Channel<Request>(Channel.CONFLATED)
    private val tone = MutableStateFlow<Int?>(null)
    private var hueSought = false
    private val built = MutableStateFlow<SongState?>(null)
    private val large = MutableStateFlow<ImageBitmap?>(null)
    /** The file whose cover [large] is; null before the first was looked for. */
    private var coverOf: FileStamp? = null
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
                val (state, stamp) = withContext(io) { build() } ?: (null to null)
                built.value = state
                if (state != null && stamp != coverOf) {
                    coverOf = stamp
                    val decoded =
                        if (state.hasCover) withContext(io) { loadCover(request.widthPx) } else null
                    decoded?.let { seekHue(it) }
                    large.value = decoded
                    if (swiping.value != null) showPages()
                }
            }
        }
        // A finished run (or song) may have changed this one: build again once it was shown.
        scope.launch { runs.collect { shownAt?.let { show(it) } } }
    }

    /**
     * The screen is on show, [widthPx] wide: builds the state (again) and loads the cover, once for
     * the file as it is: a take-back or a run can have changed it. [standIn] is the row's small
     * cover when the song was opened from the list.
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
    private var shown: Candidate? = null
    /** The picture of [shown]; null with it. */
    private var shownPicture: ImageBitmap? = null
    private var others: List<SwipePage> = emptyList()
    private var own: SwipePage? = null
    private var note: ArchiveNote? = null
    private var picks = 0
    private var left = false

    /** The swipe's pages; null until the first swipe has loaded them or a picture was picked. */
    val swipe: StateFlow<SwipeView?> = swiping

    /** The owner began to swipe or picked a picture: loads the candidates, once for this screen. */
    fun loadSwipe(widthPx: Int) {
        if (swipeAsked) return
        swipeAsked = true
        scope.launch {
            val (pages, why) =
                withContext(io) {
                    val row = sources.row(uri) ?: return@withContext null
                    val inFile = sources.entry(uri)?.let { covers.cover(it) }
                    val found = candidates(row, inFile)
                    found.list.mapNotNull { page(it, widthPx) } to found.note
                } ?: return@launch
            others = pages
            note = why
            showPages()
        }
    }

    /** The file's cover, the candidates found so far, and last the picture the owner picked. */
    private fun showPages() {
        val file = SwipePage(null, large.value, built.value?.coverSize)
        swiping.value = SwipeView(listOf(file) + others + listOfNotNull(own), note, picks)
    }

    /**
     * The swipe settled on page [index]: the view takes the colours of its picture. The page that
     * loads is no other picture, so the colours stay (expressive-look 15).
     */
    fun settle(index: Int) {
        swiping.value?.pages?.getOrNull(index)?.let { settle(it) }
    }

    private fun settle(page: SwipePage) {
        shown = page.candidate
        shownPicture = page.image.takeIf { page.candidate != null }
        settling?.cancel()
        settling = scope.launch {
            tone.value =
                if (page.candidate == null) fileHue
                else page.image?.let { withContext(io) { hueOf(it) } }
        }
    }

    private val marked = MutableStateFlow<Boolean?>(null)

    /** Where the owner put the switch "Explicit" in this visit; null while it is untouched. */
    val explicitChoice: StateFlow<Boolean?> = marked

    /** The switch "Explicit" was moved; written on leaving, when it differs from the file then. */
    fun setExplicit(on: Boolean) {
        marked.value = on
    }

    private val named = MutableStateFlow<Suggestion?>(null)

    /** The name the owner took with "Use" in this visit; null while the song has its own. */
    val nameUsed: StateFlow<Suggestion?> = named

    /** "Use" was tapped: the suggested name shows at once and is written on leaving. */
    fun useName() {
        named.value = built.value?.suggestion
    }

    /** "Keep" was tapped: remembered for the song's name as it is, then builds again. */
    fun keepName(widthPx: Int) {
        val tags = built.value?.tags ?: return
        scope.launch {
            withContext(io + NonCancellable) {
                keepName(uri, tags.title.orEmpty(), tags.artist.orEmpty())
            }
            show(widthPx)
        }
    }

    private val tempo = MutableStateFlow<TempoChoice?>(null)

    /** The tempo the owner chose in this visit; null while it is untouched. */
    val tempoChoice: StateFlow<TempoChoice?> = tempo

    /** ×2, ÷2 or "Use" was tapped; written on leaving, when it differs from the file then. */
    fun setTempo(choice: TempoChoice) {
        tempo.value = choice
    }

    /**
     * The owner leaves the view (back to the list): the candidate shown, when it is not the file's
     * cover, the mark and the tempo, when they are not the file's, and a name taken with "Use" are
     * written, once and together. Not called when the app goes to the background.
     */
    fun leave() {
        if (left) return
        left = true
        val choice =
            OwnersChoice(
                shown,
                marked.value.takeIf { it != built.value?.explicit },
                tempo.value?.bpm?.takeIf { it != built.value?.tags?.bpm }?.toUInt(),
                named.value?.let { NewNames(it.title, it.artist) },
            )
        if (choice != OwnersChoice()) keep(choice, shownPicture)
    }

    /**
     * The owner picked [picture] from a file: it is the last page (in place of one picked before)
     * and the one shown, at once; the candidates are loaded when no swipe has asked for them yet.
     */
    fun picked(picture: Uri, widthPx: Int) {
        scope.launch {
            val page =
                withContext(io) {
                    readPicture(picture)?.let { page(Candidate.OwnPicture(it), widthPx) }
                } ?: return@launch
            own = page
            picks++
            showPages()
            settle(page)
            loadSwipe(widthPx)
        }
    }

    /**
     * The page of [candidate]; null for the file's cover (the first page) and an unreadable one.
     */
    private fun page(candidate: Candidate, widthPx: Int): SwipePage? {
        val (bytes, size) =
            when (candidate) {
                is Candidate.InFile -> return null
                is Candidate.BeforeApp -> candidate.bytes to pictureSize(candidate.bytes)
                is Candidate.OwnPicture -> candidate.bytes to pictureSize(candidate.bytes)
                is Candidate.FromArchive -> candidate.preview to null
            }
        return decode(bytes, widthPx)?.let { SwipePage(candidate, it, size) }
    }

    /** Retry was pressed: clears the song's memory, queues it again, then builds again. */
    fun retry(widthPx: Int) {
        scope.launch {
            withContext(io + NonCancellable) { sources.entry(uri)?.let(retry) }
            show(widthPx)
        }
    }

    /** The song as it is now, and the file it was read from. */
    private fun build(): Pair<SongState, FileStamp>? {
        val row = sources.row(uri) ?: return null
        val entry = sources.entry(uri) ?: return null
        return builder.build(row, entry, sources.queued(uri), sources.settings()) to row.stamp
    }

    private suspend fun loadCover(widthPx: Int): ImageBitmap? {
        val entry = sources.entry(uri) ?: return null
        val bytes = covers.cover(entry) ?: return null
        return decode(bytes, widthPx)
    }
}

/** What became of a song's clean-up; [result] is null when other work was going on. */
data class CleanedUp(val result: WriteResult?)

/**
 * A page of the cover swipe: its [candidate] (null for the file's cover, the first page), the
 * decoded [image] (null for a file without a cover) and its [size] when known.
 */
class SwipePage(val candidate: Candidate?, val image: ImageBitmap?, val size: CoverSize?)

/**
 * The swipe's [pages], the line when the archive's candidates are missing ([note], SPEC-cover 14),
 * and how many pictures the owner has [picked][picks]: with each the pager goes to the last page.
 */
class SwipeView(val pages: List<SwipePage>, val note: ArchiveNote?, val picks: Int = 0)

private fun sizeOfPicture(bytes: ByteArray): CoverSize? =
    Pictures.facts(bytes)?.let { CoverSize(it.width.toInt(), it.height.toInt()) }
