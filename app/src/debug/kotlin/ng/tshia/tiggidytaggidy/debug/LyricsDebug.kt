package ng.tshia.tiggidytaggidy.debug

import android.content.ContentResolver
import android.content.ContentUris
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import ng.tshia.tiggidytaggidy.core.Aligned
import ng.tshia.tiggidytaggidy.core.CancelToken
import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.core.LyricsException
import ng.tshia.tiggidytaggidy.core.Progress as AlignProgress
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.alignLyrics
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.core.parseLrc
import ng.tshia.tiggidytaggidy.core.readTags
import ng.tshia.tiggidytaggidy.lyrics.HttpLrclibHttp
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import ng.tshia.tiggidytaggidy.lyrics.LrclibClient

/** Log tag of the lyrics debug screen: `adb logcat -s TiggidyLyrics`. */
const val LYRICS_TAG = "TiggidyLyrics"

/** The folder (below `Music/`) the test songs are read from. */
const val LYRICS_TEST_DIR = "Music/TiggidyTest/"

private const val LYRICS_DEBUG_DIR = "lyrics-debug"
private const val MS_PER_SECOND = 1000.0
private const val LATE_SECONDS = 3.0
private const val SHOWN_LINES = 2

/** What the lyrics debug screen can do; the label is the value of the intent extra `action`. */
enum class LyricsAction(val label: String) {
    LOOKUP("lookup"),
    ALIGN("align"),
    CANCEL("cancel"),
}

/** The action named by the intent extra, or null. */
fun parseLyricsAction(name: String?): LyricsAction? =
    LyricsAction.entries.firstOrNull { it.label == name }

/** The usage text for an unknown action. */
val LYRICS_ACTION_USAGE = LyricsAction.entries.joinToString("|") { it.label }

private fun oneLine(text: String?) = text.orEmpty().replace(Regex("\\s+"), " ").trim()

private fun seconds(ms: Long) = String.format(Locale.ROOT, "%.1f", ms / MS_PER_SECOND)

/** The file the lookup of [song] writes its text to and the align action reads it from. */
fun lyricsTextFile(filesDir: File, song: String) =
    File(File(filesDir, LYRICS_DEBUG_DIR), song.replace('/', '_') + ".txt")

/** The log line for the query of a lookup. */
fun formatQuery(song: String, tags: SongTags, seconds: Long) =
    "action=lookup song=$song query title=\"${oneLine(tags.title)}\" " +
        "artist=\"${oneLine(tags.artist)}\" album=\"${oneLine(tags.album)}\" seconds=$seconds"

/** The result kind and its detail, as `kind` and `key=value` text, for the log line. */
fun lookupKind(result: LookupResult): String =
    when (result) {
        LookupResult.NoQuery -> "no_query"
        is LookupResult.TryLater -> "try_later reason=\"${oneLine(result.reason)}\""
        is LookupResult.Answer ->
            when (val found = result.found) {
                is Found.Synced -> "synced lines=${found.lines.size}"
                is Found.Plain -> "plain lines=${found.text.lines().size}"
                Found.Instrumental -> "instrumental"
                Found.NotFound -> "not_found"
            }
    }

/** The text of a lookup result worth keeping for the align action, or null. */
fun lookupText(result: LookupResult): String? =
    when ((result as? LookupResult.Answer)?.found) {
        is Found.Synced -> formatLrc((result.found as Found.Synced).lines)
        is Found.Plain -> (result.found as Found.Plain).text
        else -> null
    }

/** The first two lines of [text] that are not blank, shortened to one line each. */
fun firstLines(text: String): List<String> =
    text.lines().map(::oneLine).filter { it.isNotEmpty() }.take(SHOWN_LINES)

/** The text to align and the start of each of its lines the lookup gave (the reference). */
data class AlignInput(val text: String, val references: List<Long?>, val hasReference: Boolean)

/**
 * Prepares [text] for aligning: LRC text gives its lines' text and their timestamps, plain text
 * itself without references. The lines the aligner drops (blank ones and `[Section]` labels) are
 * dropped here too, so the references line up with the aligned lines.
 */
fun alignInput(text: String): AlignInput {
    val lrc = parseLrc(text)
    val lines =
        lrc?.lines?.map { it.text to it.startMs?.toLong() } ?: text.lines().map { it to null }
    val kept =
        lines
            .map { (line, start) -> line.trim() to start }
            .filter { (line, _) ->
                line.isNotEmpty() && !(line.startsWith("[") && line.endsWith("]"))
            }
    return AlignInput(kept.joinToString("\n") { it.first }, kept.map { it.second }, lrc != null)
}

/** How well the aligned starts match the references; seconds and shares as 0..1. */
data class AlignStats(
    val medianErrorSeconds: Double?,
    val lateShare: Double?,
    val untimedShare: Double,
)

