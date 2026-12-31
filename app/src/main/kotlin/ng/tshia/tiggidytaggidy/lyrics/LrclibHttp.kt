package ng.tshia.tiggidytaggidy.lyrics

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** An answer from LRCLIB: the HTTP [status], the [body] as text and the `Retry-After` header. */
class HttpReply(val status: Int, val body: String, val retryAfter: String? = null)

/** The one request `LrclibClient` makes; the real one uses HTTP, tests use a fake. */
fun interface LrclibHttp {
    /**
     * Sends a GET to [url] with [userAgent] and `Accept: application/json`, nothing else. Any
     * status is a reply, not an error. Throws [IOException] when there is no answer.
     */
    fun get(url: String, userAgent: String): HttpReply
}

/** The real [LrclibHttp]: `HttpURLConnection`, timeouts, UTF-8, no redirects followed. */
class HttpLrclibHttp : LrclibHttp {
    override fun get(url: String, userAgent: String): HttpReply {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.setRequestProperty("User-Agent", userAgent)
            connection.setRequestProperty("Accept", "application/json")
            return connection.readReply()
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000
    }
}
