package ng.tshia.tiggidytaggidy.identify

import java.io.IOException
import java.net.URLEncoder
import ng.tshia.tiggidytaggidy.lyrics.HttpReply
import ng.tshia.tiggidytaggidy.lyrics.lrclibUserAgent
import org.json.JSONException
import org.json.JSONObject

/** What an AcoustID lookup came to. */
sealed interface AcoustIdResult {
    /** AcoustID answered; [body] is its JSON, read by the core. */
    data class Answer(val body: String) : AcoustIdResult

    /** Refused with error 21: the lookup needs the owner's user key. */
    data object UserKeyRequired : AcoustIdResult

    /** Refused with error 6: AcoustID does not accept the owner's user key (any more). */
    data object UserKeyRefused : AcoustIdResult

    /**
     * Refused for good with another error (an invalid fingerprint, the app's key not accepted):
     * asking again gives the same answer, so the song is searched by text.
     */
    data class Refused(val reason: String) : AcoustIdResult

    /** No usable answer now; the run stops handing over songs. */
    data class TryLater(val reason: String) : AcoustIdResult
}

/** What asking for a user key came to. */
sealed interface LinkResult {
    /** A new [userKey], to keep at once, and the [url] the owner opens to approve it. */
    data class Link(val userKey: String, val url: String, val code: String, val expires: String) :
        LinkResult

    /** No link now. */
    data class TryLater(val reason: String) : LinkResult
}

/** The states of a user key AcoustID names; anything else counts as [UNKNOWN]. */
enum class KeyState {
    PENDING,
    APPROVED,
    DECLINED,
    EXPIRED,
    REVOKED,
    UNKNOWN,
}

/** What asking for a key's state came to. */
sealed interface LinkStatusResult {
    /** The key's [state]. */
    data class State(val state: KeyState) : LinkStatusResult

    /** No answer now. */
    data class TryLater(val reason: String) : LinkStatusResult
}

/**
 * Talks to AcoustID with the app's key [appKey] (SPEC-identify rules 4, 7, 9, decision 2). The keys
 * travel as headers, never in a URL; a 429 waits for its `Retry-After` (5 s without one) once.
 * Neither key nor answer is ever logged: `request_link`'s answer holds the owner's key.
 */
class AcoustIdClient(
    private val appKey: String,
    private val http: ServiceHttp,
    private val pacer: Pacer = Pacer.acoustId,
    private val sleep: (Long) -> Unit = Thread::sleep,
    private val userAgent: String = lrclibUserAgent(),
    private val baseUrl: String = "https://api.acoustid.org",
) {
    /** Looks a fingerprint up, with the owner's [userKey] when there is one. */
    fun lookup(fingerprint: String, durationSeconds: Long, userKey: String?): AcoustIdResult {
        val form =
            "format=json&meta=${enc("recordings sources releasegroups releases tracks")}" +
                "&duration=$durationSeconds&fingerprint=${enc(fingerprint)}"
        val reply = exchange(ServiceRequest("$baseUrl/v2/lookup", headers(userKey), form))
        val answer = parse(reply.body)
        return when {
            reply.status == OK && answer?.optString("status") == "ok" ->
                AcoustIdResult.Answer(reply.body)
            errorCode(answer) == USER_KEY_REQUIRED -> AcoustIdResult.UserKeyRequired
            errorCode(answer) == USER_KEY_INVALID -> AcoustIdResult.UserKeyRefused
            // Only an error AcoustID itself names: a 4xx without one may be the network's.
            errorCode(answer) != null && reply.status in CLIENT_ERRORS && reply.status !in BUSY ->
                AcoustIdResult.Refused(reason(reply, answer))
            else -> AcoustIdResult.TryLater(reason(reply, answer))
        }
    }

    /** Asks for a new user key for this [device] (its name, as the owner would know it). */
    fun requestLink(device: String): LinkResult {
        val reply =
            exchange(
                ServiceRequest(
                    "$baseUrl/v2/user/request_link?format=json&device=${enc(device)}",
                    headers(null),
                ),
            )
        val user = parse(reply.body)?.optJSONObject("user")
        val link = user?.optJSONObject("link")
        val key = user?.optString("apikey").orEmpty()
        val url = link?.optString("url").orEmpty()
        if (reply.status != OK || key.isEmpty() || url.isEmpty()) {
            return LinkResult.TryLater(reason(reply, parse(reply.body)))
        }
        return LinkResult.Link(
            key,
            url,
            link?.optString("code").orEmpty(),
            link?.optString("expires").orEmpty(),
        )
    }

    /** Asks whether the owner approved [userKey]. */
    fun linkStatus(userKey: String): LinkStatusResult {
        val reply =
            exchange(ServiceRequest("$baseUrl/v2/user/link_status?format=json", headers(userKey)))
        val answer = parse(reply.body)
        val state = answer?.optJSONObject("key")?.optString("state")
        if (reply.status != OK || state.isNullOrEmpty()) {
            return LinkStatusResult.TryLater(reason(reply, answer))
        }
        val known = KeyState.entries.firstOrNull { it.name.equals(state, ignoreCase = true) }
        return LinkStatusResult.State(known ?: KeyState.UNKNOWN)
    }

    private fun headers(userKey: String?): Map<String, String> = buildMap {
        put("User-Agent", userAgent)
        put("Accept", "application/json")
        put("Acoustid-App-Key", appKey)
        userKey?.let { put("Acoustid-User-Key", it) }
    }

    /** The reply, after one wait on a 429; a pseudo-reply of status 0 when there was none. */
    private fun exchange(request: ServiceRequest): HttpReply =
        try {
            val first = pacer.paced { http.send(request) }
            if (first.status == TOO_MANY) {
                val seconds =
                    first.retryAfter?.trim()?.toLongOrNull()?.coerceIn(0, MAX_RETRY_SECONDS)
                        ?: DEFAULT_RETRY_SECONDS
                sleep(seconds * MS_PER_SECOND)
                pacer.paced { http.send(request) }
            } else {
                first
            }
        } catch (e: IOException) {
            HttpReply(NETWORK, e.message ?: e.javaClass.simpleName)
        }

    private fun parse(body: String): JSONObject? =
        try {
            JSONObject(body)
        } catch (_: JSONException) {
            null
        }

    private fun errorCode(answer: JSONObject?): Int? =
        answer?.optJSONObject("error")?.takeIf { it.has("code") }?.optInt("code")

    /** Why there is no answer, without the answer's text. */
    private fun reason(reply: HttpReply, answer: JSONObject?): String =
        when {
            reply.status == NETWORK -> "network: ${reply.body}"
            errorCode(answer) != null ->
                "AcoustID error ${errorCode(answer)} (HTTP ${reply.status})" + retryAfterNote(reply)
            else -> "HTTP ${reply.status}" + retryAfterNote(reply)
        }

    private fun retryAfterNote(reply: HttpReply): String =
        reply.retryAfter?.trim()?.toLongOrNull()?.takeIf { it > 0 }?.let { " (Retry-After $it s)" }
            ?: ""

    private fun enc(value: String) = URLEncoder.encode(value, Charsets.UTF_8)

    private companion object {
        const val NETWORK = 0
        const val OK = 200
        const val TOO_MANY = 429
        val CLIENT_ERRORS = 400..499
        val BUSY = setOf(408, TOO_MANY)
        const val USER_KEY_REQUIRED = 21
        const val USER_KEY_INVALID = 6
        const val DEFAULT_RETRY_SECONDS = 5L
        const val MAX_RETRY_SECONDS = 60L
        const val MS_PER_SECOND = 1_000L
    }
}
