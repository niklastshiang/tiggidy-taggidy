package ng.tshia.tiggidytaggidy.identify

import android.util.Log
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
    private val log: (String) -> Unit = { Log.i("TiggidyGenre", it) },
) {
    /** The genres of the recording [recordingId] and, if need be, of its group [groupId]. */
    fun lookUp(recordingId: String, groupId: String?): GenreLookup {
        val recording =
            when (val read = votes("recording/$recordingId", waitThroughRefusals = true)) {
                is Read.Votes -> read.list
                is Read.Failed -> return GenreLookup.TryLater(read.reason)
            }
        val group =
            if (groupId == null || hasTableGenre(recording)) {
                emptyList()
            } else {
                when (val read = votes("release-group/$groupId", waitThroughRefusals = false)) {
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

    /**
     * The votes of one lookup; an id MusicBrainz does not know (404) or takes for none (400) has
     * none. Only the recording's lookup waits through a 503, so that a song's waits stay within the
     * job's limit; the group's is tried once.
     */
    private fun votes(path: String, waitThroughRefusals: Boolean): Read {
        val request =
            ServiceRequest(
                "$baseUrl/ws/2/$path?inc=genres&fmt=json",
                mapOf("User-Agent" to userAgent, "Accept" to "application/json"),
            )
        val reply =
            try {
                if (waitThroughRefusals) sender.sendUntilTaken(request)
                else sender.sendOnce(request)
            } catch (e: IOException) {
                return Read.Failed("network: ${e.message ?: e.javaClass.simpleName}")
            }
        if (reply.status == NOT_FOUND || reply.status == BAD_REQUEST) {
            if (reply.status == BAD_REQUEST) log("$path: HTTP $BAD_REQUEST, taken as no genres")
            return Read.Votes(emptyList())
        }
        if (reply.status != OK) return Read.Failed("HTTP ${reply.status}")
        return try {
            Read.Votes(readGenres(reply.body))
        } catch (e: GenreException) {
            Read.Failed("unusable answer: ${e.message}")
        }
    }

    private companion object {
        const val OK = 200
        const val BAD_REQUEST = 400
        const val NOT_FOUND = 404
    }
}
