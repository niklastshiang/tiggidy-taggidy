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
import ng.tshia.tiggidytaggidy.core.otherVersionFits
import ng.tshia.tiggidytaggidy.core.parseLrc
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.GenreSource
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.Restarts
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
    /**
     * The check that the owner's "Start over" or "Suggest it after all" did not come in while a
     * song's turn went on (review fix F3, SPEC-standings 15); null in tests of the loop alone.
     */
    private val restarts: Restarts? = null,
    /** The texts the owner pasted, timed before everything else (SPEC-own-lyrics 5). */
    private val ownTexts: OwnTexts? = null,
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
                // The owner's own texts come first, also unplugged: he brought them just now
                // (SPEC-own-lyrics 5). They stop at the charge at which a manual loop stops.
                val own = ownTexts?.waiting().orEmpty().filter { it.key !in tried }
                if (ownTexts != null && own.isNotEmpty()) {
                    if (!plugged && isBatteryLow(batteryPercent())) {
                        notice.batteryLow(own.size)
                        return LoopEnd.BATTERY_LOW
                    }
                    val next = own.first()
                    tried += next.key
                    n++
                    notice.aligning(
                        titleFor(next.song),
                        n,
                        n - 1 + own.size,
                        next.song.uri.toString(),
                    )
                    val end = timeOwn(next, ownTexts)
                    RunSignal.emit()
                    if (end != null) return end
                    continue
                }
                if (!plugged) {
                    if (!manual) return LoopEnd.UNPLUGGED
                    if (isBatteryLow(batteryPercent())) {
                        notice.batteryLow(memory.toAlign(includeBacklog(), library::canWrite))
                        return LoopEnd.BATTERY_LOW
                    }
                }
                val aligning = alignWanted()
                // A song without a write grant is no work (SPEC-write-grants, second slice): the
                // alignment costs minutes of battery and could not be written. It keeps its text
                // and its place, is not tried, not counted and does not end the loop; the system
                // is asked afresh each time, so a grant taken meanwhile is seen.
                val waiting =
                    if (aligning) {
                        withGrant(memory.waiting(includeBacklog())) { it.song }
                            .filter { it.song.uri.toString() !in tried }
                    } else {
                        emptyList()
                    }
                val checks =
                    if (aligning) {
                        withGrant(memory.checks(includeBacklog())) { it.song }
                            .filter { it.song.uri.toString() !in tried }
                    } else {
                        emptyList()
                    }
                val kept =
                    if (aligning) {
                        withGrant(memory.aligned(includeBacklog())) { it.song }
                            .filter { it.song.uri.toString() !in tried }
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
                        if (!library.canWrite(candidate.song)) continue
                        if (genre.stillToHear(candidate)) return candidate
                        heard += key
                    }
                    return null
                }
                suspend fun hear(next: SongToHear): LoopEnd? {
                    val toHear =
                        hearList.orEmpty().count {
                            it.song.uri.toString() !in heard && library.canWrite(it.song)
                        }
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
                // Lines aligned earlier, whose write found no grant, need only the write now.
                val early = kept.firstOrNull()
                if (early != null) {
                    tried += early.song.uri.toString()
                    val end =
                        counted(early.song, early.stamp) {
                            withContext(NonCancellable) {
                                writeAligned(early.song, early.stamp, early.lines, null)
                            }
                        }
                    RunSignal.emit()
                    if (end != null) return end
                    continue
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

    /**
     * The [items] whose song the app may write to now, as the system says (SPEC-write-grants,
     * second slice); the others are left out, as no work.
     */
    private fun <T> withGrant(items: List<T>, song: (T) -> Song): List<T> = items.filter {
        library.canWrite(song(it))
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
            // The file is no longer what was heard: the job decides again. No grant at the open:
            // the heard names are remembered, the job writes them when the app may.
            WriteResult.CHANGED,
            WriteResult.GONE,
            WriteResult.REFUSED -> null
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
        // Read before the step touches the song; compared when it is over, whatever came of it.
        val seen = restarts?.seen(song.uri)
        val end =
            try {
                step()
            } catch (e: CancellationException) {
                settle(song, seen)
                memory.endAttempt(song.uri)
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "${song.displayName} threw, left for the next loop: $e", e)
                if (!settle(song, seen)) return null
                memory.attemptFailed(song.uri, stamp)
                return null
            }
        settle(song, seen)
        memory.endAttempt(song.uri)
        return end
    }

    /**
     * Drops what the step remembered when the owner's tap put the song back in the queue while it
     * went on; false then. A check that cannot be made is logged and changes nothing.
     */
    private fun settle(song: Song, seen: Int?): Boolean =
        try {
            restarts?.settle(song.uri, seen) ?: true
        } catch (e: RuntimeException) {
            Log.w(TAG, "${song.displayName}: the check for a restart failed: $e", e)
            true
        }

    /** What a loop remembers of a pasted text it has tried: another text of the song is new. */
    private val OwnTextSong.key: String
        get() = "own:${song.uri}:$text"

    /**
     * Sets the times of the text the owner pasted and writes it (SPEC-own-lyrics 6 to 9), with an
     * attempt counted before it; null to go on, else why the loop ends. Whatever comes of it, the
     * text is kept: it waits on, or the owner is asked about it.
     */
    private suspend fun timeOwn(own: OwnTextSong, texts: OwnTexts): LoopEnd? {
        val name = own.song.displayName
        if (!texts.begin(own)) {
            Log.i(TAG, "$name: the attempts at the owner's text are used up")
            return null
        }
        val end =
            try {
                timeAndWrite(own, texts)
            } catch (e: CancellationException) {
                texts.end(own)
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "$name threw over the owner's text, left for the next loop: $e", e)
                return null
            }
        texts.end(own)
        return end
    }

    private suspend fun timeAndWrite(own: OwnTextSong, texts: OwnTexts): LoopEnd? {
        val song = own.song
        val opened =
            try {
                library.openForReading(song)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.i(TAG, "cannot open ${song.displayName} for the owner's text: $e")
                return null
            }
        val stamp = opened.stamp
        val lines = opened.use {
            // Times he brought along are taken as they are (SPEC-own-lyrics 7).
            parseLrc(own.text)?.lines
                ?: try {
                    aligner
                        .align(it.descriptor.fd, song.mimeType, own.text, progress(), cancel)
                        .lines
                        .map { line -> TimedLine(line.startMs, line.text) }
                } catch (e: LyricsException) {
                    return ownNotTimed(own, texts, e)
                }
        }
        val noRoom = withContext(NonCancellable) { texts.write(own, stamp, lines) }
        return if (noRoom) LoopEnd.NOT_READY else null
    }

    private fun ownNotTimed(own: OwnTextSong, texts: OwnTexts, e: LyricsException): LoopEnd? {
        Log.i(TAG, "${own.song.displayName}: the owner's text: ${e.javaClass.simpleName}")
        when (e) {
            is LyricsException.LowConfidence,
            is LyricsException.LowAgreement -> texts.settle(own, OwnTextState.MISFIT)
            is LyricsException.NoText,
            is LyricsException.TooLong,
            is LyricsException.Audio -> texts.settle(own, OwnTextState.CANNOT)
            is LyricsException.Model -> {
                notice.modelProblem(e.v1)
                return LoopEnd.MODEL
            }
            is LyricsException.Cancelled -> return LoopEnd.CANCELLED
        }
        return null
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
        // Another version's text must fit better than the song's own (SPEC-lyrics-wider-search 5).
        if (waiting.other && !otherVersionFits(aligned.agreement)) {
            Log.i(TAG, "${song.displayName}: another version's text, ${aligned.agreement}: no fit")
            return nothingFound(waiting)
        }
        val lines = aligned.lines.map { TimedLine(it.startMs, it.text) }
        if (isOwners(song)) return null
        // The grant may have gone while the model worked (minutes): the write would be refused,
        // so the lines are kept as they are and nothing is aligned twice.
        if (!library.canWrite(song)) return keep(song, waiting.stamp, lines)
        // A loop that is stopped meanwhile ends after the write and what is remembered of it.
        return withContext(NonCancellable) {
            writeAligned(song, waiting.stamp, lines, aligned.agreement)
        }
    }

    /**
     * Whether the owner pasted a text of his own while the model worked on [song]: then nothing of
     * the app's is written or remembered, and his text is next (SPEC-own-lyrics 4).
     */
    private fun isOwners(song: Song): Boolean {
        val his = ownTexts?.has(song) ?: false
        if (his) Log.i(TAG, "${song.displayName}: the owner brought his own text meanwhile")
        return his
    }

    /**
     * Keeps [lines], aligned for [song] as the file is ([stamp]), for the day the app may write to
     * it (SPEC-write-grants, second slice): in the song's row of `pipeline`'s memory, as an
     * `aligned` outcome that keeps the song's place. The loop goes on; a song without a grant ends
     * nothing. A file that changed meanwhile keeps nothing: the lines are for the old file.
     */
    private fun keep(song: Song, stamp: FileStamp, lines: List<TimedLine>): LoopEnd? {
        val kept = memory.keepAligned(song.uri, stamp, lines)
        Log.i(
            TAG,
            "${song.displayName}: aligned, no write grant: " +
                if (kept) "the lines are kept for the write" else "the file changed, nothing kept",
        )
        return null
    }

    /**
     * Writes aligned [lines] of [song] ([agreement] is only logged: null for lines kept from an
     * earlier alignment) and says what the loop does next.
     */
    private suspend fun writeAligned(
        song: Song,
        stamp: FileStamp,
        lines: List<TimedLine>,
        agreement: Float?,
    ): LoopEnd? {
        val self =
            library.write(
                listOf(
                    SongResult(
                        song,
                        stamp,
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
            memory.remember(song.uri, stamp, Memory.New)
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
                memory.remember(song.uri, stamp, Memory.New)
                null
            }
            // No grant at the open (nothing was copied or written): the song's turn comes when
            // the app has taken the grant; the loop goes on with the songs that have one.
            WriteResult.REFUSED -> keep(song, stamp, lines)
            // No room for the safety copy: the next songs would fare no better. The song stays
            // waiting, with its text, for a later loop.
            WriteResult.NO_ROOM -> {
                followPutBack(song, stamp, outcome)
                LoopEnd.NOT_READY
            }
            WriteResult.FAILED,
            WriteResult.UNSUPPORTED -> {
                // Under the stamp the file has now: the copy that went back changed it.
                memory.remember(song.uri, outcome.after[song.uri] ?: stamp, Memory.Failed)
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
        if (isOwners(song)) return null
        if (verdict !is CheckVerdict.Replace) return over(check)
        // As after an alignment: a grant that went meanwhile keeps the replacement for the write.
        if (!library.canWrite(song)) return keep(song, check.stamp, verdict.lines)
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
        return when (written) {
            // No grant at the open: the replacement is kept, the check is not over (see [keep]).
            WriteResult.REFUSED -> keep(song, check.stamp, lines)
            WriteResult.NO_ROOM -> {
                followPutBack(song, check.stamp, outcome)
                LoopEnd.NOT_READY
            }
            else -> over(check)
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

    /**
     * The text that waited is not what the song sings: nothing was found. Another version's text
     * counts on from the misses before it, or it would be found and aligned again every week.
     */
    private fun nothingFound(waiting: WaitingSong): LoopEnd? {
        if (isOwners(waiting.song)) return null
        val misses = if (waiting.other) waiting.misses + 1u else 1u
        memory.remember(waiting.song.uri, waiting.stamp, Memory.NoLyrics(misses, today()))
        return null
    }

    private fun failed(waiting: WaitingSong, e: LyricsException): LoopEnd? {
        Log.i(TAG, "${waiting.song.displayName}: ${e.javaClass.simpleName} ${e.message}")
        return when (e) {
            is LyricsException.NoText,
            is LyricsException.LowConfidence,
            is LyricsException.LowAgreement -> nothingFound(waiting)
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

            // Which cores the song runs on, and each session opened again (the core has no logger).
            override fun note(text: String) {
                Log.i(TAG, text)
            }
        }

    private companion object {
        const val TAG = "TiggidyPipeline"
    }
}