/** Compares the aligned starts [got] with the [references] (both in ms, null for none). */
fun alignStats(references: List<Long?>, got: List<Long?>): AlignStats {
    val pairs = references.zip(got)
    val errors = pairs.mapNotNull { (ref, start) ->
        if (ref != null && start != null) abs(start - ref) / MS_PER_SECOND else null
    }
    val sorted = errors.sorted()
    val median =
        when {
            sorted.isEmpty() -> null
            sorted.size % 2 == 1 -> sorted[sorted.size / 2]
            else -> (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
        }
    val untimed = pairs.count { (_, start) -> start == null }
    return AlignStats(
        median,
        if (errors.isEmpty()) null else errors.count { it > LATE_SECONDS }.toDouble() / errors.size,
        if (pairs.isEmpty()) 0.0 else untimed.toDouble() / pairs.size,
    )
}

private fun number(value: Double?) = value?.let { String.format(Locale.ROOT, "%.3f", it) } ?: "n/a"

/** The log line for [stats]. */
fun formatStats(stats: AlignStats) =
    "action=align stats median_abs_err_s=${number(stats.medianErrorSeconds)} " +
        "over_3s_share=${number(stats.lateShare)} untimed_share=${number(stats.untimedShare)}"

/** The log line for aligned line [index]. */
fun formatAlignedLine(index: Int, reference: Long?, got: Long?, confidence: Double) =
    "action=align line $index ref=${reference ?: "-"} got=${got ?: "-"} " +
        "conf=${number(confidence)}"

/** The reason of any failure, as one line; UniFFI writes the text of a tuple variant as `v1=`. */
fun errorReason(e: Throwable): String =
    oneLine(
        when (e) {
            is LyricsException,
            is TagsException -> e.message?.removePrefix("v1=")
            else -> e.message
        } ?: e.javaClass.simpleName,
    )

/** Opens the test song called [name] read-only, or null when there is none. */
fun interface SongOpener {
    fun open(name: String): ParcelFileDescriptor?
}

/** Finds a song of [LYRICS_TEST_DIR] in the media store by display name and opens it. */
class MediaStoreSongOpener(private val resolver: ContentResolver) : SongOpener {
    override fun open(name: String): ParcelFileDescriptor? {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val id =
            resolver
                .query(
                    collection,
                    arrayOf(MediaStore.MediaColumns._ID),
                    "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND " +
                        "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
                    arrayOf(name, LYRICS_TEST_DIR),
                    null,
                )
                ?.use { if (it.moveToFirst()) it.getLong(0) else null } ?: return null
        return resolver.openFileDescriptor(ContentUris.withAppendedId(collection, id), "r")
    }
}

/** The calls into the Rust core and the lookup; tests replace them so no model is needed. */
class LyricsDebugHooks(
    val readTags: (fd: Int) -> SongTags = ::readTags,
    val lookup:
        (title: String?, artist: String?, album: String?, durationMs: Long) -> LookupResult =
        LrclibClient(HttpLrclibHttp())::lookup,
    val align:
        (
            fd: Int,
            hint: String,
            text: String,
            modelsDir: String,
            progress: AlignProgress,
            cancel: CancelHandle,
        ) -> Aligned =
        { fd, hint, text, dir, progress, cancel ->
            alignLyrics(fd, hint, text, dir, progress, cancel.token())
        },
    val status: () -> String? = {
        runCatching { File("/proc/self/status").readText() }.getOrNull()
    },
    val nowMs: () -> Long = { System.nanoTime() / NANOS_PER_MS },
) {
    private companion object {
        const val NANOS_PER_MS = 1_000_000L
    }
}

/**
 * A cancel request that creates the core's [CancelToken] only when the real align asks for it, so
 * tests need no native object.
 */
class CancelHandle {
    private var made: CancelToken? = null

    /** True once [cancel] was called. */
    @get:Synchronized
    var isCancelled = false
        private set

    /** The core's token; cancelled at once when [cancel] came first. */
    @Synchronized
    fun token(): CancelToken =
        made
            ?: CancelToken().also {
                made = it
                if (isCancelled) it.cancel()
            }

    /** Asks the run to stop between two steps. */
    @Synchronized
    fun cancel() {
        isCancelled = true
        made?.cancel()
    }
}

/** The align run that is going; it outlives the screen, so a later `cancel` reaches it. */
class RunningAlign {
    private val token = AtomicReference<CancelHandle?>(null)

    /** Takes the place of the running align; false when one is already running. */
    fun start(next: CancelHandle) = token.compareAndSet(null, next)

    /** Frees the place. */
    fun finish() = token.set(null)

    /** Cancels the running align; false when none runs. */
    fun cancel(): Boolean = token.get()?.also { it.cancel() } != null
}

/** The run shared by every instance of the screen. */
object LyricsDebugSession {
    val running = RunningAlign()
}

/**
 * Performs the actions of the lyrics debug screen. Every result line goes to [log] (the screen's
 * default logs with `Log.i` under [LYRICS_TAG]); the lines are also returned.
 */
class LyricsDebugController(
    private val filesDir: File,
    private val opener: SongOpener,
    private val hooks: LyricsDebugHooks = LyricsDebugHooks(),
    private val running: RunningAlign = LyricsDebugSession.running,
    private val log: (String) -> Unit = { Log.i(LYRICS_TAG, it) },
) {
    private val lines = mutableListOf<String>()

    private fun say(line: String) {
        synchronized(lines) { lines += line }
        log(line)
    }

    /** Does [action] for [song] and returns what it logged. Never throws. */
    fun perform(action: LyricsAction, song: String?): List<String> {
        synchronized(lines) { lines.clear() }
        try {
            when (action) {
                LyricsAction.CANCEL ->
                    say(
                        if (running.cancel()) "action=cancel cancelled=true"
                        else "action=cancel cancelled=false reason=nothing running",
                    )
                LyricsAction.LOOKUP -> withSong(action, song, ::lookup)
                LyricsAction.ALIGN -> withSong(action, song, ::align)
            }
        } catch (e: Exception) {
            say("action=${action.label} song=${song.orEmpty()} error=${errorReason(e)}")
        } catch (e: LinkageError) {
            say("action=${action.label} song=${song.orEmpty()} error=${errorReason(e)}")
        }
        return synchronized(lines) { lines.toList() }
    }

    private fun withSong(action: LyricsAction, song: String?, run: (String, Int) -> Unit) {
        if (song.isNullOrEmpty()) {
            say("action=${action.label} error=missing extra song")
            return
        }
        val file =
            try {
                opener.open(song)
            } catch (e: IOException) {
                say("action=${action.label} song=$song error=${errorReason(e)}")
                return
            }
        if (file == null) {
            say("action=${action.label} song=$song error=not found in $LYRICS_TEST_DIR")
            return
        }
        file.use { run(song, it.fd) }
    }

    private fun lookup(song: String, fd: Int) {
        val tags = hooks.readTags(fd)
        val seconds = (tags.durationMs.toLong() + HALF_SECOND) / MS_PER_SECOND
        say(formatQuery(song, tags, seconds))
        val start = hooks.nowMs()
        val result = hooks.lookup(tags.title, tags.artist, tags.album, tags.durationMs.toLong())
        val took = hooks.nowMs() - start
        say("action=lookup song=$song result=${lookupKind(result)} took_ms=$took")
        val text = lookupText(result)
        val file = lyricsTextFile(filesDir, song)
        if (text == null) {
            file.delete()
            return
        }
        firstLines(text).forEachIndexed { i, line ->
            say("action=lookup first_line ${i + 1}=$line")
        }
        file.parentFile?.mkdirs()
        file.writeText(text)
        say("action=lookup song=$song wrote=${file.path}")
    }

    private fun align(song: String, fd: Int) {
        val file = lyricsTextFile(filesDir, song)
        if (!file.isFile) {
            say("action=align song=$song error=no text (run lookup first: ${file.path})")
            return
        }
        val input = alignInput(file.readText())
        val models = File(filesDir, "models").path
        val token = CancelHandle()
        if (!running.start(token)) {
            say("action=align song=$song error=another align is running")
            return
        }
        val start = hooks.nowMs()
        say("action=align song=$song start references=${input.hasReference}")
        val progress =
            object : AlignProgress {
                override fun step(done: UInt, total: UInt) =
                    say("action=align step $done/$total at ${seconds(hooks.nowMs() - start)}")
            }
        try {
            val hint = song.substringAfterLast('.', "")
            val aligned = hooks.align(fd, hint, input.text, models, progress, token)
            report(song, input, aligned, hooks.nowMs() - start)
        } finally {
            running.finish()
        }
    }

    private fun report(song: String, input: AlignInput, aligned: Aligned, tookMs: Long) {
        val peak = hooks.status()?.let { parseStatusMb(it, "VmHWM") }
        say(
            "action=align song=$song done total_s=${seconds(tookMs)} " +
                "peak_mb=${peak ?: "unknown"} timed_share=${number(aligned.timedShare.toDouble())} " +
                "lines=${aligned.lines.size}",
        )
        val got = aligned.lines.map { it.startMs?.toLong() }
        aligned.lines.forEachIndexed { i, line ->
            say(formatAlignedLine(i, input.references.getOrNull(i), got[i], line.confidence))
        }
        if (input.hasReference) say(formatStats(alignStats(input.references, got)))
    }

    private companion object {
        const val HALF_SECOND = 500L
        const val MS_PER_SECOND = 1000L
    }
}
