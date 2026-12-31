package ng.tshia.tiggidytaggidy.lyrics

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

/** The real connection against a local server. */
class HttpLrclibHttpTest {
    private val servers = mutableListOf<HttpServer>()
    private val headers = mutableListOf<Map<String, List<String>>>()

    @After fun stop() = servers.forEach { it.stop(0) }

    private fun serve(status: Int, body: String, retryAfter: String? = null): String {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange: HttpExchange ->
            headers += exchange.requestHeaders.toMap()
            retryAfter?.let { exchange.responseHeaders.add("Retry-After", it) }
            val bytes = body.toByteArray()
            exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            if (bytes.isNotEmpty()) exchange.responseBody.write(bytes)
            exchange.close()
        }
        server.start()
        servers += server
        return "http://127.0.0.1:${server.address.port}/api/get?x=1"
    }

    @Test
    fun anAnswerIsReadAsUtf8WithOnlyTheTwoHeaders() {
        val reply = HttpLrclibHttp().get(serve(200, "Grüße ♪"), "UA/1")
        assertEquals(200, reply.status)
        assertEquals("Grüße ♪", reply.body)
        assertNull(reply.retryAfter)
        val sent = headers.single().mapKeys { it.key.lowercase() }
        assertEquals(listOf("UA/1"), sent["user-agent"])
        assertEquals(listOf("application/json"), sent["accept"])
        assertNull(sent["cookie"])
        assertNull(sent["authorization"])
    }

    @Test
    fun anErrorAnswerKeepsItsBodyAndRetryAfter() {
        val reply = HttpLrclibHttp().get(serve(429, "{\"statusCode\":429}", "12"), "UA/1")
        assertEquals(429, reply.status)
        assertEquals("{\"statusCode\":429}", reply.body)
        assertEquals("12", reply.retryAfter)
    }

    @Test
    fun anErrorWithoutABodyIsAnEmptyText() {
        val reply = HttpLrclibHttp().get(serve(404, ""), "UA/1")
        assertEquals(404, reply.status)
        assertEquals("", reply.body)
    }

    @Test
    fun noServerIsAnIoException() {
        val url = serve(200, "x").also { servers.single().stop(0) }
        assertThrows(IOException::class.java) { HttpLrclibHttp().get(url, "UA/1") }
    }

    @Test
    fun anAnswerWithoutAnEndIsNotReadIntoMemory() {
        val reply = HttpLrclibHttp().get(serve(200, TOO_LONG), "UA/1")
        assertEquals(413, reply.status)
        assertEquals("", reply.body)
    }

    @Test
    fun aRefusalWithAnEndlessBodyKeepsItsStatusAndRetryAfter() {
        val reply = HttpLrclibHttp().get(serve(429, TOO_LONG, "12"), "UA/1")
        assertEquals(429, reply.status)
        assertEquals("", reply.body)
        assertEquals("12", reply.retryAfter)
    }

    private companion object {
        /** One byte more than an answer may have (SPEC-lyrics, "Being a good client"). */
        val TOO_LONG = "x".repeat(16_000_001)
    }
}
