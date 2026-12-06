package ng.tshia.tiggidytaggidy.identify

import java.net.HttpURLConnection
import java.net.URL
import ng.tshia.tiggidytaggidy.lyrics.HttpReply

/** One request: a GET, or a POST of [form] (URL-encoded) when it is given. */
data class ServiceRequest(
    val url: String,
    val headers: Map<String, String>,
    val form: String? = null,
)

/** The requests `identify`'s clients make; the real one uses HTTP, tests use a fake. */
fun interface ServiceHttp {
    /** Any status is a reply, not an error. Throws `IOException` when there is no answer. */
    fun send(request: ServiceRequest): HttpReply
}

/**
 * The real [ServiceHttp]: `HttpURLConnection`, timeouts, UTF-8, no redirects followed, only the
 * given headers (and the form's content type).
 */
class HttpServiceHttp : ServiceHttp {
    override fun send(request: ServiceRequest): HttpReply {
        val connection = URL(request.url).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            request.headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            request.form?.let { form ->
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", FORM_TYPE)
                connection.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream =
                if (status < ERROR_STATUS) connection.inputStream else connection.errorStream
            val body = stream?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
            return HttpReply(status, body, connection.getHeaderField("Retry-After"))
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000
        const val ERROR_STATUS = 400
        const val FORM_TYPE = "application/x-www-form-urlencoded; charset=UTF-8"
    }
}
