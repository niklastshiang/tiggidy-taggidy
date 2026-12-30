package ng.tshia.tiggidytaggidy.lyrics

import java.io.IOException
import java.net.URLEncoder
import kotlin.random.Random
import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.core.chooseLrclib
import ng.tshia.tiggidytaggidy.core.chooseLrclibFurther
import ng.tshia.tiggidytaggidy.core.chooseLrclibOtherVersion
import ng.tshia.tiggidytaggidy.core.lrclibBareTitle
import ng.tshia.tiggidytaggidy.core.lrclibExtraArtists
import ng.tshia.tiggidytaggidy.core.mergeLrclibExtra
import ng.tshia.tiggidytaggidy.core.version

/** What a lookup came to. */
sealed interface LookupResult {
    /** LRCLIB answered; [found] may still be `NotFound` (it has nothing for this song). */
    data class Answer(val found: Found) : LookupResult

    /** No request was made: the title or the artist is missing. */
    data object NoQuery : LookupResult

    /**
     * LRCLIB did not give an answer (429, 5xx, network); the song stays open. [whole] is what the
     * requests with the whole artist tag found, set only when a further request failed
     * (SPEC-lyrics-artist-fallback 9): the job keeps it after three runs that ended so.
     */
    data class TryLater(val reason: String, val whole: Found? = null) : LookupResult
}

/** The User-Agent LRCLIB asks for; [version] is the core's release number (the `versionName`). */
fun lrclibUserAgent(version: String = version()) =
    "Tiggidy-Taggidy/$version (https://github.com/niklastshiang/tiggidy-taggidy)"

/**
 * Looks lyrics up at LRCLIB (SPEC-lyrics, *Lookup* and *Being a good client*): `/api/get` first,
 * `/api/search` when that has nothing usable, then, when the whole artist tag brought no synced
 * lyrics, `/api/search` with the album artist and with the first name of the artist tag
 * (SPEC-lyrics-artist-fallback); when all of that has nothing, the answers are read again for
 * another version of the song, and a title with an addition such as "(Radio Edit)" is asked once
 * more without it (SPEC-lyrics-wider-search). At most five requests in all; one request at a time
 * and at least [MIN_GAP_MS] apart, also across lookups. [nowMs] is a monotonic clock and [sleep]
 * waits; both are injected so tests do not wait. A 429 closes the door until its `Retry-After` plus
 * up to 30 % jitter has passed. Nothing about the user is sent: only the song's title, artist (or
 * one name of it, or the album artist), album and length.
 */
