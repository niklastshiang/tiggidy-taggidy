package ng.tshia.tiggidytaggidy.pipeline

import android.util.Log
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.SongFacts
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.Step
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.core.instrumentalLrc
import ng.tshia.tiggidytaggidy.core.lyricsDone
import ng.tshia.tiggidytaggidy.core.nextStep
import ng.tshia.tiggidytaggidy.core.parseLrc
import ng.tshia.tiggidytaggidy.core.readTags
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.SongSink
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.library.syncedLyricsEdit
import ng.tshia.tiggidytaggidy.lyrics.LookupResult

/** A lookup at LRCLIB; `LrclibClient::lookup` in the app, a fake in tests. */
fun interface Lookup {
    /** Looks one song up by its tags and length. */
    fun lookup(title: String?, artist: String?, album: String?, durationMs: Long): LookupResult
}

/**
 * `pipeline` in the job (SPEC-pipeline): reads a song's tags, asks LRCLIB at most once, and writes
 * synced lyrics or the instrumental marker at once. A song that needs alignment is remembered as
 * waiting and handed back as skipped, so it does not stop the run; the foreground service aligns
 * it. The `.lrc` next to a song is not read: other apps' files are invisible to the app
 * (library-9), and its own exist only next to tags it wrote.
 */
class Pipeline(
    private val library: Library,
    private val lrclib: Lookup,
    private val memory: PipelineMemory,
    private val readTags: (fd: Int) -> SongTags = ::readTags,
    private val today: () -> Long = { LocalDate.now().toEpochDay() },
    private val decide: (SongFacts) -> Step = ::nextStep,
) : SongSink {

    override suspend fun process(song: Song): SinkResult {
        val (tags, stamp, remembered) = read(song) ?: return SinkResult.SKIPPED
        var facts =
            SongFacts(
                done = lyricsDone(tags.lyrics, null),
                ownPlain = tags.lyrics.plain,
                canAsk = !tags.title.isNullOrBlank() && !tags.artist.isNullOrBlank(),
                lookup = null,
                memory = remembered,
                today = today(),
            )
        var step = decide(facts)
        if (step is Step.Lookup) {
            facts =
                when (
                    val answer =
                        lrclib.lookup(tags.title, tags.artist, tags.album, tags.durationMs.toLong())
                ) {
                    is LookupResult.Answer -> facts.copy(lookup = answer.found)
                    LookupResult.NoQuery -> facts.copy(canAsk = false)
                    is LookupResult.TryLater -> {
                        Log.i(TAG, "LRCLIB: try later (${answer.reason}): ${song.displayName}")
                        return SinkResult.NOT_READY
                    }
                }
            step = decide(facts)
        }
        return carryOut(song, stamp, remembered, step)
    }

    /** What is read of a song before deciding. */
    private data class Read(val tags: SongTags, val stamp: FileStamp, val memory: Memory)

    /**
     * The song's tags, stamp and memory, or null when it cannot be opened or read, or failed before
     * as it is now (then its tags are not read again).
     */
    private fun read(song: Song): Read? {
        val opened =
            try {
                library.openForReading(song)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.i(TAG, "cannot open ${song.displayName}: $e")
                return null
            }
        return opened.use {
            val remembered = memory.recall(song.uri, it.stamp)
            if (remembered == Memory.Failed) {
                Log.i(TAG, "failed before, left alone until it changes: ${song.displayName}")
                return null
            }
            try {
                Read(readTags(it.descriptor.fd), it.stamp, remembered)
            } catch (e: TagsException) {
                Log.i(TAG, "unreadable, left alone until it changes: ${song.displayName}: $e")
                memory.remember(song.uri, it.stamp, Memory.Failed)
                null
            }
        }
    }

    private suspend fun carryOut(
        song: Song,
        stamp: FileStamp,
        remembered: Memory,
        step: Step,
    ): SinkResult =
        when (step) {
            Step.AlreadyDone -> {
                memory.remember(song.uri, stamp, Memory.New)
                SinkResult.DONE
            }
            is Step.Write -> write(song, stamp, step.lines, formatLrc(step.lines))
            Step.WriteInstrumental -> {
                val text = instrumentalLrc()
                write(song, stamp, checkNotNull(parseLrc(text)).lines, text)
            }
            is Step.Align -> {
                memory.remember(song.uri, stamp, Memory.Waiting(step.text))
                SinkResult.SKIPPED
            }
            is Step.NothingFound -> {
                val misses = (remembered as? Memory.NoLyrics)?.misses ?: 0u
                memory.remember(song.uri, stamp, Memory.NoLyrics(misses + 1u, today()))
                SinkResult.SKIPPED
            }
            is Step.Skip -> {
                Log.i(TAG, "${song.displayName}: ${step.reason}")
                SinkResult.SKIPPED
            }
            // nextStep never asks for a second lookup; should it, the song waits for the next run.
            Step.Lookup -> SinkResult.SKIPPED
        }

    private suspend fun write(
        song: Song,
        stamp: FileStamp,
        lines: List<TimedLine>,
        lrc: String,
    ): SinkResult {
        val outcome =
            library.write(listOf(SongResult(song, stamp, syncedLyricsEdit(lines), lrc = lrc)))
        val written = outcome.results.getValue(song.uri)
        Log.i(TAG, "${song.displayName}: $written, lrc ${outcome.lrc[song.uri]}")
        return when (written) {
            WriteResult.WRITTEN -> {
                memory.remember(song.uri, stamp, Memory.New)
                SinkResult.DONE
            }
            WriteResult.CHANGED,
            WriteResult.GONE -> SinkResult.SKIPPED
            // Write access was not granted: the next songs would fare no better.
            WriteResult.REFUSED -> SinkResult.NOT_READY
            WriteResult.FAILED -> {
                memory.remember(song.uri, stamp, Memory.Failed)
                SinkResult.SKIPPED
            }
        }
    }

    private companion object {
        const val TAG = "TiggidyPipeline"
    }
}
