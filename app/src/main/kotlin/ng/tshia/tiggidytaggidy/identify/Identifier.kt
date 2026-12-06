package ng.tshia.tiggidytaggidy.identify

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
 * Recognises a song (SPEC-identify rules 1, 5, 8, 9): what is remembered for the file as it is
 * answers without a request; a song not found is searched again after 7, then 30 days; an answer is
 * remembered, a failure is not. [search] is the MusicBrainz search, [today] the day (days since
 * 1970-01-01). Text only until the fingerprint (identify-9).
 */
class Identifier(
    private val search: (SongClues) -> SearchResult,
    private val memory: IdentityMemory,
    private val today: () -> Long,
) {
    /** Identifies [song], whose file is [stamp] and reads as [details]. */
    fun identify(song: Song, stamp: FileStamp, details: SongDetails): Identified {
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
        val tags = details.tags
        val clues =
            SongClues(
                tags.title,
                tags.artist,
                tags.album,
                tags.durationMs.takeIf { it > 0u },
                song.displayName,
            )
        return when (val result = search(clues)) {
            SearchResult.NoQuery -> Identified.NoClues
            is SearchResult.TryLater -> Identified.TryLater(result.reason)
            is SearchResult.Answer -> remember(song, stamp, result.choice, misses)
        }
    }

    private fun remember(song: Song, stamp: FileStamp, choice: Choice, misses: UInt): Identified =
        when (choice) {
            is Choice.Match -> {
                memory.remember(song.uri, stamp, Recalled.Found(choice.identity))
                Identified.Known(choice.identity)
            }
            is Choice.Unsure -> {
                memory.remember(song.uri, stamp, Recalled.Unsure(choice.reason))
                Identified.Unsure(choice.reason)
            }
            Choice.NotFound -> {
                memory.remember(song.uri, stamp, Recalled.NotFound(misses + 1u, today()))
                Identified.NotFound
            }
        }
}
