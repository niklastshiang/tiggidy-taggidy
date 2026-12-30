package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import android.util.Log
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.SongFacts
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.Step
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.cleanUp
import ng.tshia.tiggidytaggidy.core.cleanUpText
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.core.instrumentalLrc
import ng.tshia.tiggidytaggidy.core.lyricsDone
import ng.tshia.tiggidytaggidy.core.nextStep
import ng.tshia.tiggidytaggidy.core.parseLrc
import ng.tshia.tiggidytaggidy.core.readTags
import ng.tshia.tiggidytaggidy.library.CoverNotes
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.SongSink
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.library.songEdit
import ng.tshia.tiggidytaggidy.lyrics.LookupResult

/** A lookup at LRCLIB; `LrclibClient::lookup` in the app, a fake in tests. */
fun interface Lookup {
    /** Looks one song up by its tags and length. */
    fun lookup(
        title: String?,
        artist: String?,
        album: String?,
        durationMs: Long,
        albumArtist: String?,
    ): LookupResult
}

/**
 * `pipeline` in the job (SPEC-pipeline): reads a song's tags, asks LRCLIB at most once (one lookup,
 * which may be up to five requests, SPEC-lyrics-artist-fallback and SPEC-lyrics-wider-search), and
 * writes synced lyrics or the instrumental marker at once. A song that needs alignment is
 * remembered as waiting and handed back as skipped, so it does not stop the run; the foreground
 * service aligns it. With the setting on, LRCLIB's synced lyrics, once written, are also remembered
 * for a check on the phone ([PipelineMemory.rememberCheck]); the service makes it. The `.lrc` next
 * to a song is not read: other apps' files are invisible to the app (library-9), and its own exist
 * only next to tags it wrote. What a single song throws is caught for that song, and an attempt is
 * counted in the memory before the step that can fail (SPEC-pipeline, "One song never stops the
 * others"). After the lyrics step (before it for a song without a title or an artist, which is then
 * looked up as what it was recognised as), [extras] (`identify`, `cover` and `tempo`) add the basic
 * tags, the cover and the BPM; what a run found for a song is one write (SPEC-cover rule 8). Before
 * any of that, [cleaning] takes the junk from the title and the artist (SPEC-names 5): the lookups
 * are asked with the clean name, which goes into the same write. The write is made through
 * [library]'s gate: in the manual mode (SPEC-suggestions 5) what it would write is kept as
 * suggestions. A service that does not answer (LRCLIB, MusicBrainz, AcoustID, the Cover Art
 * Archive) costs the song only what depends on it: the rest is written, the missing part stays due
 * and nothing is remembered as not found, and the song is skipped, not stopped on (SPEC-pipeline,
 * "A service that does not answer").
 */
