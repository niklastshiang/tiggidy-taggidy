package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.FieldState
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.genremood.GenreSource
import ng.tshia.tiggidytaggidy.identify.GenreLookup
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongSink
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong

/** What "Look for suggestions" (SPEC-suggestions 17, app-shell-78) came to for one song. */
sealed interface LookedUp {
    /**
     * [suggested] rows are new; the file was [written] (the automatic mode); [unanswered] names a
     * service that gave no answer, so that the rest may be missing (null: all answered).
     */
    data class Found(val suggested: Int, val written: Boolean, val unanswered: String?) : LookedUp

    /** All answered and nothing new came of it. */
    data object NothingToSuggest : LookedUp

    /** Nothing was found and [service] gave no answer ([noNetwork]: there is no connection). */
    data class CouldNotAsk(val service: String, val noNetwork: Boolean) : LookedUp

    /** Other work holds the song or the job's place: nothing was changed. */
    data object Busy : LookedUp

    /** The job leaves the song alone (it failed, or the owner took its change back). */
    data object LeftAlone : LookedUp

    /** The app may not change files yet. */
    data object NotAllowed : LookedUp

    /** The song is not in the index any more. */
    data object Gone : LookedUp

    /** The step threw or hit an I/O error; what was shown before still holds. */
    data object Failed : LookedUp
}

/**
 * What one lookup asks with: the job's [sink] (`Pipeline`, without the tempo, the quality check and
 * any listening), its own [breaker] and [lyricsLater], and the genre lookup [genres] behind that
 * breaker. Made anew for every lookup, so that a door another run closed does not hold it.
 */
class LookupParts(
    val sink: SongSink,
    val breaker: ServiceBreaker,
    val lyricsLater: LyricsLater,
    val genres: (recordingId: String, groupId: String?) -> GenreLookup,
)

/**
 * "Look for suggestions" (SPEC-suggestions 17): the job's step for one song, asked for by the
 * owner. What a service did not give before is asked again, waiting suggestions and noes stay; the
 * gate decides what is written and what is only suggested (the mode, rule 5); a genre MusicBrainz
 * knows beside the file's own is remembered, so that a genre that differs can show (genre-mood-11).
 * [exclusively] gives the claim (no run of the job, no alignment, no "Accept all" at work): null
 * when it cannot be had. Nothing is deleted on the word of a stamp: the song's row is read once,
 * the memories of that stamp are forgotten, and the rows before and after are compared by item,
 * kind and value.
 */
class SongLookup(
    private val parts: () -> LookupParts,
    private val pipeline: PipelineMemory,
    private val identities: IdentityMemory,
    private val covers: CoverMemory,
    private val genres: GenreMoodMemory,
    private val suggestions: Suggestions,
    private val indexed: (Uri) -> IndexedSong?,
    /** Whether "Subgenre" is on the bar. */
    private val genreWanted: () -> Boolean,
    /** Judges what differs for the song, from what is remembered ([Differs.sync]). */
    private val judge: (Uri) -> Unit,
    private val exclusively: suspend (suspend () -> LookedUp) -> LookedUp?,
) {
    /** Looks [song] up; [LookedUp.Busy] when the claim cannot be had. */
    suspend fun lookUp(song: Song): LookedUp = exclusively { work(song) } ?: LookedUp.Busy

    private suspend fun work(song: Song): LookedUp {
        val row = indexed(song.uri) ?: return LookedUp.Gone
        val uri = row.uri
        val stamp = row.stamp
        if (pipeline.recall(uri, stamp) == Memory.Failed || pipeline.isTakenBack(uri, stamp)) {
            return LookedUp.LeftAlone
        }
        val before = keys(uri, stamp)
        askAgain(uri, stamp)
        val run = parts()
        val result =
            try {
                run.sink.process(song)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "the lookup for ${song.displayName} threw: $e", e)
                return LookedUp.Failed
            }
        if (result == SinkResult.IO_ERROR) return LookedUp.Failed
        genreBesideTheFile(run, uri)
        judge(uri)
        val after = indexed(uri) ?: return LookedUp.Gone
        val suggested = (keys(uri, after.stamp) - before).size
        val written = after.stamp != stamp
        val failures = run.breaker.failures()
        val unanswered =
            failures.firstOrNull()?.service?.label
                ?: Service.LRCLIB.label.takeUnless { run.lyricsLater.isEmpty() }
        return when {
            suggested > 0 || written -> LookedUp.Found(suggested, written, unanswered)
            unanswered != null ->
                LookedUp.CouldNotAsk(
                    unanswered,
                    failures.any { it.noNetwork },
                )
            result == SinkResult.NOT_READY || result == SinkResult.WAITS -> LookedUp.NotAllowed
            else -> LookedUp.NothingToSuggest
        }
    }

    /**
     * Forgets what makes the job leave an answer alone, for this file only: lyrics not found, an
     * identity that is not found, unsure or from before release 7 (it holds neither the song's own
     * album nor editions, so no album, year or track number could differ), no cover found, and a
     * genre MusicBrainz had none for. A suggestion, a no, a tempo, a quality and a mood stay.
     */
    private fun askAgain(uri: Uri, stamp: FileStamp) {
        if (pipeline.recall(uri, stamp) is Memory.NoLyrics) {
            pipeline.remember(uri, stamp, Memory.New)
        }
        val identity = identities.recall(uri, stamp)
        val old = identity is Recalled.Found && identity.identity.hasNoEditions()
        if (identity is Recalled.NotFound || identity is Recalled.Unsure || old) {
            identities.forget(uri)
        }
        if (covers.recall(uri, stamp) is CoverRecalled.NoneFound) covers.forget(uri)
        genres.forgetAskedGenre(uri, stamp)
    }

    private fun Identity.hasNoEditions() = ownAlbum == null && editions.isEmpty()

    /**
     * The step asks for a genre only for a file that misses one. For a file that has a precise
     * genre this asks once, when the song is recognised and nothing is remembered of its genre, and
     * remembers what MusicBrainz said as found from MusicBrainz; nothing is written
     * (genre-mood-11).
     */
    private fun genreBesideTheFile(run: LookupParts, uri: Uri) {
        if (!genreWanted()) return
        val row = indexed(uri) ?: return
        if (missesGenre(row.toDetails())) return
        if (genres.recall(uri, row.stamp).genre.state != FieldState.NotYet) return
        val identity = (identities.recall(uri, row.stamp) as? Recalled.Found)?.identity ?: return
        when (val answer = run.genres(identity.recordingId, identity.release?.groupId)) {
            // The breaker noted why; nothing is remembered, so a later lookup asks again.
            is GenreLookup.TryLater -> Unit
            is GenreLookup.Answer ->
                genres.remember(
                    uri,
                    row.stamp,
                    genre =
                        if (answer.names.isEmpty()) Field.asked()
                        else Field.found(answer.names, GenreSource.MUSICBRAINZ),
                )
        }
    }

    private fun keys(uri: Uri, stamp: FileStamp) =
        suggestions
            .of(uri, stamp)
            .map { Triple<SuggestionItem, SuggestionKind, String>(it.item, it.kind, it.after) }
            .toSet()

    private companion object {
        const val TAG = "TiggidyLookup"
    }
}
