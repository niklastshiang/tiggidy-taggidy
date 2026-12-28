package ng.tshia.tiggidytaggidy.shell.duplicates

import android.content.IntentSender
import android.net.Uri
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.core.KeptPair
import ng.tshia.tiggidytaggidy.core.Sound
import ng.tshia.tiggidytaggidy.core.findDuplicates
import ng.tshia.tiggidytaggidy.duplicates.KeptDuplicates
import ng.tshia.tiggidytaggidy.duplicates.SystemTrash
import ng.tshia.tiggidytaggidy.duplicates.TrashedFile
import ng.tshia.tiggidytaggidy.duplicates.TrashedFiles
import ng.tshia.tiggidytaggidy.duplicates.Whereabouts
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.RunSignal

/** What the duplicates are worked out from, and what a tap needs; called off the main thread. */
class DuplicatesSources(
    /** Every song of the index, as a file to compare. */
    val files: () -> List<DuplicateFile>,
    val sounds: (Map<Uri, FileStamp>) -> Map<Uri, Sound>,
    val kept: KeptDuplicates,
    val trashed: TrashedFiles,
    val system: SystemTrash,
    /** The stamp of a file now; null when it cannot be read. */
    val stamp: (Uri) -> FileStamp?,
    /** No write of the song begins until it is released; false: one is going on. */
    val claim: (Uri) -> Boolean,
    val release: (Uri) -> Unit,
    /** A file is in the trash: the song leaves the queue and the index. */
    val gone: suspend (Uri) -> Unit,
    /** Files are back at their place: they are read in again. */
    val back: suspend (List<Uri>) -> Unit,
    /** Something the other screens show changed. */
    val changed: () -> Unit,
    val now: () -> Long = System::currentTimeMillis,
)

/**
 * The state holder of the duplicates (SPEC-duplicates 12 to 19): works the groups out on [io],
 * keeps the owner's taps, and carries a file to the trash and back. The system is asked by the
 * screen, as only a screen can: it takes [request], and says with [answered] that the system is
 * done.
 */
