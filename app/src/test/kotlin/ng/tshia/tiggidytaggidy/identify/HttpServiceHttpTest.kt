package ng.tshia.tiggidytaggidy.identify

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** The real connection of `identify`'s clients against a local server. */
class HttpServiceHttpTest {
    private val servers = mutableListOf<HttpServer>()

    private class Seen(val method: String, val headers: Map<String, List<String>>, val body: String)

    private val seen = mutableListOf<Seen>()

    @After fun stop() = servers.forEach { it.stop(0) }

    private fun serve(status: Int, body: String, retryAfter: String? = null): String {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange: HttpExchange ->
            seen +=
                Seen(
                    exchange.requestMethod,
                    exchange.requestHeaders.toMap().mapKeys { it.key.lowercase() },
                    String(exchange.requestBody.readBytes(), Charsets.UTF_8),
                )
            retryAfter?.let { exchange.responseHeaders.add("Retry-After", it) }
            val bytes = body.toByteArray()
            exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            if (bytes.isNotEmpty()) exchange.responseBody.write(bytes)
            exchange.close()
        }
        server.start()
        servers += server
        return "http://127.0.0.1:${server.address.port}/ws?x=1"
    }

    @Test
    fun aGetSendsTheGivenHeadersAndReadsUtf8() {
        val url = serve(200, "Grüße ♪")
        val reply = HttpServiceHttp().send(ServiceRequest(url, mapOf("User-Agent" to "UA/1")))
        assertEquals(200, reply.status)
        assertEquals("Grüße ♪", reply.body)
        val request = seen.single()
        assertEquals("GET", request.method)
        assertEquals(listOf("UA/1"), request.headers["user-agent"])
        assertNull(request.headers["cookie"])
    }

    @Test
    fun aFormIsPostedAsUrlEncodedUtf8() {
        val url = serve(200, "{}")
        HttpServiceHttp().send(ServiceRequest(url, emptyMap(), form = "a=1&b=%C3%BC"))
        val request = seen.single()
        assertEquals("POST", request.method)
        assertEquals("a=1&b=%C3%BC", request.body)
        assertEquals(
            listOf("application/x-www-form-urlencoded; charset=UTF-8"),
            request.headers["content-type"],
        )
    }

    @Test
    fun anErrorAnswerKeepsItsBodyAndRetryAfter() {
        val reply =
            HttpServiceHttp().send(ServiceRequest(serve(429, "{\"e\":14}", "7"), emptyMap()))
        assertEquals(429, reply.status)
        assertEquals("{\"e\":14}", reply.body)
        assertEquals("7", reply.retryAfter)
    }

    @Test
    fun noServerIsAnIOException() {
        val url = serve(200, "")
        servers.forEach { it.stop(0) }
        assertThrows(IOException::class.java) {
            HttpServiceHttp().send(ServiceRequest(url, emptyMap()))
        }
    }

    @Test
    fun anAnswerWithoutAnEndIsNotReadIntoMemory() {
        // One byte more than an answer may have (SPEC-identify rule 7).
        val url = serve(200, "x".repeat(16_000_001))
        val reply = HttpServiceHttp().send(ServiceRequest(url, emptyMap()))
        assertEquals(413, reply.status)
        assertEquals("", reply.body)
    }
}
