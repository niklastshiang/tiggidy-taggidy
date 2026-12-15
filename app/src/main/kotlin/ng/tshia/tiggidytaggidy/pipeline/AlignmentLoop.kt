package ng.tshia.tiggidytaggidy.pipeline

import android.util.Log
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.core.Aligned
import ng.tshia.tiggidytaggidy.core.AlignedLine
import ng.tshia.tiggidytaggidy.core.CheckVerdict
import ng.tshia.tiggidytaggidy.core.GenreException
import ng.tshia.tiggidytaggidy.core.LyricsException
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.Progress
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.checkLyrics
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.GenreSource
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.RunSignal
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.library.songEdit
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
    /** Song [n] of [m], [title], is being aligned; [uri] is the song's. */
    fun aligning(title: String, n: Int, m: Int, uri: String)

    /**
     * Song [n] of [m], [title], is being heard for its genre (not aligned); [uri] is the song's.
     */
    fun hearing(title: String, n: Int, m: Int, uri: String)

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
 * Whether a manual run, unplugged, must stop at [percent] (SPEC-pipeline, *The service's loop*):
 * the rule of the alignment and of the job's runs, in one place.
 */
fun isBatteryLow(percent: Int): Boolean = percent <= LOW_BATTERY_PERCENT

/**
 * The foreground service's work (SPEC-pipeline, *The service's loop*): the songs the memory marks
 * as waiting, one at a time, each tried at most once per loop; the plug state is read again before
 * every song. A [manual] loop, started by the owner with "Synchronise now", goes on unplugged and
 * stops instead when [batteryPercent] (read before every song, only while unplugged) is
 * [LOW_BATTERY_PERCENT] or less; plugged in, the charge does not matter. The loop's own starts keep
 * the rule "never unplugged". An aligned song is written like synced lyrics, lines without a time
 * as plain text (decision 3a). `NoText`, `LowConfidence` and `LowAgreement` count as nothing found,
 * `Audio` as a failed file, `Model` stops the loop. After the waiting songs it takes the songs to
 * check (LRCLIB's synced lyrics written while the setting was on, [PipelineMemory.checks]): it
 * aligns their text and lets [decide] keep or replace the lyrics. The notice names each song by
 * [titleOf], the file's name when that knows no title (SPEC-app-shell, *The list*).
 */
class AlignmentLoop(
    private val library: SelfLibrary,
    private val memory: PipelineMemory,
    private val aligner: Aligner,
    private val pluggedIn: () -> Boolean,
    private val notice: AlignmentNotice,
    private val cancel: CancelHandle,
    private val today: () -> Long = { LocalDate.now().toEpochDay() },
    private val includeBacklog: () -> Boolean = { true },
    private val batteryPercent: () -> Int = { 100 },
    private val manual: Boolean = false,
    private val decide: (List<TimedLine>, List<AlignedLine>) -> CheckVerdict = ::checkLyrics,
    private val titleOf: (Song) -> String? = { null },
    private val genre: GenreHearing? = null,
    private val alignWanted: () -> Boolean = { true },
) {
    /**
     * Runs until no song waits, the phone is unplugged (a manual loop: the charge is low), Cancel
     * is pressed or a run must stop.
     */
    suspend fun run(): LoopEnd {
        val tried = mutableSetOf<String>()
        val heard = mutableSetOf<String>()
        var listeningStopped = false
        var hearList: List<SongToHear>? = null
        var n = 0
        try {
            while (true) {
                if (cancel.isCancelled) return LoopEnd.CANCELLED
                // Read once: the genre is heard only while plugged in, also in a manual loop.
                val plugged = pluggedIn()
                if (!plugged) {
                    if (!manual) return LoopEnd.UNPLUGGED
                    if (isBatteryLow(batteryPercent())) {
                        notice.batteryLow(memory.toAlign(includeBacklog()))
                        return LoopEnd.BATTERY_LOW
                    }
                }
                val aligning = alignWanted()
                val waiting =
                    if (aligning) {
                        memory.waiting(includeBacklog()).filter { it.song.uri.toString() !in tried }
                    } else {
                        emptyList()
                    }
                val checks =
                    if (aligning) {
                        memory.checks(includeBacklog()).filter { it.song.uri.toString() !in tried }
                    } else {
                        emptyList()
                    }
                // The order (SPEC-genre-mood 9): new songs to hear, new songs waiting to be
                // aligned, existing songs to hear, existing songs to align, then the checks. The
                // genre's songs are heard one at a time, between the aligner's calls: never while
                // its models are open. The list is read once per loop, its head checked again.
                fun nextToHear(origin: Origin): SongToHear? {
                    if (genre == null || !plugged || listeningStopped) return null
                    val list = hearList ?: genre.pending(includeBacklog()).also { hearList = it }
                    for (candidate in list) {
                        val key = candidate.song.uri.toString()
                        if (candidate.origin != origin || key in heard) continue
                        if (genre.stillToHear(candidate)) return candidate
                        heard += key
                    }
                    return null
                }
                suspend fun hear(next: SongToHear): LoopEnd? {
                    val toHear = hearList.orEmpty().count { it.song.uri.toString() !in heard }
                    heard += next.song.uri.toString()
                    n++
                    notice.hearing(
                        titleFor(next.song),
                        n,
                        n - 1 + toHear + waiting.size + checks.size,
                        next.song.uri.toString(),
                    )
                    val end =
                        counted(next.song, next.stamp) {
                            hearOne(next, genre!!) { listeningStopped = true }
                        }
                    RunSignal.emit()
                    return end
                }
                val hearNew = nextToHear(Origin.NEW)
                if (hearNew != null) {
                    hear(hearNew)?.let {
                        return it
                    }
                    continue
                }
                if (waiting.firstOrNull()?.origin != Origin.NEW) {
                    val hearExisting = nextToHear(Origin.BACKLOG)
                    if (hearExisting != null) {
                        hear(hearExisting)?.let {
                            return it
                        }
                        continue
                    }
                }
                // Songs waiting for their first lyrics come before the checks.
                val song = waiting.firstOrNull()?.song ?: checks.firstOrNull()?.song
                if (song == null) return LoopEnd.EMPTY
                tried += song.uri.toString()
                n++
                notice.aligning(
                    titleFor(song),
                    n,
                    n - 1 + waiting.size + checks.size,
                    song.uri.toString(),
                )
                val end =
                    if (waiting.isNotEmpty()) {
                        val first = waiting.first()
                        counted(first.song, first.stamp) { alignOne(first) }
                    } else {
                        val first = checks.first()
                        counted(first.song, first.stamp) { checkOne(first) }
                    }
                // The song is written and its index row refreshed; open screens read again.
                RunSignal.emit()
                if (end != null) return end
            }
        } finally {
            notice.clear()
        }
    }

    /** The song's title when it is known, as the list says it; else the file's name. */
    private fun titleFor(song: Song): String =
        titleOf(song)?.takeIf { it.isNotBlank() } ?: song.displayName.substringBeforeLast('.')

    /**
     * Hears the genre of one song and writes it as a second write (SPEC-genre-mood 9); null to go
     * on, else why the loop ends. Always called between two songs, never inside an [Aligner.align]
     * call, so the genre model and the aligner's models are never open together (the loop is
     * sequential). A [GenreException.Model] or [GenreException.BadAnswer] is the model's, not the
     * song's: nothing is remembered, [stopListening] ends the listening of this loop and the
     * alignment goes on (rule 13).
     */
    private suspend fun hearOne(
        next: SongToHear,
        genre: GenreHearing,
        stopListening: () -> Unit,
    ): LoopEnd? {
        val song = next.song
        val opened =
            try {
                library.openForReading(song)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.i(TAG, "cannot open ${song.displayName} to hear it: $e")
                return null
            }
        val names = opened.use {
            // The file changed since the job listed it: the job decides again.
            if (it.stamp != next.stamp) return null
            try {
                genre.hear(it.descriptor.fd)
            } catch (e: GenreException) {
                Log.i(TAG, "${song.displayName}: genre: ${e.javaClass.simpleName} ${e.message}")
                when (e) {
                    is GenreException.Unsupported ->
                        genre.memory.remember(song.uri, next.stamp, Field.cannotBeHeard())
                    is GenreException.Damaged,
                    is GenreException.TooShort ->
                        genre.memory.remember(song.uri, next.stamp, Field.nothingHeard())
                    is GenreException.Model,
                    is GenreException.BadAnswer -> stopListening()
                }
                return null
            }
        }
        if (names.isEmpty()) {
            genre.memory.remember(song.uri, next.stamp, Field.nothingHeard())
            return null
        }
        // Remembered at once: a write that does not go through leaves it to the job (rule 11).
        genre.memory.remember(song.uri, next.stamp, Field.found(names, GenreSource.HEARD))
        return withContext(NonCancellable) { writeHeard(next, names, genre) }
    }

    private suspend fun writeHeard(
        next: SongToHear,
        names: List<String>,
        genre: GenreHearing,
    ): LoopEnd? {
        val song = next.song
        val self =
            library.write(
                listOf(
                    SongResult(
                        song,
                        next.stamp,
                        songEdit(null, null, null, genres = names),
                        genres = names,
                        sources = mapOf(SuggestionItem.GENRE to "heard"),
                    ),
                ),
            )
        if (song.uri in self.stored) {
            // The manual mode: the heard genre waits as a suggestion; the file is as it was.
            Log.i(TAG, "${song.displayName}: genre heard ($names), kept as a suggestion")
            return null
        }
        val outcome = self.outcome
        val written = outcome.results.getValue(song.uri)
        val after = outcome.after[song.uri]
        Log.i(TAG, "${song.displayName}: genre heard ($names), $written")
        // What waits for this song (its text, its check) goes along with the new stamp, so that
        // the app's own write does not take it away (rule 15); the library's wrapper moved the
        // memories of the other steps already.
        if (after != null) memory.follow(song.uri, next.stamp, after)
        return when (written) {
            WriteResult.WRITTEN -> {
                if (after != null) genre.memory.markWritten(song.uri, after, genre = true)
                null
            }
            // The file is no longer what was heard: the job decides again.
            WriteResult.CHANGED,
            WriteResult.GONE -> null
            WriteResult.REFUSED,
            WriteResult.NO_ROOM -> LoopEnd.NOT_READY
            WriteResult.FAILED,
            WriteResult.UNSUPPORTED -> {
                memory.remember(song.uri, after ?: next.stamp, Memory.Failed)
                null
            }
        }
    }

    /**
     * Runs [step] for [song] with an attempt counted before it (SPEC-pipeline, "One song never
     * stops the others"): cleared when the step ends, whatever its result; kept when it throws, and
     * the third one parks the song as failed. A song that threw is logged and the loop goes on;
     * cancelling is not an error. Null to go on, else why the loop ends.
     */
    private suspend fun counted(
        song: Song,
        stamp: FileStamp,
        step: suspend () -> LoopEnd?,
    ): LoopEnd? {
        if (!memory.beginAttempt(song.uri, stamp)) {
            Log.i(TAG, "${song.displayName}: attempts used up, failed until it changes")
            return null
        }
        val end =
            try {
                step()
            } catch (e: CancellationException) {
                memory.endAttempt(song.uri)
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "${song.displayName} threw, left for the next loop: $e", e)
                memory.attemptFailed(song.uri, stamp)
                return null
            }
        memory.endAttempt(song.uri)
        return end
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
        // A loop that is stopped meanwhile ends after the write and what is remembered of it.
        return withContext(NonCancellable) { writeAligned(waiting, lines, aligned.agreement) }
    }

    private suspend fun writeAligned(
        waiting: WaitingSong,
        lines: List<TimedLine>,
        agreement: Float,
    ): LoopEnd? {
        val song = waiting.song
        val self =
            library.write(
                listOf(
                    SongResult(
                        song,
                        waiting.stamp,
                        syncedLyricsEdit(lines),
                        lrc = formatLrc(lines),
                        lyrics = lines,
                        sources = mapOf(SuggestionItem.LYRICS to "aligned"),
                    ),
                ),
            )
        if (song.uri in self.stored) {
            // The manual mode: the aligned lyrics wait as a suggestion, and the text that waited
            // for the alignment is done with; the file is as it was.
            Log.i(TAG, "${song.displayName}: aligned (agreement $agreement), kept as a suggestion")
            memory.remember(song.uri, waiting.stamp, Memory.New)
            return null
        }
        val outcome = self.outcome
        val written = outcome.results.getValue(song.uri)
        Log.i(TAG, "${song.displayName}: aligned (agreement $agreement), $written")
        return when (written) {
            WriteResult.WRITTEN,
            WriteResult.CHANGED,
            WriteResult.GONE -> {
                // Done, or the file is no longer what was aligned: the job decides again.
                memory.remember(song.uri, waiting.stamp, Memory.New)
                null
            }
            // No write access, or no room for the safety copy: the next songs would fare no
            // better. The song stays waiting, with its text, for a later loop.
            WriteResult.REFUSED,
            WriteResult.NO_ROOM -> {
                followPutBack(song, waiting.stamp, outcome)
                LoopEnd.NOT_READY
            }
            WriteResult.FAILED,
            WriteResult.UNSUPPORTED -> {
                // Under the stamp the file has now: the copy that went back changed it.
                memory.remember(
                    song.uri,
                    outcome.after[song.uri] ?: waiting.stamp,
                    Memory.Failed,
                )
                null
            }
        }
    }

    /**
     * Aligns the text of one song's LRCLIB lyrics and keeps or replaces them (SPEC-pipeline,
     * "Checking LRCLIB's synced lyrics"); null to go on, else why the loop ends. Whatever the
     * answer, the check is over afterwards, except when the loop ends for a reason that is not the
     * song's (a model problem, Cancel, no write access): then it is made next time.
     */
    private suspend fun checkOne(check: CheckSong): LoopEnd? {
        val song = check.song
        val opened =
            try {
                library.openForReading(song)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.i(TAG, "cannot open ${song.displayName} to check it: $e")
                return over(check)
            }
        val aligned = opened.use {
            // A file that changed since LRCLIB's lyrics were written is no longer what was checked.
            if (it.stamp != check.stamp) return over(check)
            try {
                val text = check.lines.joinToString("\n") { line -> line.text }
                aligner.align(it.descriptor.fd, song.mimeType, text, progress(), cancel)
            } catch (e: LyricsException) {
                return checkFailed(check, e)
            }
        }
        val verdict = decide(check.lines, aligned.lines)
        Log.i(TAG, "${song.displayName}: checked (agreement ${aligned.agreement}), $verdict")
        if (verdict !is CheckVerdict.Replace) return over(check)
        return withContext(NonCancellable) { writeReplaced(check, verdict.lines) }
    }

    private suspend fun writeReplaced(check: CheckSong, lines: List<TimedLine>): LoopEnd? {
        val song = check.song
        val self =
            library.write(
                listOf(
                    SongResult(
                        song,
                        check.stamp,
                        syncedLyricsEdit(lines),
                        lrc = formatLrc(lines),
                        lyrics = lines,
                        sources = mapOf(SuggestionItem.LYRICS to "aligned"),
                    ),
                ),
            )
        if (song.uri in self.stored) {
            // The manual mode: the replacement waits as a suggestion; LRCLIB's lyrics stay.
            Log.i(TAG, "${song.displayName}: replacement kept as a suggestion")
            return over(check)
        }
        val outcome = self.outcome
        val written = outcome.results.getValue(song.uri)
        Log.i(TAG, "${song.displayName}: replaced, $written")
        return if (written == WriteResult.REFUSED || written == WriteResult.NO_ROOM) {
            followPutBack(song, check.stamp, outcome)
            LoopEnd.NOT_READY
        } else {
            over(check)
        }
    }

    /**
     * A copy that went back over the file gave it a new stamp: what waits for [song] goes along.
     */
    private fun followPutBack(song: Song, before: FileStamp, outcome: WriteOutcome) {
        outcome.after[song.uri]?.let { memory.follow(song.uri, before, it) }
    }

    /** The check of [check] is over; the loop goes on. */
    private fun over(check: CheckSong): LoopEnd? {
        memory.remember(check.song.uri, check.stamp, Memory.New)
        return null
    }

    private fun checkFailed(check: CheckSong, e: LyricsException): LoopEnd? {
        Log.i(TAG, "${check.song.displayName}: check: ${e.javaClass.simpleName} ${e.message}")
        return when (e) {
            is LyricsException.NoText,
            is LyricsException.LowConfidence,
            is LyricsException.LowAgreement,
            is LyricsException.Audio,
            is LyricsException.TooLong -> over(check)
            is LyricsException.Model -> {
                notice.modelProblem(e.v1)
                LoopEnd.MODEL
            }
            is LyricsException.Cancelled -> LoopEnd.CANCELLED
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
            is LyricsException.Audio,
            is LyricsException.TooLong -> {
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
