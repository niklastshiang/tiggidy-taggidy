package ng.tshia.tiggidytaggidy.cover

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The real picture connection against a local server. */
class HttpPictureHttpTest {
    private val servers = mutableListOf<HttpServer>()
    private val agents = mutableListOf<String?>()

    @After fun stop() = servers.forEach { it.stop(0) }

    private fun serve(status: Int, body: ByteArray, location: String? = null): String {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange: HttpExchange ->
            agents += exchange.requestHeaders.getFirst("User-Agent")
            location?.let { exchange.responseHeaders.add("Location", it) }
            exchange.sendResponseHeaders(status, if (body.isEmpty()) -1 else body.size.toLong())
            if (body.isNotEmpty()) exchange.responseBody.write(body)
            exchange.close()
        }
        server.start()
        servers += server
        return "http://127.0.0.1:${server.address.port}/front-1200"
    }

    @Test
    fun theBytesAreReadWithTheGivenHeaders() {
        val bytes = ByteArray(1000) { it.toByte() }
        val reply = HttpPictureHttp().get(serve(200, bytes), mapOf("User-Agent" to "UA/1"), 5000)
        assertEquals(200, reply.status)
        assertArrayEquals(bytes, reply.bytes)
        assertFalse(reply.tooLarge)
        assertEquals(listOf<String?>("UA/1"), agents)
    }

    @Test
    fun aRedirectIsHandedBackNotFollowed() {
        val reply =
            HttpPictureHttp()
                .get(serve(307, ByteArray(0), "http://elsewhere/x.jpg"), emptyMap(), 10)
        assertEquals(307, reply.status)
        assertEquals("http://elsewhere/x.jpg", reply.location)
    }

    @Test
    fun moreThanTheCapIsTooLargeAndNotKept() {
        val reply = HttpPictureHttp().get(serve(200, ByteArray(2000)), emptyMap(), 1000)
        assertTrue(reply.tooLarge)
        assertEquals(0, reply.bytes.size)
    }

    @Test
    fun noServerIsAnIOException() {
        val url = serve(200, ByteArray(0))
        servers.forEach { it.stop(0) }
        assertThrows(IOException::class.java) { HttpPictureHttp().get(url, emptyMap(), 10) }
    }
}
