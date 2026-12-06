package ng.tshia.tiggidytaggidy.cover

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** An answer with a picture's bytes; [tooLarge] when there were more than asked for (none kept). */
class BytesReply(
    val status: Int,
    val bytes: ByteArray,
    val location: String? = null,
    val tooLarge: Boolean = false,
)

/** The picture downloads; the real one uses HTTP, tests use a fake. */
fun interface PictureHttp {
    /**
     * A GET of at most [maxBytes] with only [headers]; a redirect is handed back with its
     * `Location`, not followed. Throws `IOException` when there is no answer.
     */
    fun get(url: String, headers: Map<String, String>, maxBytes: Int): BytesReply
}

/** The real [PictureHttp]: `HttpURLConnection`, timeouts, reading stops past the cap. */
class HttpPictureHttp : PictureHttp {
    override fun get(url: String, headers: Map<String, String>, maxBytes: Int): BytesReply {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            val status = connection.responseCode
            val location = connection.getHeaderField("Location")
            if (status != OK) return BytesReply(status, ByteArray(0), location)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(BUFFER)
            connection.inputStream.use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (out.size() + read > maxBytes)
                        return BytesReply(status, ByteArray(0), tooLarge = true)
                    out.write(buffer, 0, read)
                }
            }
            return BytesReply(status, out.toByteArray(), location)
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val OK = 200
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 60_000
        const val BUFFER = 64 * 1024
    }
}
