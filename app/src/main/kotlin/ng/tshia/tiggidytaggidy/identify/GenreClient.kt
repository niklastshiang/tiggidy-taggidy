package ng.tshia.tiggidytaggidy.identify

import java.io.IOException
import ng.tshia.tiggidytaggidy.core.GenreException
import ng.tshia.tiggidytaggidy.core.hasTableGenre
import ng.tshia.tiggidytaggidy.core.knownGenres
import ng.tshia.tiggidytaggidy.core.readGenres
import ng.tshia.tiggidytaggidy.lyrics.lrclibUserAgent

/** What MusicBrainz knows of a song's genre. */
sealed interface GenreLookup {
    /** MusicBrainz answered: [names] are 0 to 3 genres (SPEC-genre-mood 3 and 5). */
    data class Answer(val names: List<String>) : GenreLookup

    /** No usable answer now; the run stops handing over songs. */
    data class TryLater(val reason: String) : GenreLookup
}

/**
 * Asks MusicBrainz for a recognised song's genres (SPEC-genre-mood 3): the recording's, and its
 * release group's when none of the recording's is in the name table; two requests at most, sent by
 * [sender] (the pacer and the waits of a 503 are `identify`'s). Only the two ids are sent.
 */
class GenreClient(
    private val sender: MusicBrainzSender,
    private val userAgent: String = lrclibUserAgent(),
    private val baseUrl: String = "https://musicbrainz.org",
) {
    /** The genres of the recording [recordingId] and, if need be, of its group [groupId]. */
    fun lookUp(recordingId: String, groupId: String?): GenreLookup {
        val recording =
            when (val read = votes("recording/$recordingId")) {
                is Read.Votes -> read.list
                is Read.Failed -> return GenreLookup.TryLater(read.reason)
            }
        val group =
            if (groupId == null || hasTableGenre(recording)) {
                emptyList()
            } else {
                when (val read = votes("release-group/$groupId")) {
                    is Read.Votes -> read.list
                    is Read.Failed -> return GenreLookup.TryLater(read.reason)
                }
            }
        return GenreLookup.Answer(knownGenres(recording, group))
    }

    private sealed interface Read {
        data class Votes(val list: List<ng.tshia.tiggidytaggidy.core.Votes>) : Read

        data class Failed(val reason: String) : Read
    }

    /** The votes of one lookup; an id MusicBrainz does not know has none. */
    private fun votes(path: String): Read {
        val request =
            ServiceRequest(
                "$baseUrl/ws/2/$path?inc=genres&fmt=json",
                mapOf("User-Agent" to userAgent, "Accept" to "application/json"),
            )
        val reply =
            try {
                sender.sendUntilTaken(request)
            } catch (e: IOException) {
                return Read.Failed("network: ${e.message ?: e.javaClass.simpleName}")
            }
        if (reply.status == NOT_FOUND) return Read.Votes(emptyList())
        if (reply.status != OK) return Read.Failed("HTTP ${reply.status}")
        return try {
            Read.Votes(readGenres(reply.body))
        } catch (e: GenreException) {
            Read.Failed("unusable answer: ${e.message}")
        }
    }

    private companion object {
        const val OK = 200
        const val NOT_FOUND = 404
    }
}