class LrclibClient(
    private val http: LrclibHttp,
    private val nowMs: () -> Long = { System.nanoTime() / NANOS_PER_MS },
    private val sleep: (Long) -> Unit = Thread::sleep,
    private val random: Random = Random.Default,
    private val userAgent: String = lrclibUserAgent(),
    private val baseUrl: String = "https://lrclib.net",
) {
    private var lastRequestAt: Long? = null
    private var notBefore: Long? = null

    /** Looks one song up. [durationMs] is the song's length; the rest comes from its tags. */
    @Synchronized
    fun lookup(
        title: String?,
        artist: String?,
        album: String?,
        durationMs: Long,
        albumArtist: String?,
    ): LookupResult {
        val track = title?.trim().orEmpty()
        val by = artist?.trim().orEmpty()
        if (track.isEmpty() || by.isEmpty()) return LookupResult.NoQuery
        val searches = mutableListOf<String>()
        val whole = wholeTag(track, by, album, durationMs, searches)
        val asked =
            when ((whole as? LookupResult.Answer)?.found) {
                is Found.NotFound,
                is Found.Plain -> withOneName(whole, track, by, albumArtist, durationMs, searches)
                else -> whole
            }
        return if (asked == LookupResult.Answer(Found.NotFound)) {
            otherVersion(track, by, albumArtist, durationMs, searches)
        } else {
            asked
        }
    }

    /**
     * What another version of the song gives, after nothing was found (SPEC-lyrics-wider-search):
     * first out of the [searches] that were answered already, then, for a title with an addition
     * such as "(Radio Edit)", out of one more search for the title without it, with the shortest
     * name of the artist tag. A failure of that request makes the lookup "try later", as a failure
     * of any further request; what it would keep after three days is "nothing found".
     */
    private fun otherVersion(
        track: String,
        by: String,
        albumArtist: String?,
        durationMs: Long,
        searches: List<String>,
    ): LookupResult {
        val names = lrclibExtraArtists(by, albumArtist)
        fun choose(bodies: List<String>) =
            chooseLrclibOtherVersion(
                bodies,
                durationMs.coerceAtLeast(0).toULong(),
                track,
                listOf(by) + names,
            )
        val found = choose(searches)
        if (found !is Found.NotFound) return LookupResult.Answer(found)
        val bare = lrclibBareTitle(track) ?: return LookupResult.Answer(found)
        val name = names.lastOrNull { by.startsWith(it, ignoreCase = true) } ?: by
        val reply = request(searchUrl(bare, name))
        return when {
            reply.status == 200 -> LookupResult.Answer(choose(listOf(reply.body)))
            mayTryLater(reply) -> tryLater(reply, Found.NotFound)
            else -> nothingFor()
        }
    }

    /**
     * The requests with the artist tag as it is: `/api/get`, then `/api/search`, whose answer goes
     * into [searches].
     */
    private fun wholeTag(
        track: String,
        by: String,
        album: String?,
        durationMs: Long,
        searches: MutableList<String>,
    ): LookupResult {
        val seconds = ((durationMs + 500) / 1000).coerceIn(MIN_SECONDS, MAX_SECONDS)
        val get = buildString {
            append("$baseUrl/api/get?track_name=${enc(track)}&artist_name=${enc(by)}")
            album?.trim()?.takeIf { it.isNotEmpty() }?.let { append("&album_name=${enc(it)}") }
            append("&duration=$seconds")
        }
        val first = request(get)
        val getBody =
            when {
                first.status == 200 -> first.body
                first.status == 404 -> null
                mayTryLater(first) -> return tryLater(first)
                else -> return nothingFor()
            }
        val durationArg = durationMs.coerceAtLeast(0).toULong()
        if (getBody != null) {
            val found = chooseLrclib(getBody, null, durationArg)
            if (found !is Found.NotFound) return LookupResult.Answer(found)
        }
        val second = request(searchUrl(track, by))
        return when (second.status) {
            200 -> {
                searches += second.body
                LookupResult.Answer(chooseLrclib(getBody, second.body, durationArg))
            }
            404 -> LookupResult.Answer(Found.NotFound)
            else -> if (mayTryLater(second)) tryLater(second) else nothingFor()
        }
    }

    /**
     * The further requests (SPEC-lyrics-artist-fallback): `/api/search` with the album artist and
     * with the first name of the artist tag, after the [whole] tag brought nothing or plain lyrics
     * only. The first synced answer ends the asking, and so does a failure: a failure of a further
     * request makes the lookup "try later" whatever was found before (plain lyrics are found again,
     * and an instrumental flag is no answer while a request is missing); the whole tag's result
     * goes with it, for the job's bound (SPEC-lyrics-artist-fallback 9). Only records of the song
     * and of the artist asked (or the whole tag) count. Every answer goes into [searches].
     */
    private fun withOneName(
        whole: LookupResult,
        track: String,
        by: String,
        albumArtist: String?,
        durationMs: Long,
        searches: MutableList<String>,
    ): LookupResult {
        var found = (whole as LookupResult.Answer).found
        val wholeFound = found
        var failure: HttpReply? = null
        for (name in lrclibExtraArtists(by, albumArtist)) {
            if (found is Found.Synced) break
            val reply = request(searchUrl(track, name))
            if (reply.status == 200) {
                searches += reply.body
                val further =
                    chooseLrclibFurther(
                        reply.body,
                        durationMs.coerceAtLeast(0).toULong(),
                        track,
                        listOf(name, by),
                    )
                found = mergeLrclibExtra(found, further)
            } else if (mayTryLater(reply)) {
                failure = reply
                break
            }
        }
        return if (failure != null) tryLater(failure, wholeFound) else LookupResult.Answer(found)
    }

    private fun searchUrl(track: String, by: String) =
        "$baseUrl/api/search?track_name=${enc(track)}&artist_name=${enc(by)}"

    /**
     * Whether a reply says LRCLIB cannot answer now: 429, 5xx, a network failure or a closed door.
     * Any other status says something about this song's request, not about LRCLIB.
     */
    private fun mayTryLater(reply: HttpReply) =
        reply.status == TOO_MANY ||
            reply.status in SERVER_ERRORS ||
            reply.status == NETWORK ||
            reply.status == WAITING

    /** A status that is neither 200, 404 nor a reason to wait: nothing is found for this song. */
    private fun nothingFor(): LookupResult = LookupResult.Answer(Found.NotFound)

    /** A reply, or a pseudo-reply (status 0) for a network failure or a closed door. */
    private fun request(url: String): HttpReply {
        val now = nowMs()
        notBefore?.let { until ->
            if (now < until) return HttpReply(WAITING, "rate limited for ${until - now} ms")
        }
        lastRequestAt?.let { last ->
            val wait = MIN_GAP_MS - (now - last)
            if (wait > 0) sleep(wait)
        }
        val reply =
            try {
                http.get(url, userAgent)
            } catch (e: IOException) {
                HttpReply(NETWORK, e.message ?: e.javaClass.simpleName)
            } finally {
                lastRequestAt = nowMs()
            }
        if (reply.status == TOO_MANY) {
            val seconds =
                reply.retryAfter?.trim()?.toLongOrNull()?.coerceIn(0, MAX_RETRY_SECONDS)
                    ?: DEFAULT_RETRY_SECONDS
            val delay = seconds * 1000
            notBefore = nowMs() + delay + (delay * JITTER * random.nextDouble()).toLong()
        }
        return reply
    }

    private fun tryLater(reply: HttpReply, whole: Found? = null): LookupResult.TryLater =
        LookupResult.TryLater(
            when (reply.status) {
                NETWORK -> "network: ${reply.body}"
                WAITING -> reply.body
                TOO_MANY -> "429 Too Many Requests"
                else -> "HTTP ${reply.status}"
            },
            whole,
        )

    private fun enc(value: String) = URLEncoder.encode(value, Charsets.UTF_8)

    companion object {
        /** The least time between two requests, in milliseconds. */
        const val MIN_GAP_MS = 500L
        private const val NANOS_PER_MS = 1_000_000L
        private const val MIN_SECONDS = 1L
        private const val MAX_SECONDS = 3600L
        private const val TOO_MANY = 429
        private val SERVER_ERRORS = 500..599
        private const val NETWORK = 0
        private const val WAITING = -1
        private const val DEFAULT_RETRY_SECONDS = 60L
        private const val MAX_RETRY_SECONDS = 3600L
        private const val JITTER = 0.3
    }
}
