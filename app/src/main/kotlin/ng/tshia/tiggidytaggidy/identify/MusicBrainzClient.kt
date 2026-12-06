package ng.tshia.tiggidytaggidy.identify

import java.io.IOException
import java.net.URLEncoder
import ng.tshia.tiggidytaggidy.core.Choice
import ng.tshia.tiggidytaggidy.core.IdentifyException
import ng.tshia.tiggidytaggidy.core.SongClues
import ng.tshia.tiggidytaggidy.core.identifyByFingerprint
import ng.tshia.tiggidytaggidy.core.identifyByText
import ng.tshia.tiggidytaggidy.core.searchQuery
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

/**
 * Searches MusicBrainz for a song's recording (SPEC-identify rules 1, 5, 7, 9): one search per
 * song, paced by [pacer] (shared by every client in the process); a 503 waits 5 s once. Only the
 * song's title, artist, album and length are sent.
 */
class MusicBrainzClient(
    private val http: ServiceHttp,
    private val pacer: Pacer = Pacer.musicBrainz,
    private val sleep: (Long) -> Unit = Thread::sleep,
    private val userAgent: String = lrclibUserAgent(),
    private val baseUrl: String = "https://musicbrainz.org",
) {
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
        val request =
            ServiceRequest(
                "$baseUrl/ws/2/recording?query=${URLEncoder.encode(query, Charsets.UTF_8)}" +
                    "&limit=25&fmt=json",
                mapOf("User-Agent" to userAgent, "Accept" to "application/json"),
            )
        val reply =
            try {
                send(request).let { first ->
                    if (first.status == REFUSED) {
                        sleep(REFUSED_WAIT_MS)
                        send(request)
                    } else {
                        first
                    }
                }
            } catch (e: IOException) {
                return SearchResult.TryLater("network: ${e.message ?: e.javaClass.simpleName}")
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

    /** The choice, or no answer now when an answer does not parse (rule 9). */
    private fun decide(choose: () -> Choice): SearchResult =
        try {
            SearchResult.Answer(choose())
        } catch (e: IdentifyException) {
            SearchResult.TryLater("unusable answer: ${e.message}")
        }

    private fun send(request: ServiceRequest): HttpReply = pacer.paced { http.send(request) }

    private companion object {
        const val OK = 200
        const val REFUSED = 503
        const val REFUSED_WAIT_MS = 5_000L
    }
}
