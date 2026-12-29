package ng.tshia.tiggidytaggidy.models

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The real source against local servers; two ports play two hosts. */
class HttpModelSourceTest {
    private val servers = mutableListOf<HttpServer>()
    private val seen = mutableListOf<Map<String, String?>>()

    @After fun stop() = servers.forEach { it.stop(0) }

    private fun server(
        handler: (HttpExchange) -> Unit,
    ): Int {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange ->
            seen +=
                mapOf(
                    "path" to exchange.requestURI.path,
                    "range" to exchange.requestHeaders.getFirst("Range"),
                    "agent" to exchange.requestHeaders.getFirst("User-Agent"),
                )
            handler(exchange)
            exchange.close()
        }
        server.start()
        servers += server
        return server.address.port
    }

    private fun HttpExchange.reply(
        status: Int,
        body: ByteArray,
        vararg headers: Pair<String, String>,
    ) {
        headers.forEach { (k, v) -> responseHeaders.add(k, v) }
        sendResponseHeaders(status, if (body.isEmpty()) -1 else body.size.toLong())
        if (body.isNotEmpty()) responseBody.write(body)
    }

    private fun HttpExchange.redirect(status: Int, to: String?) =
        reply(status, ByteArray(0), *listOfNotNull(to?.let { "Location" to it }).toTypedArray())

    private fun source() = HttpModelSource("TiggidyTaggidy/7", allowLoopbackHttp = true)

    private fun url(port: Int, path: String = "/f") = "http://127.0.0.1:$port$path"

    @Test
    fun aFullAnswerReportsStatusBodyAndLength() {
        val port = server { it.reply(200, "hello".toByteArray()) }
        val download = source().open(url(port), 0)
        assertEquals(200, download.status)
        assertEquals(5L, download.totalLength)
        assertEquals("hello", download.stream.use { String(it.readBytes()) })
        assertNull(seen.single()["range"])
        assertEquals("TiggidyTaggidy/7", seen.single()["agent"])
    }

    @Test
    fun aRangeAnswerReportsTheWholeFilesLength() {
        val port = server { it.reply(206, "lo".toByteArray(), "Content-Range" to "bytes 3-4/5") }
        val download = source().open(url(port), 3)
        assertEquals(206, download.status)
        assertEquals(5L, download.totalLength)
        assertEquals("lo", download.stream.use { String(it.readBytes()) })
        assertEquals("bytes=3-", seen.single()["range"])
    }

    @Test
    fun anAnswerWithoutALengthHasNone() {
        val port = server {
            it.sendResponseHeaders(200, 0)
            it.responseBody.write("abc".toByteArray())
        }
        val download = source().open(url(port), 0)
        assertNull(download.totalLength)
        download.stream.close()
    }

    @Test
    fun totalLengthIsReadFromTheHeaders() {
        assertEquals(10L, totalLengthOf(206, "bytes 0-4/10", -1))
        assertNull(totalLengthOf(206, "bytes 0-4/*", 5))
        assertNull(totalLengthOf(206, "bytes 0-4/abc", 5))
        assertNull(totalLengthOf(206, null, 5))
        assertEquals(7L, totalLengthOf(200, null, 7))
        assertNull(totalLengthOf(200, "bytes 0-4/10", -1))
        assertNull(totalLengthOf(404, null, 7))
    }

    @Test
    fun redirectsAcrossHostsAreFollowedAndKeepTheRange() {
        val cdn = server {
            if (it.requestURI.path == "/hop") it.redirect(307, "/final")
            else it.reply(206, "x".toByteArray(), "Content-Range" to "bytes 4-4/5")
        }
        val origin = server { it.redirect(302, url(cdn, "/hop")) }
        val download = source().open(url(origin), 4)
        assertEquals(206, download.status)
        assertEquals(5L, download.totalLength)
        assertEquals(listOf("/f", "/hop", "/final"), seen.map { it["path"] })
        assertEquals(listOf("bytes=4-", "bytes=4-", "bytes=4-"), seen.map { it["range"] })
        download.stream.close()
    }

    @Test
    fun fiveRedirectsAreFollowedAndASixthIsTooMany() {
        val port = server {
            val n = it.requestURI.path.removePrefix("/r").toIntOrNull() ?: 0
            if (n < 5) it.redirect(302, "/r${n + 1}") else it.reply(200, "ok".toByteArray())
        }
        assertEquals(200, source().open(url(port, "/r0"), 0).status)
        val error = assertThrows(IOException::class.java) { source().open(url(port, "/r-1"), 0) }
        assertTrue(error.message, error.message!!.contains("redirect"))
    }

    @Test
    fun aRedirectLoopIsAnError() {
        val port = server { it.redirect(302, "/again") }
        assertThrows(IOException::class.java) { source().open(url(port), 0) }
        assertEquals(6, seen.size)
    }

    @Test
    fun aRedirectWithoutALocationIsAnError() {
        val port = server { it.redirect(302, null) }
        assertThrows(IOException::class.java) { source().open(url(port), 0) }
    }

    @Test
    fun aRedirectToAnotherProtocolIsRefused() {
        val port = server { it.redirect(302, "ftp://127.0.0.1/f") }
        val error = assertThrows(IOException::class.java) { source().open(url(port), 0) }
        assertTrue(error.message, error.message!!.contains("ftp"))
    }

    @Test
    fun plainHttpIsRefusedExceptOnLoopbackInTests() {
        val port = server { it.reply(200, "x".toByteArray()) }
        assertThrows(IOException::class.java) {
            HttpModelSource("agent").open(url(port), 0)
        }
        assertTrue(seen.isEmpty())
        val redirecting = server { it.redirect(302, "http://example.com/f") }
        assertThrows(IOException::class.java) { source().open(url(redirecting), 0) }
        assertEquals(1, seen.size)
    }

    @Test
    fun anErrorStatusIsReportedWithoutThrowing() {
        val port = server { it.reply(404, "nope".toByteArray()) }
        val download = source().open(url(port), 0)
        assertEquals(404, download.status)
        assertNull(download.totalLength)
        assertEquals("nope", download.stream.use { String(it.readBytes()) })
    }

    @Test
    fun anErrorStatusWithoutABodyHasAnEmptyStream() {
        val port = server { it.reply(503, ByteArray(0)) }
        val download = source().open(url(port), 0)
        assertEquals(503, download.status)
        assertEquals(0, download.stream.use { it.readBytes().size })
    }

    @Test
    fun aRefusedConnectionIsAnIoException() {
        val port = server { it.reply(200, ByteArray(0)) }
        servers.single().stop(0)
        assertThrows(IOException::class.java) { source().open(url(port), 0) }
    }

    @Test
    fun theFactoryNamesTheAppAndItsRelease() {
        assertTrue(userAgent().matches(Regex("TiggidyTaggidy/\\d+\\.\\d+")))
        assertEquals(
            userAgent(),
            httpModelSource()
                .javaClass
                .getDeclaredField("userAgent")
                .also { it.isAccessible = true }
                .get(httpModelSource()),
        )
    }
}