class Pipeline(
    private val library: SelfLibrary,
    private val lrclib: Lookup,
    private val memory: PipelineMemory,
    private val readTags: (fd: Int) -> SongTags = ::readTags,
    private val today: () -> Long = { LocalDate.now().toEpochDay() },
    private val decide: (SongFacts) -> Step = ::nextStep,
    private val lyricsWanted: () -> Boolean = { true },
    private val checkWanted: () -> Boolean = { false },
    /** What `identify`, `cover` and `tempo` add to the song's write; null: lyrics only. */
    private val extras: SongExtras? = null,
    /** The cleaning of title and artist (SPEC-names 1 to 5); null: names stay as they are. */
    private val cleaning: NameCleaning? = null,
    /**
     * Whether an item counts as there: it waits as a suggestion or was declined (SPEC-suggestions
     * 5). Such a name is not cleaned again and such lyrics are not looked up again.
     */
    private val there: ItemsThere = NOTHING_THERE,
    /**
     * Whether the song's lyrics are the owner's own: the app brings no others (SPEC-own-lyrics).
     */
    private val ownText: (Uri) -> Boolean = { false },
    /** The songs whose lyrics wait for a service that did not answer, for the job's follow-up. */
    internal val lyricsLater: LyricsLater = LyricsLater(),
    /** Is told which step the song is at (SPEC-studio-view 3). */
    private val atWork: SongAtWork = SongAtWork(),
) : SongSink {

    override suspend fun process(song: Song): SinkResult {
        // Lyrics dropped from the bar: no lookup, the memory stays (SPEC-pipeline "For app-shell");
        // the basic tags and the cover are still worked on, when they are on the bar.
        if (!lyricsWanted() && extras?.wanted() != true && cleaning?.wanted() != true) {
            return SinkResult.SKIPPED
        }
        // No write grant: the song is not looked up, heard or aligned; it waits until the app was
        // opened and took the grant (SPEC-write-grants 3). A question to the system, no request.
        if (!library.canWrite(song)) {
            Log.i(TAG, "${song.displayName}: no write grant, waits for the app to be opened")
            return SinkResult.WAITS
        }
        val opened = open(song) ?: return SinkResult.SKIPPED
        // Noted again below when this pass has no answer either.
        lyricsLater.remove(song.uri)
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
        val read =
            when (val read = read(song, opened)) {
                is ReadOutcome.Read -> read
                is ReadOutcome.Stop -> return read.result
            }
        val (tags, stamp, _, pending) = read
        val names = read.names
        // What was not found under the old name is asked again with the new one (SPEC-names 10).
        val remembered =
            if (names != null && read.memory is Memory.NoLyrics) Memory.New else read.memory
        // Lyrics, then `Identifier`, then `Coverer` (SPEC-identify "pipeline"); without a title or
        // an artist LRCLIB cannot be asked, so the song is recognised first (pipeline-21).
        val recogniseFirst = !tags.canAsk()
        val early = if (recogniseFirst) pending.findNow(song) else null
        val known = (early as? ExtrasFound.Write)?.basic?.let { tags.filledWith(it) } ?: tags
        val identifyLater = early?.dueLater
        val lookedUp =
            if (
                lyricsWanted() &&
                    (ownText(song.uri) || there(song.uri, stamp, SuggestionItem.LYRICS))
            ) {
                // The owner's own text, kept as a suggestion or declined: nothing is looked up,
                // nothing is aligned.
                LyricsPart(SinkResult.DONE)
            } else if (
                lyricsWanted() && recogniseFirst && !known.canAsk() && identifyLater != null
            ) {
                // Recognition has no answer yet, so LRCLIB cannot be asked for want of a title and
                // an artist: nothing is looked up and nothing is remembered as not found; the
                // lyrics are asked for in a later run, once the song is recognised.
                LyricsPart(SinkResult.SKIPPED, later = identifyLater)
            } else if (lyricsWanted()) {
                // Nothing was found only because LRCLIB could not be asked: that is over now.
                val asksFirst = recogniseFirst && known.canAsk() && remembered is Memory.NoLyrics
                lyricsPart(song, known, stamp, if (asksFirst) Memory.New else remembered)
            } else {
                LyricsPart(SinkResult.SKIPPED)
            }
        val found = early ?: pending.findNow(song)
        // He may have pasted his text while LRCLIB or the services above were asked: then LRCLIB's
        // answer is not written. The look at it is the last thing before the write.
        val lyrics =
            if (lookedUp.lines != null && ownText(song.uri)) LyricsPart(SinkResult.DONE)
            else lookedUp
        val write = found as? ExtrasFound.Write
        // What a service did not answer for stays due and costs the song nothing else: what the
        // others found is written now (SPEC-pipeline, "A service that does not answer").
        val later = lyrics.later ?: found.dueLater
        // The song ends skipped and nothing is remembered, so the job's follow-up for the charger
        // is told by this (no network at all is the queue's matter: the song is not ready).
        lyrics.later
            ?.takeUnless {
                it.endsWith(ServiceBreaker.NO_CONNECTION) || ServiceBreaker.isNetworkWait(it)
            }
            ?.let { lyricsLater.add(song.uri) }
        // A request that waits for a network keeps the song waiting for it, whatever else was found
        // and written (SPEC-work-offline 3).
        val waits =
            ServiceBreaker.isNetworkWait(lyrics.later) ||
                ServiceBreaker.isNetworkWait(found.dueLater)
        if (lyrics.lines == null && write == null && names == null) {
            // No network at all is no failure of a service: the song is not ready, as before, and
            // the run ends as it did (LibraryRun).
            return when {
                waits -> SinkResult.WAITS_FOR_NETWORK
                later == null -> lyrics.result
                later.endsWith(ServiceBreaker.NO_CONNECTION) -> SinkResult.NOT_READY
                else -> SinkResult.SKIPPED
            }
        }
        val written = write(song, stamp, lyrics, write, names)
        val ended = written == SinkResult.DONE || written == SinkResult.SKIPPED
        return if (waits && ended) SinkResult.WAITS_FOR_NETWORK else written
    }

    /** What the extras find for [song]; nothing when none of their items is to be filled. */
    private fun PendingExtras?.findNow(song: Song): ExtrasFound {
        val found = this?.find() ?: ExtrasFound.Nothing
        found.dueLater?.let { reason ->
            Log.i(TAG, "${song.displayName}: due in a later run, no answer from $reason")
        }
        return found
    }

    /** Whether LRCLIB can be asked with these tags. */
    private fun SongTags.canAsk() = !title.isNullOrBlank() && !artist.isNullOrBlank()

    /** The tags as the file has them once [basic], which names only empty fields, is written. */
    private fun SongTags.filledWith(basic: BasicTags) =
        copy(
            title = basic.title ?: title,
            artist = basic.artist ?: artist,
            album = basic.album ?: album,
        )

    /**
     * What the lyrics step comes to for [song]: lines to write, or a result without a write (its
     * memory already kept). When LRCLIB gave no answer now, the part is [LyricsPart.later] and
     * nothing is remembered: the lookup is made again in a later run.
     */
    private fun lyricsPart(
        song: Song,
        tags: SongTags,
        stamp: FileStamp,
        remembered: Memory,
    ): LyricsPart {
        var facts = factsOf(tags, remembered)
        var step = decide(facts)
        if (step is Step.Lookup) {
            atWork.begin(WorkStep.LYRICS)
            facts =
                when (
                    val answer =
                        lrclib.lookup(
                            tags.title,
                            tags.artist,
                            tags.album,
                            tags.durationMs.toLong(),
                            tags.albumArtist,
                        )
                ) {
                    is LookupResult.Answer -> {
                        memory.resetFurtherFailures(song.uri, stamp)
                        facts.copy(lookup = cleaned(answer.found, tags))
                    }
                    LookupResult.NoQuery -> facts.copy(canAsk = false)
                    is LookupResult.TryLater -> {
                        val kept = keptAfterFurtherFailures(song, stamp, answer)
                        if (kept == null) {
                            Log.i(
                                TAG,
                                "${song.displayName}: lyrics due in a later run, ${answer.reason}",
                            )
                            atWork.end(WorkStep.LYRICS, StepState.of(found = false, answer.reason))
                            return LyricsPart(SinkResult.SKIPPED, later = answer.reason)
                        }
                        facts.copy(lookup = cleaned(kept, tags))
                    }
                }
            step = decide(facts)
            val found =
                step is Step.Write ||
                    step is Step.WriteInstrumental ||
                    step is Step.Align ||
                    step is Step.AlignOther
            atWork.end(WorkStep.LYRICS, StepState.of(found, later = null))
        }
        return carryOut(song, stamp, remembered, step)
    }

    /**
     * What the whole artist tag found, when a further request failed on [MAX_FURTHER_DAYS] days,
     * this one the last (SPEC-lyrics-artist-fallback 9): then it stands in the place of the
     * failure. Null: the lookup is "try later" as before (the failure was not of a further request,
     * a failure is counted for today already, or the count is not there yet). A failure of a
     * further request is counted once a day.
     */
    private fun keptAfterFurtherFailures(
        song: Song,
        stamp: FileStamp,
        answer: LookupResult.TryLater,
    ): Found? {
        val whole = answer.whole ?: return null
        val earlier = memory.countFurtherFailure(song.uri, stamp, today()) ?: return null
        if (earlier + 1 < MAX_FURTHER_DAYS) return null
        Log.i(
            TAG,
            "${song.displayName}: a further request failed on ${earlier + 1} days, ${answer.reason}",
        )
        return whole
    }

    /**
     * What LRCLIB gave without credits and adverts (SPEC-lyrics-cleanup 8): before it is written,
     * or kept for its alignment. The song's own text is cleaned only when the owner asks for it
     * (9).
     */
    private fun cleaned(found: Found, tags: SongTags): Found {
        val title = tags.title.orEmpty()
        val artist = tags.artist.orEmpty()
        return when (found) {
            is Found.Synced -> Found.Synced(cleanUp(found.lines, title, artist).lines)
            is Found.Plain -> Found.Plain(cleanUpText(found.text, title, artist).text)
            is Found.OtherVersion -> Found.OtherVersion(cleanUpText(found.text, title, artist).text)
            Found.Instrumental,
            Found.NotFound -> found
        }
    }

    /**
     * The lyrics step's part of a song's write: [lines] and the `.lrc` [lrc] to write ([checkable]:
     * LRCLIB's, for a check on the phone), or none and the [result] that stands without a write.
     */
    private class LyricsPart(
        val result: SinkResult,
        val lines: List<TimedLine>? = null,
        val lrc: String? = null,
        val checkable: Boolean = false,
        /** Why the lyrics are still due although they were not found: LRCLIB did not answer. */
        val later: String? = null,
    )

    /** What reading a song before deciding came to. */
    private sealed interface ReadOutcome {
        /**
         * The tags (with the [names] the run's write gives the song in the place of its own, null:
         * none), the stamp and the memory of the song, and what the extras read of it.
         */
        data class Read(
            val tags: SongTags,
            val stamp: FileStamp,
            val memory: Memory,
            val pending: PendingExtras?,
            val names: NewNames? = null,
        ) : ReadOutcome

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
            // Failed or taken back (the same memory): left alone, but its file is still checked for
            // damage and fake quality, which only reads (SPEC-quality-check 8).
            extras?.checkOnly(song, it.stamp, it.descriptor.fd)
            return ReadOutcome.Stop(SinkResult.SKIPPED)
        }
        if (!memory.beginAttempt(song.uri, it.stamp)) {
            Log.i(TAG, "attempts used up, left alone until it changes: ${song.displayName}")
            return ReadOutcome.Stop(SinkResult.SKIPPED)
        }
        try {
            val own = readTags(it.descriptor.fd)
            // Cleaned before anything is looked up, so that it is asked with the clean name
            // (SPEC-names 5).
            val names =
                cleaning
                    ?.takeUnless { _ -> there(song.uri, it.stamp, SuggestionItem.NAME) }
                    ?.of(own.title, own.artist)
            val tags =
                own.copy(title = names?.title ?: own.title, artist = names?.artist ?: own.artist)
            if (asksForLyrics(song, it.stamp, tags, remembered)) atWork.plan(WorkStep.LYRICS)
            val pending = extras?.read(song, it.stamp, it.descriptor.fd, names)
            ReadOutcome.Read(tags, it.stamp, remembered, pending, names)
        } catch (e: TagsException) {
            if (e is TagsException.Io) throw e
            Log.i(TAG, "unreadable, left alone until it changes: ${song.displayName}: $e")
            memory.remember(song.uri, it.stamp, Memory.Failed)
            ReadOutcome.Stop(SinkResult.SKIPPED)
        }
    }

    /** Whether the lyrics step will ask LRCLIB, as far as the tags say it before anything else. */
    private fun asksForLyrics(song: Song, stamp: FileStamp, tags: SongTags, memory: Memory) =
        lyricsWanted() &&
            !ownText(song.uri) &&
            !there(song.uri, stamp, SuggestionItem.LYRICS) &&
            decide(factsOf(tags, memory)) is Step.Lookup

    private fun factsOf(tags: SongTags, remembered: Memory) =
        SongFacts(
            done = lyricsDone(tags.lyrics, null),
            ownPlain = tags.lyrics.plain,
            canAsk = tags.canAsk(),
            lookup = null,
            memory = remembered,
            today = today(),
        )

    private fun carryOut(
        song: Song,
        stamp: FileStamp,
        remembered: Memory,
        step: Step,
    ): LyricsPart =
        when (step) {
            Step.AlreadyDone -> {
                // A check waiting for the service stays; everything else is over.
                memory.settle(song.uri, stamp)
                LyricsPart(SinkResult.DONE)
            }
            is Step.Write ->
                LyricsPart(SinkResult.DONE, step.lines, formatLrc(step.lines), checkable = true)
            Step.WriteInstrumental -> {
                val text = instrumentalLrc()
                LyricsPart(SinkResult.DONE, checkNotNull(parseLrc(text)).lines, text)
            }
            is Step.Align -> {
                memory.remember(song.uri, stamp, Memory.Waiting(step.text))
                LyricsPart(SinkResult.SKIPPED)
            }
            is Step.AlignOther -> {
                val misses =
                    when (remembered) {
                        is Memory.NoLyrics -> remembered.misses
                        is Memory.WaitingOther -> remembered.misses
                        else -> 0u
                    }
                memory.remember(song.uri, stamp, Memory.WaitingOther(step.text, misses))
                LyricsPart(SinkResult.SKIPPED)
            }
            is Step.NothingFound -> {
                val misses = (remembered as? Memory.NoLyrics)?.misses ?: 0u
                memory.remember(song.uri, stamp, Memory.NoLyrics(misses + 1u, today()))
                LyricsPart(SinkResult.SKIPPED)
            }
            is Step.Skip -> {
                Log.i(TAG, "${song.displayName}: ${step.reason}")
                LyricsPart(SinkResult.SKIPPED)
            }
            // nextStep never asks for a second lookup; should it, the song waits for the next run.
            Step.Lookup -> LyricsPart(SinkResult.SKIPPED)
        }

    /**
     * The song's one write (SPEC-cover rule 8): the [lyrics]' lines, what the extras found
     * ([found]) and the cleaned [names]. Written, the memories go along with the file: the lyrics
     * memory is done with when lines were written, else it follows the stamp; the extras learn the
     * new stamp. A run that is stopped meanwhile ends after that: a write nobody remembers reads as
     * a change from outside.
     */
    private suspend fun write(
        song: Song,
        stamp: FileStamp,
        lyrics: LyricsPart,
        found: ExtrasFound.Write?,
        names: NewNames?,
    ): SinkResult = withContext(NonCancellable) { writeToItsEnd(song, stamp, lyrics, found, names) }

    private suspend fun writeToItsEnd(
        song: Song,
        stamp: FileStamp,
        lyrics: LyricsPart,
        found: ExtrasFound.Write?,
        names: NewNames?,
    ): SinkResult {
        val lines = lyrics.lines
        atWork.begin(WorkStep.SAVE)
        val self =
            library.write(
                listOf(
                    SongResult(
                        song,
                        stamp,
                        songEdit(
                            lines,
                            found?.basic,
                            found?.cover,
                            bpm = found?.bpm,
                            names = names,
                            genres = found?.genres,
                            moods = found?.moods,
                            trackGain = found?.trackGain,
                        ),
                        lrc = lyrics.lrc,
                        lyrics = lines,
                        basic = found?.basic,
                        cover = found?.cover,
                        bpm = found?.bpm,
                        names = names,
                        genres = found?.genres,
                        moods = found?.moods,
                        trackGain = found?.trackGain,
                        sources = sourcesOf(lines != null, lyrics.checkable, found, names),
                        coverNotes =
                            found
                                ?.takeIf { it.cover != null }
                                ?.let {
                                    CoverNotes(it.replaced, it.standIn, it.album)
                                },
                    ),
                ),
            )
        if (song.uri in self.stored) {
            // The manual mode: nothing was written, the plan waits as suggestions. What a write
            // would have remembered (the new stamp, the lyrics done) is not true of the file.
            Log.i(TAG, "${song.displayName}: kept as suggestions")
            atWork.file(Outcome.SUGGESTED)
            return if (lines != null) SinkResult.DONE else lyrics.result
        }
        val outcome = self.outcome
        val written = outcome.results.getValue(song.uri)
        Log.i(TAG, "${song.displayName}: $written, lrc ${outcome.lrc[song.uri]}")
        if (written != WriteResult.WRITTEN) {
            // The copy went back over the file: a new stamp, and the app's own doing.
            outcome.after[song.uri]?.let { after ->
                memory.follow(song.uri, stamp, after)
                extras?.written(song, stamp, after, null)
            }
        }
        return when (written) {
            WriteResult.WRITTEN -> {
                atWork.file(Outcome.WRITTEN)
                val after = outcome.after[song.uri]
                if (lines != null) {
                    memory.remember(song.uri, stamp, Memory.New)
                    if (lyrics.checkable && checkWanted()) rememberCheck(song, lines)
                } else if (after != null) {
                    memory.follow(song.uri, stamp, after)
                }
                extras?.written(song, stamp, after, found)
                if (lines != null) SinkResult.DONE else lyrics.result
            }
            WriteResult.CHANGED,
            WriteResult.GONE,
            // No room for the safety copy: nothing is remembered, a later run tries again.
            WriteResult.NO_ROOM -> SinkResult.SKIPPED
            // No grant at the open (the grant went between the check and the write): no copy was
            // made, the song waits and the run goes on (SPEC-write-grants 3).
            WriteResult.REFUSED -> SinkResult.WAITS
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

    /** Where each item of the write comes from, for the suggestion kept in its place. */
    private fun sourcesOf(
        lyrics: Boolean,
        checkable: Boolean,
        found: ExtrasFound.Write?,
        names: NewNames?,
    ): Map<SuggestionItem, String> = buildMap {
        // The instrumental marker is the app's own text, not LRCLIB's: "Accept" never queues it for
        // the check of LRCLIB's lyrics (the same decision as [LyricsPart.checkable]).
        if (lyrics) put(SuggestionItem.LYRICS, if (checkable) "lrclib" else "instrumental")
        if (names != null) {
            put(SuggestionItem.NAME, "cleaning")
        } else if (found?.basic?.title != null || found?.basic?.artist != null) {
            put(SuggestionItem.NAME, "musicbrainz")
        }
        for (item in FROM_THE_RELEASE) put(item, "musicbrainz")
        if (found?.cover != null) put(SuggestionItem.COVER, found.coverOrigin.source)
        if (found?.bpm != null) put(SuggestionItem.BPM, "measured")
        if (found?.trackGain != null) put(SuggestionItem.LOUDNESS, "measured")
        if (found?.genres != null) put(SuggestionItem.GENRE, "musicbrainz")
        if (found?.moods != null) put(SuggestionItem.MOOD, "heard")
    }

    private companion object {
        const val TAG = "TiggidyPipeline"

        /** The items that come from the release `identify` found. */
        val FROM_THE_RELEASE =
            listOf(
                SuggestionItem.ALBUM,
                SuggestionItem.YEAR,
                SuggestionItem.TRACK,
                SuggestionItem.ALBUM_ARTIST,
                SuggestionItem.DISC,
            )

        /**
         * Days with a failed further request, the last one included, after which the whole tag
         * stands.
         */
        const val MAX_FURTHER_DAYS = 3
    }
}
