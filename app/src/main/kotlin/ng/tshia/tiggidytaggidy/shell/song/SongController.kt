package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.core.samePicture
import ng.tshia.tiggidytaggidy.cover.ArchiveNote
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.Candidates
import ng.tshia.tiggidytaggidy.cover.Kept
import ng.tshia.tiggidytaggidy.cover.KeptCovers
import ng.tshia.tiggidytaggidy.cover.NoKeptCovers
import ng.tshia.tiggidytaggidy.cover.Pictures
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.LeftOutSong
import ng.tshia.tiggidytaggidy.library.NoOf
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.TakeBackResult
import ng.tshia.tiggidytaggidy.library.TakenBack
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.pipeline.AligningKind
import ng.tshia.tiggidytaggidy.pipeline.AligningNow
import ng.tshia.tiggidytaggidy.pipeline.LookedUp
import ng.tshia.tiggidytaggidy.shell.cleanup.SongToClean
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.owner.Accepted
import ng.tshia.tiggidytaggidy.shell.owner.OwnersChoice
import ng.tshia.tiggidytaggidy.shell.owner.Saw
import ng.tshia.tiggidytaggidy.shell.owner.WayBack
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot

/** Where a song's values come from; each is read off the main thread. */
class SongSources(
    val row: (Uri) -> IndexedSong?,
    val entry: (Uri) -> Song?,
    val queued: (Uri) -> Boolean,
    val settings: () -> SettingsSnapshot,
    /** Whether the song's lyrics are settled: a suggestion for them waits, or a no holds. */
    val lyricsSettled: (Uri) -> Boolean = { false },
)

