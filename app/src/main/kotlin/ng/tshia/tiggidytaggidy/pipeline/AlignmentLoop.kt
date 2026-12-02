package ng.tshia.tiggidytaggidy.pipeline

import android.util.Log
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException
import ng.tshia.tiggidytaggidy.core.Aligned
import ng.tshia.tiggidytaggidy.core.LyricsException
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.Progress
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.library.syncedLyricsEdit
import ng.tshia.tiggidytaggidy.lyrics.CancelHandle

/**
 * Aligns plain text with the song behind a descriptor; `align_lyrics` (with [CancelHandle.token])
 * in the app.
 */
fun interface Aligner {
    /** Aligns [text] with the song behind [fd]; [hint] is its MIME type. */
    fun align(
        fd: Int,
        hint: String?,
        text: String,
        progress: Progress,
        cancel: CancelHandle,
    ): Aligned
}

/** What the owner sees while songs are aligned. */
interface AlignmentNotice {
    /** Song [n] of [m], [title], is being aligned. */
    fun aligning(title: String, n: Int, m: Int)

    /** [done] of [total] steps of the current song are finished. */
    fun progress(done: Int, total: Int)

    /** The model files are missing or broken; alignment stopped. */
    fun modelProblem(reason: String)

    /**
     * A manual run stopped at [LOW_BATTERY_PERCENT] percent while unplugged; [waiting] songs still
     * wait.
     */
    fun batteryLow(waiting: Int)

    /** The loop ended; the progress goes away (a model notice stays). */
    fun clear()
}

/** Why the loop ended. */
enum class LoopEnd {
    /** No song waits any more (or every waiting one was tried in this loop). */
    EMPTY,

    /** The phone was unplugged; the next song waits for the next start. */
    UNPLUGGED,

    /** A run the owner started unplugged and the charge fell to [LOW_BATTERY_PERCENT] or less. */
    BATTERY_LOW,

    /** The owner pressed Cancel. */
    CANCELLED,

    /** The model files are missing or broken. */
    MODEL,

    /** Write access was not granted; the next songs would fare no better. */
    NOT_READY,
}

/**
 * The charge, in percent, at or below which a manual run stops while the phone is not charging
 * (SPEC-pipeline, *The service's loop*).
 */
const val LOW_BATTERY_PERCENT = 20

/**
 * The foreground service's work (SPEC-pipeline, *The service's loop*): the songs the memory marks
 * as waiting, one at a time, each tried at most once per loop; the plug state is read again before
 * every song. A [manual] loop, started by the owner with "Synchronise now", goes on unplugged and
 * stops instead when [batteryPercent] (read before every song, only while unplugged) is
 * [LOW_BATTERY_PERCENT] or less; plugged in, the charge does not matter. The loop's own starts keep
 * the rule "never unplugged". An aligned song is written like synced lyrics, lines without a time
 * as plain text (decision 3a). `NoText`, `LowConfidence` and `LowAgreement` count as nothing found,
 * `Audio` as a failed file, `Model` stops the loop.
 */
class AlignmentLoop(
    private val library: Library,
    private val memory: PipelineMemory,
    private val aligner: Aligner,
    private val pluggedIn: () -> Boolean,
    private val notice: AlignmentNotice,
    private val cancel: CancelHandle,
    private val today: () -> Long = { LocalDate.now().toEpochDay() },
    private val includeBacklog: () -> Boolean = { true },
    private val batteryPercent: () -> Int = { 100 },
    private val manual: Boolean = false,
) {
    /**
     * Runs until no song waits, the phone is unplugged (a manual loop: the charge is low), Cancel
     * is pressed or a run must stop.
     */
    suspend fun run(): LoopEnd {
        val tried = mutableSetOf<String>()
        var n = 0
        try {
            while (true) {
                if (cancel.isCancelled) return LoopEnd.CANCELLED
                if (!pluggedIn()) {
                    if (!manual) return LoopEnd.UNPLUGGED
                    if (batteryPercent() <= LOW_BATTERY_PERCENT) {
                        notice.batteryLow(memory.waiting(includeBacklog()).size)
                        return LoopEnd.BATTERY_LOW
                    }
                }
                val waiting =
                    memory.waiting(includeBacklog()).filter { it.song.uri.toString() !in tried }
                val next = waiting.firstOrNull() ?: return LoopEnd.EMPTY
                tried += next.song.uri.toString()
                n++
                notice.aligning(
                    next.song.displayName.substringBeforeLast('.'),
                    n,
                    n - 1 + waiting.size,
                )
                alignOne(next)?.let {
                    return it
                }
            }
        } finally {
            notice.clear()
        }
    }

    /** Aligns and writes one song; null to go on with the next, else why the loop ends. */
    private suspend fun alignOne(waiting: WaitingSong): LoopEnd? {
        val song = waiting.song
        val opened =
            try {
                library.openForReading(song)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.i(TAG, "cannot open ${song.displayName}: $e")
                return null
            }
        val aligned = opened.use {
            if (it.stamp != waiting.stamp) {
                // The file changed since its text was found: the job decides again.
                memory.remember(song.uri, waiting.stamp, Memory.New)
                return null
            }
            try {
                aligner.align(it.descriptor.fd, song.mimeType, waiting.text, progress(), cancel)
            } catch (e: LyricsException) {
                return failed(waiting, e)
            }
        }
        val lines = aligned.lines.map { TimedLine(it.startMs, it.text) }
        val outcome =
            library.write(
                listOf(
                    SongResult(
                        song,
                        waiting.stamp,
                        syncedLyricsEdit(lines),
                        lrc = formatLrc(lines),
                    ),
                ),
            )
        val written = outcome.results.getValue(song.uri)
        Log.i(TAG, "${song.displayName}: aligned (agreement ${aligned.agreement}), $written")
        return when (written) {
            WriteResult.WRITTEN,
            WriteResult.CHANGED,
            WriteResult.GONE -> {
                // Done, or the file is no longer what was aligned: the job decides again.
                memory.remember(song.uri, waiting.stamp, Memory.New)
                null
            }
            WriteResult.REFUSED -> LoopEnd.NOT_READY
            WriteResult.FAILED -> {
                memory.remember(song.uri, waiting.stamp, Memory.Failed)
                null
            }
        }
    }

    private fun failed(waiting: WaitingSong, e: LyricsException): LoopEnd? {
        Log.i(TAG, "${waiting.song.displayName}: ${e.javaClass.simpleName} ${e.message}")
        return when (e) {
            is LyricsException.NoText,
            is LyricsException.LowConfidence,
            is LyricsException.LowAgreement -> {
                memory.remember(waiting.song.uri, waiting.stamp, Memory.NoLyrics(1u, today()))
                null
            }
            is LyricsException.Audio -> {
                memory.remember(waiting.song.uri, waiting.stamp, Memory.Failed)
                null
            }
            is LyricsException.Model -> {
                notice.modelProblem(e.v1)
                LoopEnd.MODEL
            }
            is LyricsException.Cancelled -> LoopEnd.CANCELLED
        }
    }

    private fun progress(): Progress =
        object : Progress {
            override fun step(done: UInt, total: UInt) =
                notice.progress(done.toInt(), total.toInt())
        }

    private companion object {
        const val TAG = "TiggidyPipeline"
    }
}
