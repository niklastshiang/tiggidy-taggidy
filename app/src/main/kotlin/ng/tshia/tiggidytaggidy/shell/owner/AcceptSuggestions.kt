package ng.tshia.tiggidytaggidy.shell.owner

import android.net.Uri
import android.util.Log
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.instrumentalLrc
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.DeclinedLine
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.LrcResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.library.songEdit
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.PlannedWrite
import ng.tshia.tiggidytaggidy.pipeline.SongExtras
import ng.tshia.tiggidytaggidy.pipeline.SuggestionPlans
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong

/** What became of the owner's tap on "Accept" for one song (SPEC-suggestions 8, 12, 13). */
sealed interface Accepted {
    /**
     * The ticked suggestions [written] are in the file, with one undo step (and with them what the
     * owner changed in the same visit, [own]). [declined] are the unticked ones the owner touched,
     * now noes; [waiting] are those that stay as suggestions: a difference nobody touched, a row
     * that was not on the card. [lrc] says what became of the .lrc when lyrics were written (null:
     * none was attempted).
     */
    data class Written(
        val written: Set<SuggestionItem>,
        val declined: Set<SuggestionItem>,
        val waiting: Set<SuggestionItem>,
        val lrc: LrcResult?,
        val own: List<ChangedPart> = emptyList(),
    ) : Accepted

    /**
     * The core does not write the tags of this kind of file: only the ticked lyrics were accepted,
     * as an .lrc ([lrc]: placed, with an undo step of its own). Every other ticked item [waiting]
     * is still a suggestion, as is whatever else waits; [declined] are the unticked ones the owner
     * touched. [ownNotWritten] are the owner's changes of the same visit that could not be written
     * either.
     */
    data class LrcOnly(
        val lrc: LrcResult,
        val declined: Set<SuggestionItem>,
        val waiting: Set<SuggestionItem>,
        val ownNotWritten: List<ChangedPart> = emptyList(),
    ) : Accepted

    /**
     * "Decline all" (library-31): every line the owner saw is now a no ([declined]); nothing was
     * written, no undo step was made. [waiting] are the rows that were not on the card and stay.
     */
    data class AllDeclined(
        val declined: Set<SuggestionItem>,
        val waiting: Set<SuggestionItem>,
    ) : Accepted

    /** No suggestion of the song waits at the stamp given: nothing was done. */
    data object NothingWaiting : Accepted

    /** None of the suggestions is ticked: nothing was written, nothing declined. */
    data object NothingTicked : Accepted

    /**
     * What waits is not what the card showed (a row was replaced, or is gone): nothing was written,
     * nothing declined; the card must be read again.
     */
    data object CardChanged : Accepted

    /** The picture the owner chose cannot be had: nothing was written. */
    data object OwnersPictureMissing : Accepted

    /**
     * The stamp the view holds is not the file's, because the app's own write moved the suggestions
     * on (or is about to): nothing was written and nothing dropped; the view reads the song again
     * and finds them at the stamp the file has.
     */
    data object Behind : Accepted

    /**
     * Another program, or the user, changed the file since the suggestions were found: nothing was
     * written, the suggestions of the stamp the view held are gone, the song is new to the app.
     */
    data object Changed : Accepted

    /** The file is gone (or cannot be opened for the moment): nothing was written or dropped. */
    data object Gone : Accepted

    /** Write access was not granted: nothing was written, the suggestions wait, untouched. */
    data object Refused : Accepted

    /** The job, the service or an undo is writing the song now: nothing was done, tap again. */
    data object Busy : Accepted

    /** No room for the copy and the undo step (or the step could not be kept): nothing written. */
    data object NoRoom : Accepted

    /** The edit failed or its check did not pass: the file is as it was, the suggestions wait. */
    data object Failed : Accepted

    /**
     * The write ended with an error and the database does not show it kept: whether the file is as
     * it was is not known here (the repair at the next start settles it). Nothing was reported as
     * written or as untouched; the card must be read again.
     */
    data object Unclear : Accepted

    /** The kind of file is not written and there is no lyrics to place: nothing was done. */
    data object Unsupported : Accepted
}

/**
 * What the owner's card showed when he tapped: per item the [keys] of the rows it showed
 * ([AcceptSuggestions.keyOf]), the items [ticked] and the items he [touched] (changed the default
 * tick of), and what he changed in the same visit ([own]). A row that is not in [keys] was not
 * shown and is left alone.
 */
