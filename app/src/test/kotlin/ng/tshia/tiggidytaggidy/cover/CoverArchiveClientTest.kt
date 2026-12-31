package ng.tshia.tiggidytaggidy.cover

import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Cover Art Archive client against a fake connection (SPEC-cover rules 4, 5 and 10). */
class CoverArchiveClientTest {
    private class Fake(vararg replies: Pair<String, Any>) : PictureHttp {
        private val replies = replies.toMap()
        val urls = mutableListOf<String>()
        val headers = mutableListOf<Map<String, String>>()
        val caps = mutableListOf<Int>()

        override fun get(url: String, headers: Map<String, String>, maxBytes: Int): BytesReply {
            urls += url
            this.headers += headers
            caps += maxBytes
            val reply = replies[url] ?: BytesReply(404, ByteArray(0))
            if (reply is IOException) throw reply
            return reply as BytesReply
        }
    }

    private val base = "https://coverartarchive.org"
    private val picture = byteArrayOf(1, 2, 3)

    private fun redirect(to: String) = BytesReply(307, ByteArray(0), location = to)

    private fun ok(bytes: ByteArray = picture) = BytesReply(200, bytes)

    private fun client(fake: Fake) = CoverArchiveClient(fake, userAgent = "UA/1")

    @Test
    fun theReleaseGroupsFrontIsFetchedThroughItsRedirect() {
        val fake =
            Fake(
                "$base/release-group/g/front-1200" to redirect("https://archive.org/x-1200.jpg"),
                "https://archive.org/x-1200.jpg" to ok(),
            )
        val result = client(fake).front("g", "r")
        assertArrayEquals(picture, (result as FrontResult.Found).bytes)
        assertEquals(
            listOf("$base/release-group/g/front-1200", "https://archive.org/x-1200.jpg"),
            fake.urls,
        )
        assertEquals("UA/1", fake.headers.first()["User-Agent"])
        assertTrue(fake.caps.all { it == CoverArchiveClient.MAX_BYTES })
    }

    @Test
    fun withoutAFrontOfTheGroupTheReleasesIsFetched() {
        val fake =
            Fake(
                "$base/release/r/front-1200" to redirect("https://archive.org/r-1200.jpg"),
                "https://archive.org/r-1200.jpg" to ok(),
            )
        assertTrue(client(fake).front("g", "r") is FrontResult.Found)
        assertEquals("$base/release-group/g/front-1200", fake.urls.first())
    }

    @Test
    fun aMissingThumbnailTakesTheOriginal() {
        val original = byteArrayOf(9, 9)
        val fake =
            Fake(
                "$base/release-group/g/front-1200" to redirect("https://archive.org/x-1200.jpg"),
                "$base/release-group/g/front" to redirect("https://archive.org/x.jpg"),
                "https://archive.org/x.jpg" to ok(original),
            )
        val result = client(fake).front("g", "r")
        assertArrayEquals(original, (result as FrontResult.Found).bytes)
    }

    @Test
    fun anOriginalOverTenMegabytesIsNotTaken() {
        val fake =
            Fake(
                "$base/release-group/g/front-1200" to redirect("https://archive.org/x-1200.jpg"),
                "$base/release-group/g/front" to redirect("https://archive.org/x.jpg"),
                "https://archive.org/x.jpg" to BytesReply(200, ByteArray(0), tooLarge = true),
            )
        assertEquals(FrontResult.NoneThere, client(fake).front("g", "r"))
    }

    @Test
    fun nothingAtTheArchiveIsNoneThere() {
        assertEquals(FrontResult.NoneThere, client(Fake()).front("g", "r"))
    }

    @Test
    fun aRelativeRedirectIsResolved() {
        val fake =
            Fake(
                "$base/release-group/g/front-1200" to redirect("/img/x-1200.jpg"),
                "$base/img/x-1200.jpg" to ok(),
            )
        assertTrue(client(fake).front("g", "r") is FrontResult.Found)
    }

    @Test
    fun aRefusalOrNoNetworkEndsTheRunForNow() {
        val refused = Fake("$base/release-group/g/front-1200" to BytesReply(503, ByteArray(0)))
        assertEquals(FrontResult.TryLater("HTTP 503"), client(refused).front("g", "r"))
        val offline = Fake("$base/release-group/g/front-1200" to IOException("down"))
        assertEquals(FrontResult.TryLater("network: down"), client(offline).front("g", "r"))
    }

    @Test
    fun tooManyRequestsIsNoAnswerNowNotAMissingCover() {
        // Review of release 3, finding 7: it was remembered as "no cover" for 30 days.
        for (status in listOf(408, 429)) {
            val busy = Fake("$base/release-group/g/front-1200" to BytesReply(status, ByteArray(0)))
            assertEquals(FrontResult.TryLater("HTTP $status"), client(busy).front("g", "r"))
        }
    }

    @Test
    fun endlessRedirectsEndTheRunForNow() {
        val fake =
            Fake("$base/release-group/g/front-1200" to redirect("$base/release-group/g/front-1200"))
        assertTrue(client(fake).front("g", "r") is FrontResult.TryLater)
    }

    @Test
    fun theSmallFrontOfAGroupIsFetchedForComparing() {
        val fake =
            Fake(
                "$base/release-group/g/front-250" to redirect("https://archive.org/x-250.jpg"),
                "https://archive.org/x-250.jpg" to ok(),
            )
        assertTrue(client(fake).small("g") is FrontResult.Found)
        assertEquals(FrontResult.NoneThere, client(Fake()).small("h"))
    }

    @Test
    fun theSwipesPreviewsAreThe500Fronts() {
        val fake =
            Fake(
                "$base/release-group/g/front-500" to redirect("https://archive.org/g-500.jpg"),
                "https://archive.org/g-500.jpg" to ok(),
                "$base/release/r/front-500" to redirect("https://archive.org/r-500.jpg"),
                "https://archive.org/r-500.jpg" to ok(byteArrayOf(4)),
            )
        val archive = client(fake)
        assertArrayEquals(picture, (archive.groupPreview("g") as FrontResult.Found).bytes)
        assertArrayEquals(byteArrayOf(4), (archive.releasePreview("r") as FrontResult.Found).bytes)
        assertEquals(FrontResult.NoneThere, archive.groupPreview("none"))
        assertEquals(
            FrontResult.TryLater("HTTP 503"),
            client(Fake("$base/release/x/front-500" to BytesReply(503, ByteArray(0))))
                .releasePreview("x"),
        )
    }

    @Test
    fun theFullFrontOfAReleaseIsFetchedForTheOwnersWrite() {
        val fake =
            Fake(
                "$base/release/r/front-1200" to redirect("https://archive.org/r-1200.jpg"),
                "https://archive.org/r-1200.jpg" to ok(),
            )
        assertArrayEquals(picture, (client(fake).full("release/r") as FrontResult.Found).bytes)
        assertEquals(FrontResult.NoneThere, client(Fake()).full("release-group/none"))
    }

    @Test
    fun aRedirectThatIsNoHttpsAddressIsNotFollowed() {
        val front = "$base/release-group/g/front-1200"
        val nowhere =
            listOf(
                "https://archive.org/a b.jpg",
                "http://archive.org/x.jpg",
                "ftp://archive.org/x.jpg",
                "file:///x.jpg",
            )
        for (location in nowhere) {
            val fake = Fake(front to redirect(location))
            assertEquals(
                location,
                FrontResult.TryLater("unusable answer: redirect"),
                client(fake).front("g", "r"),
            )
            assertEquals(listOf(front), fake.urls)
        }
    }
}
