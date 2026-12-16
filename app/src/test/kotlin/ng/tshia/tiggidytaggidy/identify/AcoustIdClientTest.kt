package ng.tshia.tiggidytaggidy.identify

import java.io.IOException
import ng.tshia.tiggidytaggidy.lyrics.HttpReply
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The AcoustID client against a fake connection (SPEC-identify rules 4, 7, 9, decision 2). */
@RunWith(RobolectricTestRunner::class)
class AcoustIdClientTest {
    private val clock = TestClock()

    private fun client(fake: FakeService, pacer: Pacer = clock.pacer(500)): AcoustIdClient {
        fake.clock = { clock.now }
        return AcoustIdClient("app-key", fake, pacer, clock.sleep, userAgent = "UA/1")
    }

    private val ok = """{"status":"ok","results":[]}"""

    private fun error(code: Int) = """{"status":"error","error":{"code":$code,"message":"m"}}"""

    @Test
    fun aLookupIsAPostWithTheKeysAsHeaders() {
        val fake = FakeService(HttpReply(200, ok))
        val result = client(fake).lookup("AQAA+/x=", 180, userKey = "user-key")
        assertEquals(AcoustIdResult.Answer(ok), result)
        val request = fake.requests.single()
        assertEquals("https://api.acoustid.org/v2/lookup", request.url)
        assertEquals("app-key", request.headers["Acoustid-App-Key"])
        assertEquals("user-key", request.headers["Acoustid-User-Key"])
        assertEquals("UA/1", request.headers["User-Agent"])
        assertEquals(
            "format=json&meta=recordings+sources+releasegroups+releases+tracks&duration=180" +
                "&fingerprint=AQAA%2B%2Fx%3D",
            request.form,
        )
    }

    @Test
    fun withoutAUserKeyThereIsNoUserHeader() {
        val fake = FakeService(HttpReply(200, ok))
        client(fake).lookup("AQAA", 180, userKey = null)
        assertNull(fake.requests.single().headers["Acoustid-User-Key"])
    }

    @Test
    fun error21SaysAUserKeyIsNeeded() {
        val result = client(FakeService(HttpReply(400, error(21)))).lookup("AQAA", 180, null)
        assertEquals(AcoustIdResult.UserKeyRequired, result)
    }

    @Test
    fun error6SaysTheUserKeyIsNotAccepted() {
        // AcoustID's answer to a made-up user key, asked on 2026-12-06 (SPEC-identify).
        val result = client(FakeService(HttpReply(400, error(6)))).lookup("AQAA", 180, "gone")
        assertEquals(AcoustIdResult.UserKeyRefused, result)
    }

    @Test
    fun a429WaitsForRetryAfterOnceAndAsksAgain() {
        val fake = FakeService(HttpReply(429, error(14), "3"), HttpReply(200, ok))
        val result = client(fake).lookup("AQAA", 180, null)
        assertEquals(AcoustIdResult.Answer(ok), result)
        assertTrue(fake.times[1] - fake.times[0] >= 3000)
    }

    @Test
    fun a429WithoutRetryAfterWaitsFiveSeconds() {
        val fake = FakeService(HttpReply(429, error(14)), HttpReply(200, ok))
        client(fake).lookup("AQAA", 180, null)
        assertTrue(fake.times[1] - fake.times[0] >= 5000)
    }

    @Test
    fun aSecond429EndsTheRunForNow() {
        val fake = FakeService(HttpReply(429, error(14), "1"), HttpReply(429, error(14), "1"))
        val result = client(fake).lookup("AQAA", 180, null)
        assertTrue(result is AcoustIdResult.TryLater)
        assertEquals(2, fake.requests.size)
    }

    @Test
    fun theReasonOfARefusalCarriesTheRetryAfterThatDoesNotFit() {
        val fake = FakeService(HttpReply(429, error(14), "900"), HttpReply(429, error(14), "900"))
        val result = client(fake).lookup("AQAA", 180, null)
        assertEquals(
            AcoustIdResult.TryLater("AcoustID error 14 (HTTP 429) (Retry-After 900 s)"),
            result,
        )
    }

