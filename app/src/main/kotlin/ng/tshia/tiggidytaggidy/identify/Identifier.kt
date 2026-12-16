package ng.tshia.tiggidytaggidy.identify

import android.net.Uri
import android.util.Log
import ng.tshia.tiggidytaggidy.core.Choice
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.SongClues
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.searchAgain
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song

/** What identifying a song came to. */
sealed interface Identified {
    /** Recognised. */
    data class Known(val identity: Identity) : Identified

    /** Not recognised with confidence; nothing is written. */
    data class Unsure(val reason: String) : Identified

    /** Not found (now, or not asked again yet). */
    data object NotFound : Identified

    /** Neither tags nor file name to search by. */
    data object NoClues : Identified

    /** No answer now; the run stops handing over songs. */
    data class TryLater(val reason: String) : Identified
}

/**
 * Recognises a song (SPEC-identify rules 1, 4, 5, 8, 9): what is remembered for the file as it is
 * answers without a request; a song not found is searched again after 7, then 30 days; an answer is
 * remembered, a failure is not. A song not found is searched once more ([suggest]) for a name to
 * suggest, which is remembered with it (SPEC-names 6, 7). [search] is the MusicBrainz search, given
 * what AcoustID heard when it was asked; [today] the day (days since 1970-01-01). [lookUp] gives
 * what asks AcoustID for a fingerprint and the song's length in seconds; it gives one only with the
 * owner's key (decision 2), and then a song's fingerprint is looked up first. It is asked for every
 * song, because the owner can connect or remove the key while the job's `Identifier` lives.
 */
class Identifier(
    private val search: (SongClues, String?) -> SearchResult,
    private val memory: IdentityMemory,
    private val today: () -> Long,
    private val lookUp: () -> ((String, Long) -> AcoustIdResult)? = { null },
    /** The one more search for a song the first did not find (SPEC-names 7). */
    private val suggest: (SongClues) -> SuggestResult = { SuggestResult.Answer(null) },
    /**
     * Why AcoustID is not asked for now (its door is closed: SPEC-pipeline, "A service that does
     * not answer"); null while it is. With the owner's key a song is not searched by text when
     * AcoustID cannot be asked: a wrong name is worse than a late one (rule 5).
     */
    private val acoustIdDown: () -> String? = { null },
    /** An answer was remembered for [Song] (found, or not found with its look for a name). */
    private val answered: (Song) -> Unit = {},
) {
    /**
     * Whether [identify] would look a fingerprint up for the file at [uri] as it is ([stamp]): with
     * the owner's key, when nothing is remembered for it or a song not found is due again. The
     * fingerprint is made while the file is open, before [identify].
     */
    fun wantsFingerprint(uri: Uri, stamp: FileStamp): Boolean =
        lookUp() != null && acoustIdDown() == null && wantsSearch(uri, stamp)

    /**
     * Whether [identify] would ask for the file at [uri] as it is ([stamp]): nothing is remembered
     * for it, or it was not found and is due again (rule 8).
     */
    fun wantsSearch(uri: Uri, stamp: FileStamp): Boolean =
        when (val recalled = memory.recall(uri, stamp)) {
            Recalled.New -> true
            is Recalled.NotFound -> searchAgain(recalled.misses, recalled.lastDay, today())
            else -> false
        }

    /**
     * Identifies [song], whose file is [stamp] and reads as [details]; [fingerprint] is its
     * fingerprint when [wantsFingerprint] asked for one.
     */
    fun identify(
        song: Song,
        stamp: FileStamp,
        details: SongDetails,
        fingerprint: String? = null,
    ): Identified {
        val misses =
            when (val recalled = memory.recall(song.uri, stamp)) {
                is Recalled.Found -> return Identified.Known(recalled.identity)
                is Recalled.Unsure -> return Identified.Unsure(recalled.reason)
                is Recalled.NotFound ->
                    if (searchAgain(recalled.misses, recalled.lastDay, today())) {
                        recalled.misses
                    } else {
                        return Identified.NotFound
                    }
                Recalled.New -> 0u
            }
        // With the key, the text search waits for AcoustID's answer (rule 5): a door that is closed
        // is a reason to come again, and the fingerprint is not even made.
        if (lookUp() != null)
            acoustIdDown()?.let {
                return Identified.TryLater(it)
            }
        val tags = details.tags
        val clues =
            SongClues(
                tags.title,
                tags.artist,
                tags.album,
                tags.durationMs.takeIf { it > 0u },
                song.displayName,
            )
        val heard =
            when (val looked = askAcoustId(fingerprint, tags.durationMs / MS_PER_SECOND)) {
                is AcoustIdResult.Answer -> looked.body
                // The key is missing or refused: the song is searched by text; the settings show
                // the key's state.
                AcoustIdResult.UserKeyRequired,
                AcoustIdResult.UserKeyRefused -> null
                is AcoustIdResult.Refused -> {
                    Log.w("TiggidyIdentify", "${song.displayName}: ${looked.reason}, by text only")
                    null
                }
                is AcoustIdResult.TryLater -> return Identified.TryLater(looked.reason)
                null -> null
            }
        return when (val result = search(clues, heard)) {
            SearchResult.NoQuery -> Identified.NoClues
            is SearchResult.TryLater -> Identified.TryLater(result.reason)
            is SearchResult.Answer -> remember(song, stamp, result.choice, misses, clues)
        }
    }

    /** AcoustID's answer for [fingerprint]; null when there is nothing to look up. */
    private fun askAcoustId(fingerprint: String?, seconds: ULong): AcoustIdResult? {
        val ask = lookUp() ?: return null
        if (fingerprint == null || seconds == 0uL) return null
        return ask(fingerprint, seconds.toLong())
    }

    private fun remember(
        song: Song,
        stamp: FileStamp,
        choice: Choice,
        misses: UInt,
        clues: SongClues,
    ): Identified =
        when (choice) {
            is Choice.Match -> {
                memory.remember(song.uri, stamp, Recalled.Found(choice.identity))
                answered(song)
                Identified.Known(choice.identity)
            }
            is Choice.Unsure -> {
                memory.remember(song.uri, stamp, Recalled.Unsure(choice.reason))
                Identified.Unsure(choice.reason)
            }
            // One more search, for a name to suggest; without its answer nothing is remembered,
            // so that the song is searched again and not left without its suggestion.
            Choice.NotFound ->
                when (val more = suggest(clues)) {
                    is SuggestResult.TryLater -> Identified.TryLater(more.reason)
                    is SuggestResult.Answer -> {
                        val missed = Recalled.NotFound(misses + 1u, today(), more.suggestion)
                        memory.remember(song.uri, stamp, missed)
                        answered(song)
                        Identified.NotFound
                    }
                }
        }

    private companion object {
        const val MS_PER_SECOND = 1_000uL
    }
}