/**
 * The state holder of one song's screen, without Compose: builds [SongState] with [builder] off the
 * main thread from [sources], loads the large cover through [covers] and [decode]s it sampled down
 * to the screen's width, and carries out Start over ([starter], then builds again, so the lyrics
 * line reads "queued"). The view's colours come from the cover ([hueOf], SPEC-expressive-look, 15):
 * its hue is found once, from the row's small cover when [show] is given one, else from the large
 * one. The index has no change signal: [show] builds again when the screen comes back and when a
 * run of the job or a finished song is reported ([runs]) (SPEC-app-shell, *The index*).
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
    /**
     * "Start over" for the song (SPEC-standings 21): the song, the stamp of the file the view
     * showed; what became of it.
     */
    private val starter: suspend (Song, FileStamp) -> StartedOver = { _, _ -> StartedOver.Gone },
    private val runs: Flow<Unit> = RunSignal.ended,
    private val takeBack: suspend (Song) -> TakenBack = { TakenBack(TakeBackResult.NOTHING) },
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
    /** The suggestions of the song and the taps on their card (SPEC-suggestions 8); null: none. */
    private val desk: SuggestionDesk? = null,
    /** The covers the swipe found, kept for the song across the view and the app (rule 13). */
    private val kept: KeptCovers = NoKeptCovers,
    /** The cover the song had before the app, read again at every opening (SPEC-cover 9). */
    private val beforeApp: (Uri) -> ByteArray? = { null },
    /** A picture's hash, to leave a cover out that is among the others already. */
    private val hashOf: (ByteArray) -> ULong? = Pictures::hash,
    /** "Look for suggestions" for the song (SPEC-suggestions 17); null: the view has no menu. */
    private val lookup: (suspend (Song) -> LookedUp)? = null,
    /**
     * The way back for one declined item (SPEC-standings 9): the song, the stamp of the file the
     * view showed, the item and what the file said when its no was given.
     */
    private val wayBack: suspend (Song, FileStamp, SuggestionItem, String, NoOf) -> WayBack =
        { _, _, _, _, _ ->
            WayBack.Gone
        },
    /** "Save without times" for the text the owner pasted (SPEC-own-lyrics 9). */
    private val keepOwnText: suspend () -> WriteResult? = { null },
    /** "Leave out this song" (SPEC-leave-out 12), beyond the view's life; null: not offered. */
    private val leaveOut: ((LeftOutSong) -> Unit)? = null,
) {
    /** True while this song is the one being aligned (SPEC-expressive-look, 6), not heard. */
    val beingAligned: StateFlow<Boolean> =
        aligning
            .map { it.isTimingOf(uri.toString()) }
            .stateIn(scope, SharingStarted.Eagerly, aligning.value.isTimingOf(uri.toString()))

    private fun AligningNow?.isTimingOf(uri: String) =
        this != null && kind == AligningKind.ALIGNING && this.uri == uri

    private val undone = MutableStateFlow<TakeBackResult?>(null)

    /** What became of the last "Take back change" on this screen; null before the first. */
    val undoResult: StateFlow<TakeBackResult?> = undone

    private val undoneAt = MutableStateFlow<Long?>(null)

    /** When the step that the last "Take back change" took back was written; null if none was. */
    val undoneStepAt: StateFlow<Long?> = undoneAt

    /** "Take back change" was confirmed: takes the newest write back, then builds again. */
    fun takeBack(widthPx: Int) {
        dropNotes()
        scope.launch {
            val taken =
                withContext(io + NonCancellable) { sources.entry(uri)?.let { takeBack(it) } }
                    ?: TakenBack(TakeBackResult.NOTHING)
            undoneAt.value = taken.writtenAt
            undone.value = taken.result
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

    private val textKept = MutableStateFlow<WriteResult?>(null)

    /** What became of the last "Save without times" on this screen; null before the first. */
    val ownTextKept: StateFlow<WriteResult?> = textKept

    private val keepingText = MutableStateFlow(false)

    /** True while a "Save without times" is on its way: a second tap does nothing. */
    val keepingOwnText: StateFlow<Boolean> = keepingText

    /** "Save without times" was tapped: writes the owner's text as it is, then builds again. */
    fun keepWithoutTimes(widthPx: Int) {
        if (keepingText.value) return
        keepingText.value = true
        scope.launch {
            try {
                textKept.value =
                    withContext(io + NonCancellable) { keepOwnText() ?: WriteResult.GONE }
            } finally {
                keepingText.value = false
            }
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
                // The card's rows are read before the new state is shown: the card and the state
                // a screen draws are of the same file, and never the old card beside the new state.
                val fresh = freshSuggestions(state, stamp)
                if (fresh != null && stamp != null) card.update { joined(it, stamp, fresh) }
                built.value = state
                // Judged against the new state, whether or not the card could be read.
                ownChanged()
                if (state != null && stamp != coverOf) {
                    coverOf = stamp
                    val decoded =
                        if (state.hasCover) withContext(io) { loadCover(request.widthPx) } else null
                    decoded?.let { seekHue(it) }
                    large.value = decoded
                    if (swiping.value != null) showPages()
                }
                if (state != null && stamp != null) {
                    builtStamp = stamp
                    if (!restoreTried) {
                        restoreTried = true
                        try {
                            restore(request.widthPx, stamp)
                        } finally {
                            restoreEnded.complete(Unit)
                        }
                    }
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

    /**
     * The owner's limit when the view was last built, read with its settings off the main thread.
     */
    @Volatile private var coverLimit: UInt? = null
    private var swipeAsked = false
    private var fileHue: Int? = null
    private var settling: Job? = null
    private var shown: Candidate? = null
    /** The picture of [shown]; null with it. */
    private var shownPicture: ImageBitmap? = null
    private var others: List<SwipePage> = emptyList()

    /** The covers the file had earlier, kept with the covers found (rule 13). */
    private var earlier: List<Held> = emptyList()
    private var own: SwipePage? = null
    private var builtStamp: FileStamp? = null
    private var restoreTried = false

    /** Completes when the restore of the kept covers, after the first build, has ended. */
    private val restoreEnded = CompletableDeferred<Unit>()

    /** The restore showed the archive's covers: the swipe need not ask the archive again. */
    private var archiveRestored = false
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
            // A restore that reads the kept covers comes first: the swipe keeps what it finds
            // beside them, and must know them (rule 13, "never lost by a race").
            if (shownAt != null) restoreEnded.await()
            if (archiveRestored) return@launch
            val loaded =
                withContext(io) {
                    val row = sources.row(uri) ?: return@withContext null
                    val inFile = sources.entry(uri)?.let { covers.cover(it) }
                    val found = candidates(row, inFile)
                    val pages = found.list.mapNotNull { page(it, widthPx) }
                    Loaded(pages, found.note, keepFound(row.stamp, found, inFile))
                } ?: return@launch
            others = loaded.pages
            earlier = loaded.earlier
            note = loaded.note
            showPages()
        }
    }

    /**
     * Keeps what [found] holds of the archive, when it was asked to the end, and the covers the
     * file had earlier: those kept before, as far as they are no candidate, and the file's own
     * cover [inFile], which a write by leaving would replace. Returns the earlier ones that stay.
     */
    private fun keepFound(stamp: FileStamp, found: Candidates, inFile: ByteArray?): List<Held> {
        val seen = found.list.mapNotNull { bytesOf(it)?.let(hashOf) }
        val remaining = earlier.filter { held -> held.kept.hash.isNone(seen) }
        val archive =
            // Not asked to the end (offline): what was kept of the archive before stays.
            if (found.note != null)
                kept.open(uri, stamp).filter { it.candidate is Candidate.FromArchive }
            else
                found.list.filterIsInstance<Candidate.FromArchive>().map {
                    Kept(it, hashOf(it.preview))
                }
        val keptNow = archive + remaining.map { it.kept }
        val self = inFile?.let { earlierKept(it) }
        val all =
            keptNow +
                listOfNotNull(self.takeIf { it?.hash.isNone(keptNow.mapNotNull { k -> k.hash }) })
        kept.remember(uri, stamp, all)
        return remaining
    }

    /**
     * The cover [bytes] as one the file had earlier, with its facts; null when it is no picture.
     */
    private fun earlierKept(bytes: ByteArray): Kept? {
        val hash = hashOf(bytes) ?: return null
        val size = pictureSize(bytes)
        return Kept(Candidate.Earlier(bytes), hash, size?.width, size?.height)
    }

    private fun bytesOf(candidate: Candidate): ByteArray? =
        when (candidate) {
            is Candidate.InFile -> candidate.bytes
            is Candidate.BeforeApp -> candidate.bytes
            is Candidate.FromArchive -> candidate.preview
            is Candidate.OwnPicture -> candidate.bytes
            is Candidate.Earlier -> candidate.bytes
        }

    /** True when this hash is none (or none known) of those in [others]: the cover is new. */
    private fun ULong?.isNone(others: List<ULong>): Boolean =
        this == null || others.none { samePicture(it, this) }

    /** The pages [found], loaded by [loadSwipe]; [earlier] are the kept covers that stay. */
    private class Loaded(
        val pages: List<SwipePage>,
        val note: ArchiveNote?,
        val earlier: List<Held>,
    )

    /** A page of a cover kept earlier, with what it is kept as. */
    private class Held(val page: SwipePage, val kept: Kept)

    /**
     * The song's view is built for the first time: shows the covers kept for the file as it is
     * (rule 13, from release 6 on), without the page that loads. The cover in the file and the one
     * before the app are read now; a kept cover the same as one of them is left out. A kept cover
     * only the file's or the one before the app would be no swipe: the page that loads stays.
     */
    private suspend fun restore(widthPx: Int, stamp: FileStamp) {
        class Restored(val before: SwipePage?, val held: List<Held>, val archive: Boolean)
        val restored =
            withContext(io) {
                val found = kept.open(uri, stamp)
                if (found.isEmpty()) return@withContext null
                val inFile = sources.entry(uri)?.let { covers.cover(it) }
                val seen = listOfNotNull(inFile?.let(hashOf)).toMutableList()
                fun isNew(hash: ULong?): Boolean {
                    val fresh = hash.isNone(seen)
                    if (hash != null) seen += hash
                    return fresh
                }
                val before = beforeApp(uri)
                val beforePage =
                    before
                        ?.takeIf { isNew(hashOf(it)) }
                        ?.let { page(Candidate.BeforeApp(it), widthPx) }
                val held = found.mapNotNull { k ->
                    if (!isNew(k.hash)) null else page(k.candidate, widthPx, k)?.let { Held(it, k) }
                }
                // The file's own cover is one of those that stay when it is none of them yet.
                val known = found.mapNotNull { it.hash } + listOfNotNull(before?.let(hashOf))
                if (inFile != null && inFile.let(hashOf).isNone(known)) {
                    earlierKept(inFile)?.let { kept.add(uri, stamp, it) }
                }
                if (held.isEmpty()) null
                else
                    Restored(
                        beforePage,
                        held,
                        held.any { it.kept.candidate is Candidate.FromArchive },
                    )
            } ?: return
        // A pick that came first has the page already.
        if (swiping.value != null) return
        others =
            listOfNotNull(restored.before) +
                restored.held.filter { it.kept.candidate is Candidate.FromArchive }.map { it.page }
        earlier = restored.held.filter { it.kept.candidate is Candidate.Earlier }
        own = restored.held.firstOrNull { it.kept.candidate is Candidate.OwnPicture }?.page
        note = null
        archiveRestored = restored.archive
        showPages()
    }

    /** The file's cover, the candidates found so far, and last the picture the owner picked. */
    private fun showPages() {
        val file = SwipePage(null, large.value, built.value?.coverSize)
        val pages = listOf(file) + others + earlier.map { it.page } + listOfNotNull(own)
        swiping.value = SwipeView(pages, note, picks, coverLimit)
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
        ownChanged()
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
        ownChanged()
    }

    private val backNote = MutableStateFlow<WayBack?>(null)
    private val backing = MutableStateFlow(false)

    /** What became of the last "Suggest it after all" on this screen; null before the first. */
    val wayBackNote: StateFlow<WayBack?> = backNote

    /** True while a "Suggest it after all" is on its way: its buttons wait. */
    val wayBackWorking: StateFlow<Boolean> = backing

    /**
     * "Suggest it after all" was tapped on the line of [declined] (SPEC-standings 9): its no is
     * taken back for the file the view was built from, then the view is built again. The tap writes
     * no file and sends no write request; once begun it is carried to its end, and a second tap
     * meanwhile is ignored.
     */
    fun suggestAfterAll(declined: DeclinedItem, widthPx: Int) {
        val stamp = builtStamp ?: return
        if (!backing.compareAndSet(false, true)) return
        dropNotes()
        scope.launch(NonCancellable) {
            try {
                val result =
                    try {
                        withContext(io) {
                            sources.entry(uri)?.let {
                                wayBack(
                                    it,
                                    stamp,
                                    declined.item,
                                    declined.fileSaid,
                                    NoOf.Given(declined.value),
                                )
                            } ?: WayBack.Gone
                        }
                    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Whatever it was, it came before the commit (what follows it cannot
                        // throw):
                        // nothing changed, and it is not "the file is gone" (review fix F8).
                        Log.w(TAG, "the way back for $uri ended with an error: $e", e)
                        WayBack.Failed
                    }
                backNote.value = result
            } finally {
                backing.value = false
            }
            show(widthPx)
        }
    }

    private val card = MutableStateFlow<SuggestionCard?>(null)
    private val writing = AtomicBoolean(false)
    private val looking = AtomicBoolean(false)
    private val lookNow = MutableStateFlow<LookState>(LookState.Idle)
    private val automatic = MutableStateFlow(false)

    /** Whether the view has a menu with "Look for suggestions". */
    val canLook: Boolean = lookup != null

    /** Where "Look for suggestions" is: idle, running, or what it came to (rule 17). */
    val lookState: StateFlow<LookState> = lookNow

    /** The automatic mode, whose suggestions are shown by a small sign only (rule 14). */
    val quiet: StateFlow<Boolean> = automatic

    /** The lookup that runs or ran last, for a test to join. */
    internal var lookJob: Job? = null

    /**
     * "Look for suggestions" was chosen: one lookup for this song, then the view is read again. A
     * choice while one runs is ignored. The lookup ends with the view (the claim goes with it), and
     * what it found stays as suggestions.
     */
    fun lookForSuggestions(widthPx: Int) {
        val ask = lookup ?: return
        if (!looking.compareAndSet(false, true)) return
        dropNotes()
        lookNow.value = LookState.Running
        lookJob = scope.launch {
            try {
                val result =
                    try {
                        withContext(io) { sources.entry(uri)?.let { ask(it) } } ?: LookedUp.Gone
                    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "the lookup for $uri failed: $e", e)
                        LookedUp.Failed
                    }
                lookNow.value = LookState.Done(result)
                show(widthPx)
            } finally {
                looking.set(false)
                if (lookNow.value == LookState.Running) lookNow.value = LookState.Idle
            }
        }
    }

    /**
     * The owner does something new: what the view said of the taps before (the look-up's end, the
     * way back, "Start over", the card's note) spoke of the song as it was then, and goes
     * (SPEC-standings, fix F23). A look-up that still runs keeps its line, a card without lines
     * goes with its note.
     */
    private fun dropNotes() {
        backNote.value = null
        startedNote.value = null
        lookNow.update { if (it is LookState.Done) LookState.Idle else it }
        card.update { old ->
            old?.copy(note = null)?.takeIf { it.lines.isNotEmpty() || it.working }
        }
    }

    /** The tap that runs or ran last, for a test to join. */
    internal var tapJob: kotlinx.coroutines.Job? = null

    /**
     * The card "Suggestions" (SPEC-suggestions 8): the lines of the song's suggestions with the
     * owner's ticks, and what became of the last tap; null when there is nothing to show. It is
     * read again with every build: lines that were shown stay where they are, a suggestion that
     * arrived meanwhile joins at the end, ticks stay where the line is the same.
     */
    val suggestions: StateFlow<SuggestionCard?> = card

    /**
     * The lines of the song's suggestions for the file [stamp] that [state] was built from; null
     * when there is no desk, nothing to read (the card then keeps only its note) or the reading
     * failed (the card keeps its lines only when they are of this file; the next build reads
     * again).
     */
    private suspend fun freshSuggestions(
        state: SongState?,
        stamp: FileStamp?,
    ): List<SuggestionLine>? {
        val desk = desk ?: return null
        if (state == null || stamp == null) {
            card.update { it?.takeIf { old -> old.note != null }?.copy(lines = emptyList()) }
            return null
        }
        return try {
            withContext(io) {
                desk.sync(uri)
                desk.linesOf(
                    desk.rows(uri, stamp),
                    state,
                    { decode(it, SUGGESTED_COVER_PX) },
                    pictureSize,
                )
            }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "the suggestions of $uri cannot be read: $e", e)
            // The lines of another file never stand beside this file's state: its card is not
            // known, so it shows none until the next build reads again. The lines of this very
            // file are still true.
            card.update { old ->
                old?.takeIf { it.stamp == stamp }
                    ?: old?.takeIf { it.note != null }
                        ?.copy(stamp = stamp, lines = emptyList(), changes = emptyMap())
            }
            null
        }
    }

    /** The owner's own changes of this visit changed: the lines they replace say so. */
    private fun ownChanged() {
        val choice = ownChoice()
        val items = buildSet {
            if (choice.cover != null) add(SuggestionItem.COVER)
            if (choice.bpm != null) add(SuggestionItem.BPM)
        }
        card.update { it?.copy(overridden = items, ownChanges = choice != OwnersChoice()) }
    }

    /** The owner set the tick of the line of [item] to [on]; the last note goes. */
    fun tick(item: SuggestionItem, on: Boolean) {
        card.update { old ->
            val line = old?.lines?.firstOrNull { it.item == item } ?: return@update old
            val changes =
                if (on == line.ticked) old.changes - item
                else old.changes + (item to TickChange(line.key, on))
            old.copy(changes = changes, note = null)
        }
    }

    /** What the card showed, as the tap is tied to it. */
    private fun sawOf(shown: SuggestionCard, withOwn: Boolean): Saw {
        val own = ownChoice().takeIf { withOwn && it != OwnersChoice() }
        return Saw(
            keys = shown.lines.associate { it.item to it.key },
            ticked = shown.lines.filter(shown::isTicked).map { it.item }.toSet(),
            touched = shown.changes.keys - shown.overridden,
            own = own,
        )
    }

    /**
     * "Accept" was tapped: what is ticked is written with everything else the owner changed in this
     * visit, as one write and one undo step. A tap while a write goes on is none; leaving the view
     * does not stop a write that has begun.
     */
    fun accept(widthPx: Int) =
        tapped(widthPx, withOwn = true) { d, song, shown, saw -> d.accept(song, shown.stamp, saw) }

    /** "Decline all" was tapped: every line shown becomes a no; the owner's own changes stay. */
    fun declineAll(widthPx: Int) =
        tapped(widthPx, withOwn = false) { d, song, shown, saw ->
            d.declineAll(song, shown.stamp, saw)
        }

    private fun tapped(
        widthPx: Int,
        withOwn: Boolean,
        tap: suspend (SuggestionDesk, Song, SuggestionCard, Saw) -> Accepted,
    ) {
        val desk = desk ?: return
        val shown = card.value?.takeIf { it.lines.isNotEmpty() && !it.working } ?: return
        if (withOwn && !shown.canAccept) return
        if (!writing.compareAndSet(false, true)) return
        // What the write is told, fixed here on the calling thread: later changes are not in it.
        val saw = sawOf(shown, withOwn)
        dropNotes()
        card.update { it?.copy(working = true) }
        // Not a child of the view's scope: once begun, the tap is carried to its end.
        tapJob =
            scope.launch(NonCancellable) {
                try {
                    val result =
                        try {
                            withContext(io) {
                                sources.entry(uri)?.let { tap(desk, it, shown, saw) }
                                    ?: Accepted.Gone
                            }
                        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "the tap on the card of $uri ended with an error: $e", e)
                            Accepted.Unclear
                        }
                    // What the write took of the visit's own changes is the file's now; what was
                    // changed during the write stays and is written the way it always is.
                    if (result is Accepted.Written) saw.own?.let(::ownTaken)
                    card.update {
                        it?.copy(working = false, note = result) ?: noteOnly(shown.stamp, result)
                    }
                } finally {
                    card.update { it?.copy(working = false) }
                    writing.set(false)
                }
                show(widthPx)
                // The owner left meanwhile: what the tap did not take is written the usual way.
                if (left) keepOwn()
            }
    }

    private fun noteOnly(stamp: FileStamp, note: Accepted) =
        SuggestionCard(stamp, emptyList(), note = note)

    /**
     * The parts of the owner's changes that [taken] holds were written with an accepted write, so
     * they are the file's now: each is dropped only while it is still what the write took. What was
     * changed again during the write stays, and is written the usual way.
     */
    private fun ownTaken(taken: OwnersChoice) {
        taken.explicit?.let { if (marked.value == it) marked.value = null }
        taken.bpm?.let { if (tempo.value?.bpm?.toUInt() == it) tempo.value = null }
        if (taken.cover != null && shown == taken.cover) coverTaken()
        ownChanged()
    }

    private fun coverTaken() {
        shown = null
        shownPicture = null
        swiping.value = null
        swipeAsked = false
        others = emptyList()
        earlier = emptyList()
        own = null
        note = null
        picks = 0
        archiveRestored = false
    }

    private val tempo = MutableStateFlow<TempoChoice?>(null)

    /** The tempo the owner chose in this visit; null while it is untouched. */
    val tempoChoice: StateFlow<TempoChoice?> = tempo

    /** ×2, ÷2 or "Use" was tapped; written on leaving, when it differs from the file then. */
    fun setTempo(choice: TempoChoice) {
        tempo.value = choice
        ownChanged()
    }

    /**
     * What the owner changed in this visit and has not written yet: the candidate shown, when it is
     * not the file's cover, the mark and the tempo, when they are not the file's.
     */
    private fun ownChoice(): OwnersChoice =
        OwnersChoice(
            shown,
            marked.value.takeIf { it != built.value?.explicit },
            tempo.value?.bpm?.takeIf { it != built.value?.tags?.bpm }?.toUInt(),
        )

    /**
     * The owner leaves the view (back to the list): what was changed in this visit is written, once
     * and together ([ownChoice]). Not called when the app goes to the background. A write of
     * "Accept" that is going on takes these changes along (or, if it does not write, hands them
     * back here when it is over): they are never written twice.
     */
    fun leave() {
        if (left) return
        left = true
        if (!writing.get()) keepOwn()
    }

    /** Whether the menu offers "Leave out this song". */
    val canLeaveOut: Boolean
        get() = leaveOut != null

    /**
     * "Leave out this song": the view is left with it, and what was changed in this visit is not
     * written, because the app does not touch the song any more.
     */
    fun leaveOut() {
        val shown = built.value ?: return
        if (left) return
        left = true
        leaveOut?.invoke(LeftOutSong(uri, shown.heading, shown.tags.artist))
    }

    private fun keepOwn() {
        val choice = ownChoice()
        if (choice != OwnersChoice()) keep(choice, shownPicture)
    }

    /**
     * The owner picked [picture] from a file: it is the last page (in place of one picked before)
     * and the one shown, at once; the candidates are loaded when no swipe has asked for them yet.
     */
    fun picked(picture: Uri, widthPx: Int) {
        scope.launch {
            // A restore that reads the kept covers comes first, as for the swipe: a page shown
            // before it would end it early, and what is kept would be replaced by this pick alone.
            if (shownAt != null) restoreEnded.await()
            val page =
                withContext(io) {
                    readPicture(picture)?.let { bytes ->
                        page(Candidate.OwnPicture(bytes), widthPx)?.also { page ->
                            val size = page.size
                            builtStamp?.let {
                                val own =
                                    Kept(
                                        Candidate.OwnPicture(bytes),
                                        hashOf(bytes),
                                        size?.width,
                                        size?.height,
                                    )
                                kept.add(uri, it, own)
                            }
                        }
                    }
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
     * [known] is what was kept of it: its size is the picture's as it was found.
     */
    private fun page(candidate: Candidate, widthPx: Int, known: Kept? = null): SwipePage? {
        val (bytes, size) =
            when (candidate) {
                is Candidate.InFile -> return null
                is Candidate.BeforeApp -> candidate.bytes to pictureSize(candidate.bytes)
                is Candidate.OwnPicture -> candidate.bytes to pictureSize(candidate.bytes)
                is Candidate.Earlier -> candidate.bytes to pictureSize(candidate.bytes)
                is Candidate.FromArchive -> candidate.preview to null
            }
        val shown = known?.width?.let { CoverSize(it, known.height ?: it) } ?: size
        return decode(bytes, widthPx)?.let { SwipePage(candidate, it, shown) }
    }

    private val startedNote = MutableStateFlow<StartedOver?>(null)
    private val starting = MutableStateFlow(false)

    /** What became of the last "Start over" on this screen; null before the first. */
    val startOverNote: StateFlow<StartedOver?> = startedNote

    /** True while a "Start over" is on its way: the entry waits. */
    val startingOver: StateFlow<Boolean> = starting

    /**
     * "Start over" was confirmed (SPEC-standings 21, 22): the song's memories are forgotten and the
     * song is queued, for the file the view was built from, under the song's claim; then the view
     * is built again. The tap writes no file; once begun it is carried to its end, and a second tap
     * meanwhile is ignored.
     */
    fun startOver(widthPx: Int) {
        val stamp = builtStamp ?: return
        if (!starting.compareAndSet(false, true)) return
        dropNotes()
        scope.launch(NonCancellable) {
            try {
                val result =
                    try {
                        withContext(io) {
                            sources.entry(uri)?.let { starter(it, stamp) } ?: StartedOver.Gone
                        }
                    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Whatever it was, it came before the commit (what follows it cannot
                        // throw):
                        // nothing changed, and it is not "the file is gone" (review fix F8).
                        Log.w(TAG, "start over for $uri ended with an error: $e", e)
                        StartedOver.Failed
                    }
                startedNote.value = result
            } finally {
                starting.value = false
            }
            show(widthPx)
        }
    }

    /** The song as it is now, and the file it was read from. */
    private fun build(): Pair<SongState, FileStamp>? {
        val row = sources.row(uri) ?: return null
        val entry = sources.entry(uri) ?: return null
        // Queued for other things is not queued for the lyrics when they are settled (a suggestion
        // waits or a no holds): nothing is looked up or aligned for them.
        val queued = sources.queued(uri) && !sources.lyricsSettled(uri)
        val settings = sources.settings()
        automatic.value = settings.writeMode == WriteMode.AUTOMATIC
        coverLimit = settings.coverMaxSide
        return builder.build(row, entry, queued, settings) to row.stamp
    }

    private suspend fun loadCover(widthPx: Int): ImageBitmap? {
        val entry = sources.entry(uri) ?: return null
        val bytes = covers.cover(entry) ?: return null
        return decode(bytes, widthPx)
    }
}

private const val TAG = "TiggidySong"

/** The width a suggested cover is decoded to for the card: two of them stand side by side. */
private const val SUGGESTED_COVER_PX = 256

/** What became of a song's clean-up; [result] is null when other work was going on. */
data class CleanedUp(val result: WriteResult?)

/**
 * A page of the cover swipe: its [candidate] (null for the file's cover, the first page), the
 * decoded [image] (null for a file without a cover) and its [size] when known.
 */
class SwipePage(val candidate: Candidate?, val image: ImageBitmap?, val size: CoverSize?)

/**
 * The swipe's [pages], the line when the archive's candidates are missing ([note], SPEC-cover 14),
 * how many pictures the owner has [picked][picks]: with each the pager goes to the last page, and
 * the longer side a picked one is made smaller to ([limit], null: to none).
 */
class SwipeView(
    val pages: List<SwipePage>,
    val note: ArchiveNote?,
    val picks: Int = 0,
    val limit: UInt? = null,
)

private fun sizeOfPicture(bytes: ByteArray): CoverSize? =
    Pictures.facts(bytes)?.let { CoverSize(it.width.toInt(), it.height.toInt()) }