class Saw(
    val keys: Map<SuggestionItem, String>,
    val ticked: Set<SuggestionItem>,
    val touched: Set<SuggestionItem> = emptySet(),
    val own: OwnersChoice? = null,
    /** A suggestion that differs from what the file says is never taken (SPEC-suggestions 10). */
    val withoutDiffers: Boolean = false,
)

/** What an accept comes to before anything is written. */
internal sealed interface Preparation {
    /** The write to make, and what it brings with it. */
    class Ready(
        val result: SongResult,
        val planned: PlannedWrite,
        /** The suggestions the write takes. */
        val taken: List<Suggestion>,
        /** The unticked rows the owner touched, which become noes with the step. */
        val noed: List<Suggestion>,
        val written: Set<SuggestionItem>,
        val declined: Set<SuggestionItem>,
        val waiting: Set<SuggestionItem>,
        /** What waits if only the .lrc is written. */
        val waitingLrcOnly: Set<SuggestionItem>,
        /** Where the lyrics come from (the source of their suggestion), when they are written. */
        val lyricsSource: String?,
        val own: OwnersChoice?,
        val ownCover: ByteArray?,
        val ownParts: List<ChangedPart>,
        /** Whether the cover the song has is to be kept before the owner's picture goes in. */
        val keepCoverBefore: Boolean,
        /** Set when the step's transaction found fewer rows than were taken. */
        val short: AtomicBoolean,
    ) : Preparation

    /** Nothing to write: [accepted] says why. */
    class Over(val accepted: Accepted) : Preparation
}

/**
 * "Accept" for one song (SPEC-suggestions 8 and 11 to 13, library-30): the ticked suggestions are
 * put together into one [SongResult], with what the owner changed in the same visit, and written
 * the way of every write of the owner: through the library, with its copy, its check, one undo
 * step, the .lrc, and then the memories and the index. It is the owner's tap, so it does not go
 * through the gate and works in both modes.
 *
 * **The tap is tied to what the owner saw** ([Saw]). A row that was not on the card is left alone;
 * a row whose value is another than shown, or a shown row that is gone, makes the whole tap
 * [Accepted.CardChanged] with nothing written. The rows are compared before the claim and again
 * inside it, by the transaction that consumes them (it deletes a row only when it is still the very
 * row that was read, and gives up when it consumed fewer than it took).
 *
 * **Order, so that no death loses or doubles anything.** The suggestions the write consumes and the
 * noes it gives are made in the very transaction that stores the write's undo step
 * ([SongResult.alongsideStep], for an .lrc alone [SongResult.alongsideLrcOnly]): they are true if
 * and only if the step is kept. A death before that leaves the edit without its step, which the
 * repair at the next start puts back, and every suggestion waits; a death after it leaves the edit,
 * its step and the suggestions already consumed. What comes after the write is the job's own
 * bookkeeping after its write: a death there loses only what a later run finds again.
 */