class DuplicatesController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val sources: DuplicatesSources,
    private val runs: Flow<Unit> = RunSignal.ended,
) {
    private val shown = MutableStateFlow<DuplicatesState?>(null)
    private val asking = MutableStateFlow<IntentSender?>(null)
    private val reads = Channel<Unit>(Channel.CONFLATED)
    private val turn = Mutex()

    /** The files no write may begin of while the system is asked. */
    @Volatile private var claimed = emptyList<Uri>()

    /** Whether the system was asked and has not answered: what became of it is not looked at. */
    private var open = false

    /** What the card and the pages show; null until the first read. */
    val state: StateFlow<DuplicatesState?> = shown.asStateFlow()

    /** What the screen is to hand to the system, once ([launched]). */
    val request: StateFlow<IntentSender?> = asking.asStateFlow()

    init {
        // The app is left while the system's question is open: nobody will answer here any more.
        scope.coroutineContext[Job]?.invokeOnCompletion { release() }
        scope.launch { for (read in reads) inTurn("read") { look() } }
    }

    /** Works the groups out again, soon. */
    fun reload() {
        reads.trySend(Unit)
    }

    /** Works them out at the end of every run, until cancelled. */
    suspend fun follow() {
        runs.collect { reload() }
    }

    /** "Keep both": the app does not ask about [set] again. */
    fun keepAll(set: DuplicateSet) = tap {
        sources.kept.keep(set.files.map { it.uri })
        shown.update { it?.copy(note = null) }
        look()
    }

    /** "Ask again" of a pair the owner kept. */
    fun askAgain(pair: KeptPair) = tap {
        sources.kept.askAgain(pair)
        look()
    }

    /** "Keep only this one": asks before the others of [set] go. */
    fun ask(set: DuplicateSet, keep: Uri) {
        val stays = set.files.firstOrNull { it.uri == keep } ?: return
        shown.update { it?.copy(question = TrashQuestion(stays, set.files - stays), note = null) }
    }

    /** The owner's no to the question. */
    fun dismiss() {
        shown.update { it?.copy(question = null) }
    }

    /** The owner's yes to the question. */
    fun confirm() {
        val question = shown.value?.question ?: return
        dismiss()
        tap { putAway(question) }
    }

    /** "Bring back" of the file at [uri] in the log. */
    fun bringBack(uri: Uri) = tap {
        if (open) return@tap
        shown.update { it?.copy(note = null) }
        askSystem(listOf(uri), into = false)
    }

    /** The screen that showed the note is left. */
    fun quiet() {
        shown.update { it?.copy(note = null) }
    }

    /** The screen took [request]. */
    fun launched() {
        asking.value = null
    }

    /**
     * The system is done. What it did is read from the system itself, never from its answer;
     * [asked] false: the owner said no there, which needs no word.
     */
    fun answered(asked: Boolean) = tap {
        val question = open
        open = false
        val moved = settle()
        release()
        look()
        if (question && asked && !moved) say(DuplicatesNote.FAILED)
    }

    /** Checks what [question] is about against the files as they are, and asks the system. */
    private fun putAway(question: TrashQuestion) {
        if (open) return
        val files = question.go + question.keep
        for (file in question.go) {
            if (!sources.claim(file.uri)) return refuse()
            claimed = claimed + file.uri
        }
        // Under the claim: no write of the app changes the files between this look and the system.
        val where = sources.system.where(files.map { it.uri })
        val asCompared = files.all {
            where[it.uri] == Whereabouts.THERE && sources.stamp(it.uri) == it.song.stamp
        }
        if (!asCompared) return refuse()
        sources.trashed.ask(
            question.go.map { TrashedFile(it.uri, it.title, it.song.artist, it.path) },
            sources.now(),
        )
        askSystem(question.go.map { it.uri }, into = true)
    }

    private fun askSystem(uris: List<Uri>, into: Boolean) {
        asking.value =
            try {
                sources.system.request(uris, into)
            } catch (e: RuntimeException) {
                Log.w(TAG, "the system took no request: $e", e)
                // What was kept for it goes at the next look: the files are where they were.
                release()
                say(DuplicatesNote.FAILED)
                return
            }
        open = true
    }

    private fun refuse() {
        release()
        say(DuplicatesNote.CHANGED)
        reload()
    }

    private fun release() {
        claimed.forEach(sources.release)
        claimed = emptyList()
    }

    private fun say(note: DuplicatesNote) {
        shown.update { (it ?: DuplicatesState()).copy(note = note) }
    }

    /**
     * Brings what is kept of the trash in line with what the system says of each file
     * (SPEC-duplicates, "How it can end"); whether a file went or came back.
     */
    private suspend fun settle(): Boolean {
        val rows = sources.trashed.all()
        if (rows.isEmpty()) return false
        val where = sources.system.where(rows.map { it.file.uri })
        var moved = false
        val back = mutableListOf<Uri>()
        for (row in rows) {
            when (where[row.file.uri] ?: Whereabouts.UNKNOWN) {
                Whereabouts.IN_TRASH ->
                    if (!row.done) {
                        // First the song, then the row: a death in between does it once more.
                        sources.gone(row.file.uri)
                        sources.trashed.done(row.id)
                        moved = true
                    }
                Whereabouts.THERE ->
                    if (row.done) {
                        sources.trashed.back(row.id)
                        back += row.file.uri
                        moved = true
                    } else {
                        sources.trashed.drop(row.id)
                    }
                Whereabouts.GONE -> if (!row.done) sources.trashed.done(row.id)
                Whereabouts.UNKNOWN -> Unit
            }
        }
        if (back.isNotEmpty()) sources.back(back)
        if (moved) sources.changed()
        return moved
    }

    private suspend fun look() {
        // While the system is asked its rows are its own: "there" would be read as a no.
        if (!open) settle()
        val files = sources.files()
        val sounds = sources.sounds(files.associate { it.uri to it.song.stamp })
        val kept = sources.kept.all()
        val groups =
            findDuplicates(files.map { it.toCompare(sounds[it.uri] ?: Sound.NotYet) }, kept)
        val songs = files.associate { it.uri.toString() to it.song }
        val pairs = kept.mapNotNull { pair ->
            val a = songs[pair.a] ?: return@mapNotNull null
            songs[pair.b]?.let { KeptSongs(pair, a, it) }
        }
        shown.update {
            (it ?: DuplicatesState()).copy(sets = duplicateSets(groups, files), kept = pairs)
        }
    }

    /** One tap to its end, also when the page is left meanwhile. */
    private fun tap(work: suspend () -> Unit) {
        scope.launch { withContext(NonCancellable) { inTurn("tap", work) } }
    }

    private suspend fun inTurn(what: String, work: suspend () -> Unit) {
        withContext(io) {
            turn.withLock {
                try {
                    work()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "$what: $e", e)
                    // What was shown stays; nothing may keep a song from being written to.
                    if (!open) release()
                }
            }
        }
    }

    private companion object {
        const val TAG = "TiggidyDuplicates"
    }
}
