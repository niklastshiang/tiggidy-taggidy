package ng.tshia.tiggidytaggidy.models

import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import ng.tshia.tiggidytaggidy.BuildConfig

/**
 * The real [ModelSource]: `HttpURLConnection`, `Range` from the byte asked for, and redirects
 * followed by hand (the platform does not follow one to another host or protocol; Hugging Face
 * answers with a redirect to its CDN). Only https is followed or opened; [allowLoopbackHttp]
 * additionally lets tests use plain http, and only to 127.0.0.1.
 */
class HttpModelSource(
    private val userAgent: String,
    private val allowLoopbackHttp: Boolean = false,
) : ModelSource {

    override fun open(url: String, fromByte: Long): Download {
        var target = checked(URL(url))
        var redirects = 0
        while (true) {
            val connection = connect(target, fromByte)
            val status = connection.responseCode
            if (status !in REDIRECTS) return download(connection, status)
            val location = connection.getHeaderField("Location")
            connection.disconnect()
            if (location == null) throw IOException("redirect $status without a Location")
            if (++redirects > MAX_REDIRECTS) throw IOException("too many redirects")
            target = checked(URL(target, location))
        }
    }

    private fun checked(url: URL): URL {
        val ok =
            url.protocol == "https" ||
                (allowLoopbackHttp && url.protocol == "http" && url.host == LOOPBACK)
        if (!ok) throw IOException("refusing ${url.protocol} to ${url.host}")
        return url
    }

    private fun connect(url: URL, fromByte: Long): HttpURLConnection {
        val connection = url.openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.setRequestProperty("User-Agent", userAgent)
        // A compressed body would make the lengths and the hash refer to different bytes.
        connection.setRequestProperty("Accept-Encoding", "identity")
        if (fromByte > 0) connection.setRequestProperty("Range", "bytes=$fromByte-")
        return connection
    }

    private fun download(connection: HttpURLConnection, status: Int): Download {
        val body: InputStream =
            if (status < ERROR_STATUS) connection.inputStream
            else connection.errorStream ?: ByteArrayInputStream(ByteArray(0))
        val total =
            totalLengthOf(
                status,
                connection.getHeaderField("Content-Range"),
                connection.getHeaderFieldLong("Content-Length", -1),
            )
        return Download(Disconnecting(body, connection), status, total)
    }

    /** Closing the body also closes the connection. */
    private class Disconnecting(body: InputStream, private val connection: HttpURLConnection) :
        FilterInputStream(body) {
        override fun close() {
            try {
                super.close()
            } finally {
                connection.disconnect()
            }
        }
    }

    private companion object {
        const val LOOPBACK = "127.0.0.1"
        const val CONNECT_TIMEOUT_MS = 30_000
        const val READ_TIMEOUT_MS = 60_000
        const val MAX_REDIRECTS = 5
        const val ERROR_STATUS = 400
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}

/**
 * The length of the whole file: after the slash of `Content-Range: bytes a-b/TOTAL` for a 206, the
 * `Content-Length` for a 200 (-1 when absent); null when unknown or for any other status.
 */
fun totalLengthOf(status: Int, contentRange: String?, contentLength: Long): Long? =
    when (status) {
        206 -> contentRange?.substringAfterLast('/')?.toLongOrNull()
        200 -> contentLength.takeIf { it >= 0 }
        else -> null
    }

/** The user agent: the app's name and release number, nothing about the user or the phone. */
fun userAgent() = "TiggidyTaggidy/${BuildConfig.VERSION_NAME}"

/** The source the app uses. */
fun httpModelSource() = HttpModelSource(userAgent())