    @Test
    fun twoRequestsAreHalfASecondApart() {
        val fake = FakeService(HttpReply(200, ok), HttpReply(200, ok))
        val client = client(fake)
        client.lookup("AQAA", 180, null)
        client.lookup("AQAA", 180, null)
        assertTrue(fake.times[1] - fake.times[0] >= 500)
    }

    @Test
    fun aRequestAcoustIdWillNeverTakeIsRefusedNotTriedLater() {
        // Review of release 3, finding 2: an invalid fingerprint (3) or app key (4) was asked
        // about again in every run, and no song behind it was worked on.
        for (code in listOf(3, 4)) {
            val result = client(FakeService(HttpReply(400, error(code)))).lookup("AQAA", 180, "u")
            assertEquals(AcoustIdResult.Refused("AcoustID error $code (HTTP 400)"), result)
        }
    }

    @Test
    fun otherFailuresEndTheRunForNow() {
        val replies =
            listOf(
                HttpReply(400, "<html>"),
                HttpReply(502, ""),
                HttpReply(500, error(5)),
                HttpReply(200, "<html>"),
            )
        for (reply in replies) {
            val result = client(FakeService(reply)).lookup("AQAA", 180, null)
            assertTrue("${reply.status}", result is AcoustIdResult.TryLater)
        }
        val offline = client(FakeService(IOException("down"))).lookup("AQAA", 180, null)
        assertEquals(AcoustIdResult.TryLater("network: down"), offline)
    }

    @Test
    fun aLinkIsRequestedForThisDevice() {
        val body =
            """{"status":"ok","user":{"apikey":"UzBdV3X80J","link":{"code":"WT14-9E3S",
            "url":"https://acoustid.org/link?code=WT14-9E3S",
            "expires":"2026-12-01T12:15:00+00:00"}}}"""
        val fake = FakeService(HttpReply(200, body))
        val result = client(fake).requestLink("Pixel 9")
        assertEquals(
            LinkResult.Link(
                userKey = "UzBdV3X80J",
                url = "https://acoustid.org/link?code=WT14-9E3S",
                code = "WT14-9E3S",
                expires = "2026-12-01T12:15:00+00:00",
            ),
            result,
        )
        val request = fake.requests.single()
        assertEquals(
            "https://api.acoustid.org/v2/user/request_link?format=json&device=Pixel+9",
            request.url,
        )
        assertEquals("app-key", request.headers["Acoustid-App-Key"])
        assertNull(request.form)
    }

    @Test
    fun aLinkAnswerWithoutAKeyIsNoLink() {
        val result = client(FakeService(HttpReply(200, """{"status":"ok"}"""))).requestLink("d")
        assertTrue(result is LinkResult.TryLater)
    }

    @Test
    fun theLinkStatusIsReadForEachState() {
        val states =
            mapOf(
                "pending" to KeyState.PENDING,
                "approved" to KeyState.APPROVED,
                "declined" to KeyState.DECLINED,
                "expired" to KeyState.EXPIRED,
                "revoked" to KeyState.REVOKED,
                "unknown" to KeyState.UNKNOWN,
                "something new" to KeyState.UNKNOWN,
            )
        for ((text, state) in states) {
            val body = """{"status":"ok","key":{"state":"$text","expires":"x"}}"""
            val fake = FakeService(HttpReply(200, body))
            assertEquals(text, LinkStatusResult.State(state), client(fake).linkStatus("user-key"))
            val request = fake.requests.single()
            assertEquals("https://api.acoustid.org/v2/user/link_status?format=json", request.url)
            assertEquals("user-key", request.headers["Acoustid-User-Key"])
        }
    }

    @Test
    fun aLinkStatusThatCannotBeReadIsAskedAgainLater() {
        val result = client(FakeService(HttpReply(503, ""))).linkStatus("user-key")
        assertTrue(result is LinkStatusResult.TryLater)
    }
}
