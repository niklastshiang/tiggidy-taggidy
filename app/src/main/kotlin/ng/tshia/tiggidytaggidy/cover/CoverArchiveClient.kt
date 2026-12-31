package ng.tshia.tiggidytaggidy.cover

import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import ng.tshia.tiggidytaggidy.lyrics.lrclibUserAgent

/** What fetching a front from the archive came to. */
sealed interface FrontResult {
    /** The picture's bytes. */
    class Found(val bytes: ByteArray) : FrontResult

    /** The archive has none. */
    data object NoneThere : FrontResult

    /** No answer now; the run stops handing over songs. */
    data class TryLater(val reason: String) : FrontResult
}

/** Where `Coverer` gets fronts; [CoverArchiveClient] is the real one. */
interface CoverArchive {
    /** The front for the release group [groupId], else for the release [releaseId]. */
    fun front(groupId: String, releaseId: String): FrontResult

    /** The 250 px front of the release group [groupId], for comparing a cover. */
    fun small(groupId: String): FrontResult

    /** The 500 px front of the release group [groupId], for the swipe (rule 12). */
    fun groupPreview(groupId: String): FrontResult = FrontResult.NoneThere

    /** The 500 px front of the release [releaseId], for the swipe (rule 12). */
    fun releasePreview(releaseId: String): FrontResult = FrontResult.NoneThere

    /** The 1200 px front at [path] (`release-group/<id>` or `release/<id>`), to be written. */
    fun full(path: String): FrontResult = FrontResult.NoneThere
}

/**
 * Fetches fronts from the Cover Art Archive (SPEC-cover rules 4, 5 and 10): the release group's
 * `front-1200`, else the release's; when the 1200 thumbnail is missing at archive.org (the
 * redirect's target answers 404), the original of at most [MAX_BYTES]. One download at a time; a
 * 503 or no network ends the run for now. Only the ids and the User-Agent are sent.
 */
class CoverArchiveClient(
    private val http: PictureHttp,
    private val userAgent: String = lrclibUserAgent(),
    private val baseUrl: String = "https://coverartarchive.org",
) : CoverArchive {
    /** The front for the release group [groupId], else for the release [releaseId]. */
    @Synchronized
    override fun front(groupId: String, releaseId: String): FrontResult =
        try {
            sized("release-group/$groupId") ?: sized("release/$releaseId") ?: FrontResult.NoneThere
        } catch (stop: Stop) {
            FrontResult.TryLater(stop.reason)
        }

    /** The 250 px front of the release group [groupId], for comparing a cover (rule 5). */
    @Synchronized
    override fun small(groupId: String): FrontResult =
        try {
            fetch("$baseUrl/release-group/$groupId/front-250")?.let { FrontResult.Found(it) }
                ?: FrontResult.NoneThere
        } catch (stop: Stop) {
            FrontResult.TryLater(stop.reason)
        }

    @Synchronized
    override fun groupPreview(groupId: String): FrontResult = preview("release-group/$groupId")

    @Synchronized
    override fun releasePreview(releaseId: String): FrontResult = preview("release/$releaseId")

    @Synchronized
    override fun full(path: String): FrontResult =
        try {
            sized(path) ?: FrontResult.NoneThere
        } catch (stop: Stop) {
            FrontResult.TryLater(stop.reason)
        }

    private fun preview(path: String): FrontResult =
        try {
            fetch("$baseUrl/$path/front-500")?.let { FrontResult.Found(it) }
                ?: FrontResult.NoneThere
        } catch (stop: Stop) {
            FrontResult.TryLater(stop.reason)
        }

    /** The 1200 front of [path], or its original when the thumbnail is missing; null for none. */
    private fun sized(path: String): FrontResult? {
        val first = follow("$baseUrl/$path/front-1200")
        val bytes =
            when {
                first.bytes != null -> first.bytes
                first.redirected -> fetch("$baseUrl/$path/front")
                else -> null
            }
        return bytes?.let { FrontResult.Found(it) }
    }

    private fun fetch(url: String): ByteArray? = follow(url).bytes

    /** The bytes at [url] after its redirects; null with whether a redirect led to nothing. */
    private class Followed(val bytes: ByteArray?, val redirected: Boolean)

    private fun follow(start: String): Followed {
        var url = start
        repeat(MAX_REDIRECTS + 1) { hop ->
            val reply =
                try {
                    http.get(url, mapOf("User-Agent" to userAgent), MAX_BYTES)
                } catch (e: IOException) {
                    throw Stop("network: ${e.message ?: e.javaClass.simpleName}")
                }
            when {
                reply.status in REDIRECTS && reply.location != null ->
                    url = target(url, reply.location)
                reply.status == OK && !reply.tooLarge -> return Followed(reply.bytes, hop > 0)
                reply.status in BUSY || reply.status >= SERVER_ERROR ->
                    throw Stop("HTTP ${reply.status}")
                else -> return Followed(null, hop > 0)
            }
        }
        throw Stop("too many redirects")
    }

    /** Where a redirect from [url] to [location] leads: an `https` address, or the picture ends. */
    private fun target(url: String, location: String): String {
        val to =
            try {
                URI(url).resolve(URI(location))
            } catch (e: URISyntaxException) {
                throw Stop(NOT_FOLLOWED, e)
            }
        if (to.scheme != "https" || to.host == null) throw Stop(NOT_FOLLOWED)
        return to.toString()
    }

    private class Stop(val reason: String, cause: Throwable? = null) : Exception(reason, cause)

    companion object {
        /** The most a download may be: 10 MB. */
        const val MAX_BYTES = 10_000_000
        /** An error of one picture: `ServiceBreaker` does not count it. */
        private const val NOT_FOLLOWED = "unusable answer: redirect"
        private const val MAX_REDIRECTS = 5
        private const val OK = 200
        private const val SERVER_ERROR = 500
        /** No answer now, though not a server error: timed out, too many requests. */
        private val BUSY = setOf(408, 429)
        private val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}
