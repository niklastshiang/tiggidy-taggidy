package ng.tshia.tiggidytaggidy.identify

import java.io.IOException
import java.net.URLEncoder
import ng.tshia.tiggidytaggidy.core.Choice
import ng.tshia.tiggidytaggidy.core.IdentifyException
import ng.tshia.tiggidytaggidy.core.SongClues
import ng.tshia.tiggidytaggidy.core.Suggestion
import ng.tshia.tiggidytaggidy.core.identifyByFingerprint
import ng.tshia.tiggidytaggidy.core.identifyByText
import ng.tshia.tiggidytaggidy.core.searchQuery
import ng.tshia.tiggidytaggidy.core.suggestByText
import ng.tshia.tiggidytaggidy.core.suggestionQuery
import ng.tshia.tiggidytaggidy.lyrics.HttpReply
import ng.tshia.tiggidytaggidy.lyrics.lrclibUserAgent

/** What a MusicBrainz search came to. */
sealed interface SearchResult {
    /** MusicBrainz answered (or was not needed), and [choice] is what `identify` chose. */
    data class Answer(val choice: Choice) : SearchResult

    /** No request was made: there is no title and artist to search by. */
    data object NoQuery : SearchResult

    /** No usable answer now; the run stops handing over songs. */
    data class TryLater(val reason: String) : SearchResult
}

/** What the one more search for a suggestion came to (SPEC-names 7). */
sealed interface SuggestResult {
    /** MusicBrainz answered, or was not asked; [suggestion] is null when there is none. */
    data class Answer(val suggestion: Suggestion?) : SuggestResult

    /** No usable answer now; the run stops handing over songs. */
    data class TryLater(val reason: String) : SuggestResult
}

/**
 * Searches MusicBrainz for a song's recording (SPEC-identify rules 1, 5, 7, 9): one search per song
 * (and one more for a suggestion, when that found nothing: SPEC-names 7), paced by [pacer] (shared
 * by every client in the process); a 503 is asked again after each of [REFUSED_WAITS_MS]. Only the
 * song's title, artist, album and length are sent.
 */
class MusicBrainzClient(
    http: ServiceHttp,
    pacer: Pacer = Pacer.musicBrainz,
    sleep: (Long) -> Unit = Thread::sleep,
    private val userAgent: String = lrclibUserAgent(),
    private val baseUrl: String = "https://musicbrainz.org",
) {
    private val sender = MusicBrainzSender(http, pacer, sleep)

    /**
     * One search for [clues], and the choice from its answer and, when there is one, AcoustID's
     * answer to the song's fingerprint ([heard], rules 4 and 5). With [heard] and nothing to search
     * by, the choice is from [heard] alone, without a request.
     */
    fun search(clues: SongClues, heard: String? = null): SearchResult {
        val query =
            searchQuery(clues)
                ?: return heard?.let { decide { identifyByFingerprint(clues, it, null) } }
                    ?: SearchResult.NoQuery
        val reply =
            try {
                sender.sendUntilTaken(request(query))
            } catch (e: IOException) {
                return SearchResult.TryLater("network: ${e.message ?: e.javaClass.simpleName}")
            }
        if (reply.status in NEVER_TAKEN) {
            // This search will never be taken (a title of thousands of characters): the sound
            // decides, or the song is not found. Later, it would stop every run.
            return heard?.let { decide { identifyByFingerprint(clues, it, null) } }
                ?: SearchResult.Answer(Choice.NotFound)
        }
        if (reply.status != OK) return SearchResult.TryLater("HTTP ${reply.status}")
        return decide {
            if (heard == null) {
                identifyByText(clues, reply.body)
            } else {
                identifyByFingerprint(clues, heard, reply.body)
            }
        }
    }

    /**
     * The one more search for a song the first did not find (SPEC-names 7), paced like every other:
     * a title and an artist MusicBrainz knows, when the song's are swapped or misspelt. Without a
     * title, an artist and a length nothing is asked.
     */
    fun suggest(clues: SongClues): SuggestResult {
        val query = suggestionQuery(clues) ?: return SuggestResult.Answer(null)
        val reply =
            try {
                sender.sendUntilTaken(request(query))
            } catch (e: IOException) {
                return SuggestResult.TryLater("network: ${e.message ?: e.javaClass.simpleName}")
            }
        // A search that will never be taken finds nothing to suggest.
        if (reply.status in NEVER_TAKEN) return SuggestResult.Answer(null)
        if (reply.status != OK) return SuggestResult.TryLater("HTTP ${reply.status}")
        return try {
            SuggestResult.Answer(suggestByText(clues, reply.body))
        } catch (e: IdentifyException) {
            SuggestResult.TryLater("unusable answer: ${e.message}")
        }
    }

    /** The recording search for [query]. */
    private fun request(query: String) =
        ServiceRequest(
            "$baseUrl/ws/2/recording?query=${URLEncoder.encode(query, Charsets.UTF_8)}" +
                "&limit=25&fmt=json",
            mapOf("User-Agent" to userAgent, "Accept" to "application/json"),
        )

    /** The choice, or no answer now when an answer does not parse (rule 9). */
    private fun decide(choose: () -> Choice): SearchResult =
        try {
            SearchResult.Answer(choose())
        } catch (e: IdentifyException) {
            SearchResult.TryLater("unusable answer: ${e.message}")
        }

    private companion object {
        const val OK = 200

        /** The request itself is at fault: not understood, or too long. */
        val NEVER_TAKEN = setOf(400, 413, 414, 431)
    }
}

/**
 * Sends MusicBrainz's requests, paced by [pacer] (shared by every client in the process); a 503 is
 * asked again after each of [REFUSED_WAITS_MS].
 */
class MusicBrainzSender(
    private val http: ServiceHttp,
    private val pacer: Pacer = Pacer.musicBrainz,
    private val sleep: (Long) -> Unit = Thread::sleep,
) {
    /** The first answer that is no refusal, or the last refusal once every wait is used up. */
    fun sendUntilTaken(request: ServiceRequest): HttpReply {
        var reply = send(request)
        for (wait in REFUSED_WAITS_MS) {
            if (reply.status != REFUSED) break
            sleep(wait)
            reply = send(request)
        }
        return reply
    }

    /** One paced request, a refusal not waited through. */
    fun sendOnce(request: ServiceRequest): HttpReply = send(request)

    private fun send(request: ServiceRequest): HttpReply = pacer.paced { http.send(request) }

    private companion object {
        const val REFUSED = 503

        /** 135 s together: a song begun at `WorkBudget`'s cutoff still ends within the job. */
        val REFUSED_WAITS_MS = longArrayOf(5_000L, 10_000L, 20_000L, 40_000L, 60_000L)
    }
}