class AcceptSuggestions(
    /** The owner's library: the real [ng.tshia.tiggidytaggidy.library.MediaLibrary], not a gate. */
    private val library: Library,
    private val suggestions: Suggestions,
    /** The index row of a song: what the file says (for a no) and which kind of file it is. */
    private val indexed: (Uri) -> IndexedSong?,
    private val memory: PipelineMemory,
    private val extras: SongExtras,
    /** Whether LRCLIB's lyrics are checked on the phone afterwards (the setting). */
    private val checkWanted: () -> Boolean,
    /** The song has a new name in the file with this stamp (SPEC-names 10). */
    private val newName: (Song, FileStamp) -> Unit,
    /** Reads the song into the index again, and tells the screens. */
    private val reindex: suspend (Song) -> Unit,
    /** Whether a write or an undo of the song is going on in this process. */
    private val busy: (Uri) -> Boolean,
    /** Runs a block while no write of the song can begin; false when one is going on. */
    private val held: (Uri, () -> Unit) -> Boolean,
    /** Whether a follow of the song's rows waits (the index showed a write of the app late). */
    private val followPending: (Uri) -> Boolean,
    /** Moves the memories of a song to the stamp after a copy went back ([memoriesFollow]). */
    private val follow: (Uri, FileStamp, FileStamp) -> Unit,
    /** The owner's own write, for what he changed in the same visit; null: none is taken. */
    private val owners: OwnersWrite? = null,
    /** Where the file and database work runs. */
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /**
     * Settles the pending follows of a song (the guard's settling, which never writes to the file);
     * called while the song is held. The default does nothing.
     */
    private val settle: (Uri) -> Unit = {},
) {
    /**
     * The key of [row] as the card shows it: the suggested value, for a cover the SHA-256 of its
     * picture (not the name of its file); null for a cover whose picture is gone.
     */
    fun keyOf(row: Suggestion): String? =
        if (row.item == SuggestionItem.COVER) suggestions.cover(row)?.let(::sha256) else row.after

    /** What a card that shows [rows] saw, with the ticks the rows have unless [ticked] is given. */
    fun sawOf(
        rows: List<Suggestion>,
        ticked: Set<SuggestionItem>? = null,
        touched: Set<SuggestionItem> = emptySet(),
        own: OwnersChoice? = null,
    ): Saw {
        val keys = rows.mapNotNull { row -> keyOf(row)?.let { row.item to it } }.toMap()
        val on = (ticked ?: rows.filter { it.ticked }.map { it.item }.toSet()).intersect(keys.keys)
        return Saw(keys, on, touched.intersect(keys.keys), own)
    }

    /**
     * Writes what the owner ticked on the card [saw] of [song] (the file's stamp as the view holds
     * it, which may be behind and is compared with the file's own inside the claim). [allowed] is
     * asked once more at the moment the write would begin; when it says no the answer is
     * [Accepted.Busy] and nothing was touched (the automatic sweep asks the mode there).
     */
    suspend fun accept(
        song: Song,
        stamp: FileStamp,
        saw: Saw,
        run: Long? = null,
        allowed: () -> Boolean = { true },
    ): Accepted =
        // Once begun, a tap is carried to its end: a write nobody remembers reads as a change
        // from outside (as in the job). File and database work runs on [io].
        withContext(NonCancellable + io) { acceptToItsEnd(song, stamp, saw, run, allowed) }

    /**
     * "Decline all" (SPEC-suggestions 8, library-31): every line [saw] shows, differences included,
     * becomes a no, in one transaction; nothing is written to the file, no write access is asked
     * for, no undo step is made, no run is started. A row that was not shown stays. The tap is tied
     * to the card exactly as [accept] is: a shown row whose value is another, or that is gone, is
     * [Accepted.CardChanged] and nothing is declined. The stamp the view holds may be behind: the
     * rows of that stamp only are touched, under the song's claim, and the stamp is compared with
     * the file's own first (a changed file is [Accepted.Changed], a view behind the app's own write
     * [Accepted.Behind], as for [accept]); a song that a job, the service or an undo holds is
     * [Accepted.Busy]. The result is [Accepted.AllDeclined], or one of the above.
     */
    suspend fun declineAll(song: Song, stamp: FileStamp, saw: Saw): Accepted =
        withContext(NonCancellable + io) { declineAllToItsEnd(song, stamp, saw) }

    private suspend fun declineAllToItsEnd(song: Song, stamp: FileStamp, saw: Saw): Accepted {
        val uri = song.uri
        pendingFollow(uri)?.let {
            return readAgain(song, it)
        }
        val rows = suggestions.of(uri, stamp)
        if (rows.isEmpty()) return readAgain(song, nothingAt(song, stamp))
        if (!cardIs(rows, saw)) return Accepted.CardChanged
        val shown = rows.filter { it.item in saw.keys }
        val unseen = rows.filter { it.item !in saw.keys }.map { it.item }.toSet()
        val index = indexed(uri)?.takeIf { it.stamp == stamp }
        val noes = shown.map { DeclinedLine(it.item, keyOf(it) ?: it.after, said(index, it)) }
        var answer: Accepted = Accepted.Busy
        val ran = held(uri) { answer = declineUnderClaim(song, stamp, shown, noes, unseen) }
        if (!ran) return Accepted.Busy
        // The file is not as the view held it: the index is read again, as after `accept`.
        if (answer.stampMoved()) stepSuspending("index") { reindex(song) }
        return answer
    }

    /**
     * The index is read again for the song when the answer says the view was behind the file or had
     * nothing left to take: what the screen holds is old, and the answer inside the claim
     * (`changed`, `declineAll`) reads it again as well.
     */
    private suspend fun readAgain(song: Song, answer: Accepted): Accepted {
        if (answer == Accepted.Behind || answer == Accepted.NothingWaiting) {
            stepSuspending("index") { reindex(song) }
        }
        return answer
    }

    private fun Accepted.stampMoved() =
        this == Accepted.Changed ||
            this == Accepted.Behind ||
            this == Accepted.Gone ||
            this == Accepted.NothingWaiting

    /** Under the song's claim: compares the stamps, then declines the rows in one transaction. */
    private fun declineUnderClaim(
        song: Song,
        stamp: FileStamp,
        shown: List<Suggestion>,
        noes: List<DeclinedLine>,
        unseen: Set<SuggestionItem>,
    ): Accepted {
        val now =
            try {
                library.openForReading(song).use { it.stamp }
            } catch (e: FileNotFoundException) {
                return Accepted.Gone
            } catch (e: IllegalStateException) {
                return Accepted.Gone
            } catch (e: IOException) {
                return Accepted.Gone
            }
        if (now != stamp) return whenStampDiffers(song, stamp, now)
        return try {
            if (suggestions.declineRows(song.uri, stamp, shown, noes)) {
                Accepted.AllDeclined(shown.map { it.item }.toSet(), unseen)
            } else {
                Accepted.CardChanged
            }
        } catch (e: android.database.SQLException) {
            Log.w(TAG, "the noes of ${song.uri} could not be kept, nothing is declined: $e", e)
            Accepted.NoRoom
        }
    }

    /**
     * A follow of the song's rows is pending (the media index showed a write of the app late): its
     * settling is tried first, through the guard and under the song's claim, as a write of the song
     * would try it. [Accepted.Busy] when the claim is taken (the write that holds it settles the
     * row itself), [Accepted.Behind] when the row still waits (the index has not caught up, or the
     * settling failed), null when nothing waits any more.
     */
    private fun pendingFollow(uri: Uri): Accepted? {
        if (!followPending(uri)) return null
        val ran =
            held(uri) {
                try {
                    settle(uri)
                } catch (e: Exception) {
                    Log.w(TAG, "the pending follow of $uri could not be settled: $e", e)
                }
            }
        if (!ran) return Accepted.Busy
        return if (followPending(uri)) Accepted.Behind else null
    }

    /** Whether every row the card showed is still the row that waits, by its key. */
    private fun cardIs(rows: List<Suggestion>, saw: Saw): Boolean {
        val byItem = rows.associateBy { it.item }
        return saw.keys.all { (item, key) -> byItem[item]?.let { keyOf(it) } == key }
    }

    /** The song's rows at the view's [stamp] and the file at [now], which differ. */
    private fun whenStampDiffers(song: Song, stamp: FileStamp, now: FileStamp): Accepted {
        val uri = song.uri
        val here = suggestions.of(uri, now).isNotEmpty()
        return when {
            suggestions.of(uri, stamp).isEmpty() ->
                if (here) Accepted.Behind else Accepted.NothingWaiting
            followPending(uri) || here -> Accepted.Behind
            else -> {
                suggestions.removeAll(uri, stamp)
                Accepted.Changed
            }
        }
    }

    private suspend fun acceptToItsEnd(
        song: Song,
        stamp: FileStamp,
        saw: Saw,
        run: Long?,
        allowed: () -> Boolean,
    ): Accepted {
        val uri = song.uri
        val ready =
            when (val prepared = prepare(song, stamp, saw, run)) {
                is Preparation.Over -> return readAgain(song, prepared.accepted)
                is Preparation.Ready -> prepared
            }
        if (busy(uri)) return Accepted.Busy
        // The caller's own condition, asked at the moment the write would begin (the automatic
        // sweep asks the mode here): nothing has been written yet, the rows are untouched.
        if (!allowed()) return Accepted.Busy
        if (ready.keepCoverBefore) {
            try {
                checkNotNull(owners).keepCoverBefore(song)
            } catch (e: IOException) {
                Log.w(TAG, "the cover before cannot be kept, nothing is written: $e")
                return Accepted.NoRoom
            }
        }
        val outcome =
            try {
                library.write(listOf(ready.result))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "the write of $uri ended with an error: $e", e)
                return afterError(song, stamp, ready)
            }
        val after = outcome.after[uri]
        val result = outcome.results[uri] ?: WriteResult.FAILED
        if (result != WriteResult.WRITTEN) {
            // The copy that went back over the file has a new stamp too: the app's own doing.
            after?.let { step("follow") { follow(uri, stamp, it) } }
        }
        if (result != WriteResult.WRITTEN && ready.short.get()) {
            // Fewer rows than were taken: the step was rolled back and the file put back.
            stepSuspending("index") { reindex(song) }
            return Accepted.CardChanged
        }
        return when (result) {
            WriteResult.WRITTEN -> written(song, stamp, ready, after, outcome.lrc[uri])
            WriteResult.CHANGED -> changed(song, stamp)
            WriteResult.GONE -> Accepted.Gone
            WriteResult.REFUSED -> Accepted.Refused
            WriteResult.NO_ROOM ->
                if (uri in outcome.claimRefused) Accepted.Busy else Accepted.NoRoom
            WriteResult.FAILED -> reindexed(song, Accepted.Failed)
            WriteResult.UNSUPPORTED -> {
                val lrc = outcome.lrc[uri]
                if (lrc == LrcResult.CREATED || lrc == LrcResult.UPDATED) {
                    lrcOnly(song, stamp, ready, lrc)
                } else {
                    Accepted.Unsupported
                }
            }
        }
    }

    private suspend fun reindexed(song: Song, why: Accepted): Accepted {
        stepSuspending("index") { reindex(song) }
        return why
    }

    /**
     * What the tap comes to before a write: the rows of [stamp], the card compared with them, the
     * plan put together again from the ticked ones with the owner's own changes in the place of the
     * suggestions for the same items, and the noes of the unticked ones the owner touched.
     */
    internal suspend fun prepare(
        song: Song,
        stamp: FileStamp,
        saw: Saw,
        run: Long? = null,
    ): Preparation {
        val uri = song.uri
        // A write of the app whose follow has not run: its rows are about to move, whatever the
        // stamp the view holds says.
        pendingFollow(uri)?.let {
            return Preparation.Over(it)
        }
        val rows = suggestions.of(uri, stamp)
        if (rows.isEmpty()) return Preparation.Over(nothingAt(song, stamp))
        require(saw.ticked.all { it in saw.keys } && saw.touched.all { it in saw.keys }) {
            "only what the card showed can be ticked or touched"
        }
        if (!cardIs(rows, saw)) return Preparation.Over(Accepted.CardChanged)
        if (saw.ticked.isEmpty()) return Preparation.Over(Accepted.NothingTicked)
        val own = saw.own
        if (own != null) check(owners != null) { "the owner's changes need an OwnersWrite" }
        val ownCover = own?.let { checkNotNull(owners).coverOf(it) }
        if (ownCover?.missing == true) return Preparation.Over(Accepted.OwnersPictureMissing)
        // What the owner changed himself beats a suggestion for the same item, which then ends.
        val ownItems = buildSet {
            if (ownCover?.bytes != null) add(SuggestionItem.COVER)
            if (own?.bpm != null) add(SuggestionItem.BPM)
            if (own?.names != null) add(SuggestionItem.NAME)
        }
        val shown = rows.filter { it.item in saw.keys }
        val unseen = rows.filter { it.item !in saw.keys }
        val taken = shown.filter { it.item in saw.ticked }
        // A run that never takes a difference does not take one that came in the place of a fill.
        if (saw.withoutDiffers && taken.any { it.kind == SuggestionKind.DIFFERS }) {
            return Preparation.Over(Accepted.CardChanged)
        }
        val written = taken.filter { it.item !in ownItems }
        val noed = shown.filter {
            it.item !in saw.ticked && it.item in saw.touched && it.item !in ownItems
        }
        val waiting =
            (shown - taken.toSet() - noed.toSet()).filter { it.item !in ownItems }.map { it.item } +
                unseen.filter { it.item !in ownItems }.map { it.item }
        val index = indexed(uri)?.takeIf { it.stamp == stamp }
        val pictures =
            written
                .filter { it.item == SuggestionItem.COVER }
                .associateWith { suggestions.cover(it) }
        if (pictures.values.any { it == null }) return Preparation.Over(Accepted.CardChanged)
        val planned = SuggestionPlans.plannedOf(written) { pictures[it] }
        val lyricsRow = written.firstOrNull { it.item == SuggestionItem.LYRICS }
        val placesLrc = lyricsRow != null && planned.lrc != null
        if (index?.file?.codec == Codec.OTHER && !placesLrc) {
            return Preparation.Over(Accepted.Unsupported)
        }
        val noes = noed.map { No(it.item, keyOf(it) ?: it.after, said(index, it)) }
        // What the owner takes as a difference he may take back: the answer is made with the write,
        // for what the file says now, so it holds when the file says that again (identify-19).
        val answered =
            taken
                .filter { it.kind == SuggestionKind.DIFFERS && it.item !in ownItems }
                .map { No(it.item, keyOf(it) ?: it.after, said(index, it)) }
        val short = AtomicBoolean(false)
        val cover = planned.cover ?: ownCover?.bytes
        val explicit = own?.explicit
        val bpm = planned.bpm ?: own?.bpm
        val names = planned.names ?: own?.names
        val tagsStep =
            step(uri, stamp, taken + noed, short) { w ->
                Suggestions.endItemsIn(w, uri, stamp, ownItems)
                for (no in noes + answered) {
                    Declined.declineIn(w, uri, no.item, no.value, no.fileSaid)
                }
            }
        val lrcStep =
            step(uri, stamp, listOfNotNull(lyricsRow) + noed, short) { w ->
                for (no in noes) Declined.declineIn(w, uri, no.item, no.value, no.fileSaid)
            }
        val result =
            SongResult(
                song,
                stamp,
                songEdit(
                    planned.lines,
                    planned.basic,
                    cover,
                    explicit,
                    bpm,
                    names,
                    planned.genres,
                    planned.moods,
                    planned.replacing,
                    planned.trackGain,
                ),
                lrc = planned.lrc,
                lyrics = planned.lines,
                basic = planned.allBasic,
                cover = cover,
                explicit = explicit,
                bpm = bpm,
                names = names,
                genres = planned.genres,
                moods = planned.moods,
                sources = written.mapNotNull { r -> r.source?.let { r.item to it } }.toMap(),
                coverNotes = planned.coverNotes,
                alongsideStep = tagsStep,
                alongsideLrcOnly = lrcStep,
                run = run,
                trackGain = planned.trackGain,
            )
        return Preparation.Ready(
            result,
            planned,
            taken,
            noed,
            written.map { it.item }.toSet(),
            noes.map { it.item }.toSet(),
            waiting.toSet(),
            (waiting + taken.filter { it.item != SuggestionItem.LYRICS }.map { it.item }).toSet(),
            lyricsRow?.source,
            own,
            ownCover?.bytes,
            if (own != null) checkNotNull(owners).partsOf(own, ownCover?.bytes) else emptyList(),
            keepCoverBefore = ownCover?.bytes != null && index?.file?.codec != Codec.OTHER,
            short,
        )
    }

    /**
     * What the step's transaction does: consume [rows] (read for [stamp]), each only when it is
     * still the row that was read, then [more]; fewer rows than were taken ends the transaction
     * with an error, which rolls the step back and puts the file back.
     */
    private fun step(
        uri: Uri,
        stamp: FileStamp,
        rows: List<Suggestion>,
        short: AtomicBoolean,
        more: (android.database.sqlite.SQLiteDatabase) -> Unit,
    ): (android.database.sqlite.SQLiteDatabase) -> Unit = { w ->
        val gone = Suggestions.consumeIn(w, uri, stamp, rows)
        if (gone != rows.size) {
            short.set(true)
            throw IllegalStateException("only " + gone + " of " + rows.size + " rows were there")
        }
        more(w)
    }

    private class No(val item: SuggestionItem, val value: String, val fileSaid: String)

    /** What the file said for the item of [row] when the no is given (SPEC-suggestions 9). */
    private fun said(index: IndexedSong?, row: Suggestion): String =
        if (index != null) SuggestionPlans.said(index, row.item) ?: "" else row.before ?: ""

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** Nothing waits at [stamp]: nothing, or the view is behind a write that moved the rows on. */
    private fun nothingAt(song: Song, stamp: FileStamp): Accepted {
        val now =
            try {
                library.openForReading(song).use { it.stamp }
            } catch (e: Exception) {
                return Accepted.NothingWaiting
            }
        return if (now != stamp && suggestions.of(song.uri, now).isNotEmpty()) {
            Accepted.Behind
        } else {
            Accepted.NothingWaiting
        }
    }

    /**
     * The step is kept, so the suggestions are consumed and the noes given. What the job does after
     * a write of its own is done for this one: the memories follow, lyrics are done with (and, for
     * LRCLIB's text, remembered for a check when the option is on), the extras learn of the write
     * with the bookkeeping of the cover, what the owner changed is remembered as his, a new name
     * starts the new lookups, and the index and the screens learn of it. A failure of one of them
     * is logged and ends nothing: the write is good.
     */
    private suspend fun written(
        song: Song,
        stamp: FileStamp,
        ready: Preparation.Ready,
        after: FileStamp?,
        lrc: LrcResult?,
    ): Accepted {
        val uri = song.uri
        val planned = ready.planned
        // The step is kept: the rows taken and declined are gone, their pictures go too.
        step("pictures") { suggestions.deletePictures(ready.taken + ready.noed) }
        step("memory") {
            val lines = planned.lines
            if (lines != null) {
                memory.remember(uri, stamp, Memory.New)
                // The instrumental placeholder is the app's own text, not LRCLIB's: never checked.
                val checkable = ready.lyricsSource == "lrclib" && planned.lrc != instrumentalLrc()
                if (checkable && checkWanted() && after != null) {
                    memory.rememberCheck(uri, after, lines)
                }
            } else if (after != null) {
                memory.follow(uri, stamp, after)
            }
        }
        // Only what the write carried of the extras; lyrics alone carry none.
        val carried =
            planned.allBasic != null ||
                planned.cover != null ||
                planned.bpm != null ||
                planned.trackGain != null ||
                planned.genres != null ||
                planned.moods != null
        step("extras") {
            extras.written(song, stamp, after, if (carried) planned.extrasFound() else null)
        }
        if (after != null) {
            ready.own?.let { own ->
                step("owner") { checkNotNull(owners).remembered(song, after, own, ready.ownCover) }
            }
            if (planned.names != null) step("name") { newName(song, after) }
        }
        stepSuspending("index") { reindex(song) }
        return Accepted.Written(ready.written, ready.declined, ready.waiting, lrc, ready.ownParts)
    }

    /**
     * Only the .lrc is in: the lyrics are accepted with it, the rest waits (the core does not write
     * this kind of file). The file's stamp did not change.
     */
    private suspend fun lrcOnly(
        song: Song,
        stamp: FileStamp,
        ready: Preparation.Ready,
        lrc: LrcResult,
    ): Accepted {
        step("pictures") { suggestions.deletePictures(ready.noed) }
        step("memory") { memory.remember(song.uri, stamp, Memory.New) }
        stepSuspending("index") { reindex(song) }
        return Accepted.LrcOnly(lrc, ready.declined, ready.waitingLrcOnly, ready.ownParts)
    }

    /**
     * The write ended with an error. What is true is read from the database: when the rows the tap
     * took are gone, their step was kept in the same transaction and the write happened; when they
     * are all still there it is not known here what became of the file.
     */
    private suspend fun afterError(
        song: Song,
        stamp: FileStamp,
        ready: Preparation.Ready,
    ): Accepted {
        val left = suggestions.all(song.uri)
        val consumed =
            ready.taken.all { taken ->
                left.none { it.item == taken.item && it.after == taken.after }
            }
        if (!consumed) return Accepted.Unclear
        val now =
            try {
                library.openForReading(song).use { it.stamp }
            } catch (e: Exception) {
                null
            }
        return written(song, stamp, ready, now?.takeIf { it != stamp }, null)
    }

    /**
     * The library found the file at another stamp than the view's. Under the song's claim, so that
     * no write moves its rows meanwhile: when no row waits at the view's stamp any more, the app's
     * own write took them (the first of two taps, a job); when a follow waits, or rows wait at the
     * stamp the file has now, the view was only behind; else the file was changed from outside and
     * the rows of the view's stamp, and no other stamp's, go (SPEC-suggestions 13).
     */
    private suspend fun changed(song: Song, stamp: FileStamp): Accepted {
        val uri = song.uri
        var answer: Accepted = Accepted.Busy
        val ran =
            held(uri) {
                answer =
                    try {
                        val now = library.openForReading(song).use { it.stamp }
                        if (now == stamp) Accepted.Failed else whenStampDiffers(song, stamp, now)
                    } catch (e: FileNotFoundException) {
                        Accepted.Gone
                    } catch (e: IllegalStateException) {
                        Accepted.Gone
                    } catch (e: IOException) {
                        Accepted.Gone
                    }
            }
        stepSuspending("index") { reindex(song) }
        return if (ran) answer else Accepted.Busy
    }

    private fun step(what: String, block: () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "after an accepted write, $what failed: $e", e)
        }
    }

    private suspend fun stepSuspending(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "after an accepted write, $what failed: $e", e)
        }
    }

    private companion object {
        const val TAG = "TiggidyAccept"
    }
}
