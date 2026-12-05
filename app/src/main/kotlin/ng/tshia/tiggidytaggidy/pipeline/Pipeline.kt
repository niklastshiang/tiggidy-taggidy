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
import ng.tshia.tiggidytaggidy.library.OpenedSong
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
 * it. With the setting on, LRCLIB's synced lyrics, once written, are also remembered for a check on
 * the phone ([PipelineMemory.rememberCheck]); the service makes it. The `.lrc` next to a song is
 * not read: other apps' files are invisible to the app (library-9), and its own exist only next to
 * tags it wrote. What a single song throws is caught for that song, and an attempt is counted in
 * the memory before the step that can fail (SPEC-pipeline, "One song never stops the others").
 */
class Pipeline(
    private val library: Library,
    private val lrclib: Lookup,
    private val memory: PipelineMemory,
    private val readTags: (fd: Int) -> SongTags = ::readTags,
    private val today: () -> Long = { LocalDate.now().toEpochDay() },
    private val decide: (SongFacts) -> Step = ::nextStep,
    private val lyricsWanted: () -> Boolean = { true },
    private val checkWanted: () -> Boolean = { false },
) : SongSink {

    override suspend fun process(song: Song): SinkResult {
        // Lyrics dropped from the bar: no lookup, the memory stays (SPEC-pipeline "For app-shell").
        if (!lyricsWanted()) return SinkResult.SKIPPED
        val opened = open(song) ?: return SinkResult.SKIPPED
        val stamp = opened.stamp
        val result =
            try {
                handle(song, opened)
            } catch (e: CancellationException) {
                memory.endAttempt(song.uri)
                throw e
            } catch (e: TagsException.Io) {
                // Counted as an attempt of this song; whether it is the song's fault or the
                // system's is for the run to see, when three such songs come in a row.
                Log.w(TAG, "${song.displayName}: I/O error, left for the next run: $e")
                memory.attemptFailed(song.uri, stamp)
                return SinkResult.IO_ERROR
            } catch (e: Exception) {
                // One song never stops the others (SPEC-pipeline): its attempt stays counted, and
                // the third one parks it. Whatever the core threw, a panic included, ends here.
                Log.w(TAG, "${song.displayName} threw, left for the next run: $e", e)
                memory.attemptFailed(song.uri, stamp)
                return SinkResult.SKIPPED
            }
        memory.endAttempt(song.uri)
        return result
    }

    /** The job's step for [song], opened as [opened] (closed here); an attempt is counted in it. */
    private suspend fun handle(song: Song, opened: OpenedSong): SinkResult {
        val (tags, stamp, remembered) =
            when (val read = read(song, opened)) {
                is ReadOutcome.Read -> read
                is ReadOutcome.Stop -> return read.result
            }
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

    /** What reading a song before deciding came to. */
    private sealed interface ReadOutcome {
        /** The tags, the stamp and the memory of the song. */
        data class Read(val tags: SongTags, val stamp: FileStamp, val memory: Memory) : ReadOutcome

        /** Nothing to decide; [result] goes back to the run. */
        data class Stop(val result: SinkResult) : ReadOutcome
    }

    /** Opens [song]; null when it cannot be (gone, or not to be opened now): it is skipped. */
    private fun open(song: Song): OpenedSong? =
        try {
            library.openForReading(song)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.i(TAG, "cannot open ${song.displayName}: $e")
            null
        }

    /**
     * The song's tags, stamp and memory, and the attempt counted before the tags are read. A song
     * that failed before as it is now, or has used its attempts, is skipped (its tags are not read
     * again). A file the tags cannot read, or a kind of file they cannot write, is remembered as
     * failed. An I/O error is not the file's fault as such (a descriptor the core cannot use, as
     * with the reopen stock Android 17 refused, spikes/proc-fd) and is no reason to stop the run:
     * it is an error of this song, left to [process], which counts it.
     */
    private fun read(song: Song, opened: OpenedSong): ReadOutcome = opened.use {
        // An undo that died before its stamp was remembered holds for the stamp found now.
        memory.settleTakingBack(song.uri, it.stamp)
        val remembered = memory.recall(song.uri, it.stamp)
        if (remembered == Memory.Failed) {
            Log.i(TAG, "failed before, left alone until it changes: ${song.displayName}")
            return ReadOutcome.Stop(SinkResult.SKIPPED)
        }
        if (!memory.beginAttempt(song.uri, it.stamp)) {
            Log.i(TAG, "attempts used up, left alone until it changes: ${song.displayName}")
            return ReadOutcome.Stop(SinkResult.SKIPPED)
        }
        try {
            ReadOutcome.Read(readTags(it.descriptor.fd), it.stamp, remembered)
        } catch (e: TagsException) {
            if (e is TagsException.Io) throw e
            Log.i(TAG, "unreadable, left alone until it changes: ${song.displayName}: $e")
            memory.remember(song.uri, it.stamp, Memory.Failed)
            ReadOutcome.Stop(SinkResult.SKIPPED)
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
                // A check waiting for the service stays; everything else is over.
                memory.settle(song.uri, stamp)
                SinkResult.DONE
            }
            is Step.Write -> write(song, stamp, step.lines, formatLrc(step.lines), checkable = true)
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
        checkable: Boolean = false,
    ): SinkResult {
        val outcome =
            library.write(
                listOf(
                    SongResult(song, stamp, syncedLyricsEdit(lines), lrc = lrc, lyrics = lines),
                ),
            )
        val written = outcome.results.getValue(song.uri)
        Log.i(TAG, "${song.displayName}: $written, lrc ${outcome.lrc[song.uri]}")
        return when (written) {
            WriteResult.WRITTEN -> {
                memory.remember(song.uri, stamp, Memory.New)
                if (checkable && checkWanted()) rememberCheck(song, lines)
                SinkResult.DONE
            }
            WriteResult.CHANGED,
            WriteResult.GONE,
            // No room for the safety copy: nothing is remembered, a later run tries again.
            WriteResult.NO_ROOM -> SinkResult.SKIPPED
            // Write access was not granted: the next songs would fare no better.
            WriteResult.REFUSED -> SinkResult.NOT_READY
            WriteResult.FAILED,
            WriteResult.UNSUPPORTED -> {
                // Under the stamp the file has now: the copy that went back changed it.
                memory.remember(song.uri, outcome.after[song.uri] ?: stamp, Memory.Failed)
                SinkResult.SKIPPED
            }
        }
    }

    /**
     * Remembers [lines], just written, for a check. The row is for the file as it is now, which the
     * write changed, so the stamp is read again; a file that cannot be read again is not checked.
     */
    private fun rememberCheck(song: Song, lines: List<TimedLine>) {
        val after =
            try {
                library.openForReading(song).use { it.stamp }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.i(TAG, "not checked, cannot read ${song.displayName} again: $e")
                return
            }
        memory.rememberCheck(song.uri, after, lines)
    }

    private companion object {
        const val TAG = "TiggidyPipeline"
    }
}
