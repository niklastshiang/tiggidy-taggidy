package ng.tshia.tiggidytaggidy.lyrics

import java.io.IOException
import kotlin.random.Random
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.core.Found
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The client's logic against a fake connection and a clock that only moves when it sleeps. */
class LrclibClientTest {
    private class Fake(val replies: MutableList<Any>) : LrclibHttp {
        val urls = mutableListOf<String>()
        val agents = mutableListOf<String>()
        val times = mutableListOf<Long>()
        var clock = { 0L }

        override fun get(url: String, userAgent: String): HttpReply {
            urls += url
            agents += userAgent
            times += clock()
            val next = replies.removeAt(0)
            if (next is IOException) throw next
            return next as HttpReply
        }
    }

    private var now = 10_000L
    private val sleeps = mutableListOf<Long>()
    private val sleeper = { ms: Long ->
        sleeps += ms
        now += ms
    }

    private fun client(fake: Fake, random: Random = Random(1)): LrclibClient {
        fake.clock = { now }
        return LrclibClient(fake, { now }, sleeper, random, userAgent = "UA/1")
    }

    private val record =
        """{"duration":180,"instrumental":false,"plainLyrics":"la","syncedLyrics":"[00:01.00] la"}"""
    private val plainOnly = """{"duration":180,"plainLyrics":"la","syncedLyrics":null}"""

    @Test
    fun aFoundSongIsOneGetRequest() {
        val fake = Fake(mutableListOf(HttpReply(200, record)))
        val result = client(fake).lookup("Song", "Band", "Album", 180_000, null)
        val found = (result as LookupResult.Answer).found as Found.Synced
        assertEquals("la", found.lines.single().text)
        assertEquals(
            "https://lrclib.net/api/get?track_name=Song&artist_name=Band&album_name=Album&duration=180",
            fake.urls.single(),
        )
        assertEquals(listOf("UA/1"), fake.agents)
    }

    @Test
    fun queryValuesAreEncodedAsUtf8() {
        val fake = Fake(mutableListOf(HttpReply(404, "{}"), HttpReply(200, "[]")))
        client(fake).lookup(" Über den Wolken ", "Reinhard & Mey", "50% =", 90_000, null)
        assertEquals(
            "https://lrclib.net/api/get?track_name=%C3%9Cber+den+Wolken&artist_name=Reinhard+%26+Mey" +
                "&album_name=50%25+%3D&duration=90",
            fake.urls[0],
        )
        assertEquals(
            "https://lrclib.net/api/search?track_name=%C3%9Cber+den+Wolken&artist_name=Reinhard+%26+Mey",
            fake.urls[1],
        )
    }

    @Test
    fun aBlankOrMissingAlbumIsLeftOut() {
        for (album in listOf(null, "", "  ")) {
            val fake = Fake(mutableListOf(HttpReply(200, plainOnly)))
            client(fake).lookup("S", "A", album, 180_000, null)
            assertEquals(
                "https://lrclib.net/api/get?track_name=S&artist_name=A&duration=180",
                fake.urls[0],
            )
        }
    }

    @Test
    fun theDurationIsRoundedAndClamped() {
        val seen =
            listOf(180_499L to 180, 180_500L to 181, 0L to 1, -5L to 1, 4_000_000L to 3600).map {
                (ms, _) ->
                val fake = Fake(mutableListOf(HttpReply(200, plainOnly)))
                client(fake).lookup("S", "A", null, ms, null)
                fake.urls[0].substringAfter("duration=").toInt()
            }
        assertEquals(listOf(180, 181, 1, 1, 3600), seen)
    }

    @Test
    fun withoutTitleOrArtistThereIsNoRequest() {
        val fake = Fake(mutableListOf())
        val client = client(fake)
        assertEquals(LookupResult.NoQuery, client.lookup(null, "A", null, 1000, null))
        assertEquals(LookupResult.NoQuery, client.lookup("S", null, null, 1000, null))
        assertEquals(LookupResult.NoQuery, client.lookup(" ", "A", null, 1000, null))
        assertEquals(LookupResult.NoQuery, client.lookup("S", "", null, 1000, null))
        assertTrue(fake.urls.isEmpty())
    }

    @Test
    fun a404GoesToSearchAndTheSearchRecordsAreChosen() {
        val search = """[{"duration":181,"plainLyrics":"x"},{"duration":180,"plainLyrics":"y"}]"""
        val fake = Fake(mutableListOf(HttpReply(404, "{}"), HttpReply(200, search)))
        val result = client(fake).lookup("S", "A", "B", 180_000, null)
        assertEquals(LookupResult.Answer(Found.Plain("y")), result)
        assertEquals(2, fake.urls.size)
    }

    @Test
    fun aGetAnswerWithNothingUsableAlsoGoesToSearch() {
        val fake = Fake(mutableListOf(HttpReply(200, """{"duration":180}"""), HttpReply(404, "{}")))
        assertEquals(
            LookupResult.Answer(Found.NotFound),
            client(fake).lookup("S", "A", null, 180_000, null),
        )
        assertEquals(2, fake.urls.size)
    }

    private fun version(title: String, seconds: Int, text: String) =
        """{"trackName":"$title","artistName":"Band","duration":$seconds,""" +
            """"plainLyrics":"$text","syncedLyrics":"[00:09.00] $text"}"""

    @Test
    fun whenNothingElseIsFoundAnotherVersionInTheSearchGivesItsTextWithoutARequestMore() {
        val search = "[${version("Song", 240, "far")},${version("Song (Extended Mix)", 200, "la")}]"
        val fake = Fake(mutableListOf(HttpReply(404, "{}"), HttpReply(200, search)))
        assertEquals(
            LookupResult.Answer(Found.OtherVersion("la")),
            client(fake).lookup("Song", "Band", null, 180_000, null),
        )
        assertEquals(2, fake.urls.size)
    }

    @Test
    fun aTitleWithAnAdditionIsAskedOnceMoreWithoutIt() {
        val found = HttpReply(200, "[${version("Song", 240, "la")}]")
        val fake = Fake(mutableListOf(HttpReply(404, "{}"), HttpReply(200, "[]"), found))
        assertEquals(
            LookupResult.Answer(Found.OtherVersion("la")),
            client(fake).lookup("Song (Radio Edit)", "Band", null, 180_000, null),
        )
        assertEquals(
            "https://lrclib.net/api/search?track_name=Song&artist_name=Band",
            fake.urls.last(),
        )
        assertEquals(3, fake.urls.size)
    }

    @Test
    fun aRemixIsNoOtherVersion() {
        val search = "[${version("Song (Some Remix)", 240, "la")}]"
        val fake = Fake(mutableListOf(HttpReply(404, "{}"), HttpReply(200, search)))
        assertEquals(
            LookupResult.Answer(Found.NotFound),
            client(fake).lookup("Song", "Band", null, 180_000, null),
        )
    }

    @Test
    fun aFailureOfTheLastSearchIsTryLater() {
        val fake =
            Fake(mutableListOf(HttpReply(404, "{}"), HttpReply(200, "[]"), HttpReply(502, "")))
        assertEquals(
            LookupResult.TryLater("HTTP 502", Found.NotFound),
            client(fake).lookup("Song (Radio Edit)", "Band", null, 180_000, null),
        )
    }

    @Test
    fun nothingInTheSearchIsNotFound() {
        val fake = Fake(mutableListOf(HttpReply(404, "{}"), HttpReply(200, "[]")))
        assertEquals(
            LookupResult.Answer(Found.NotFound),
            client(fake).lookup("S", "A", null, 180_000, null),
        )
    }

    @Test
    fun requestsAreHalfASecondApartAlsoAcrossLookups() {
        val fake =
            Fake(
                mutableListOf(
                    HttpReply(404, "{}"),
                    HttpReply(200, "[]"),
                    HttpReply(200, plainOnly),
                ),
            )
        val client = client(fake)
        client.lookup("S", "A", null, 180_000, null)
        now += 100
        client.lookup("S2", "A", null, 180_000, null)
        assertEquals(listOf(500L, 400L), sleeps)
        assertEquals(listOf(10_000L, 10_500L, 11_000L), fake.times)
    }

    @Test
    fun noSleepWhenEnoughTimePassed() {
        val fake = Fake(mutableListOf(HttpReply(200, plainOnly), HttpReply(200, plainOnly)))
        val client = client(fake)
        client.lookup("S", "A", null, 180_000, null)
        now += 500
        client.lookup("S", "A", null, 180_000, null)
        assertTrue(sleeps.isEmpty())
    }

    @Test
    fun a429WithRetryAfterClosesTheDoorWithJitter() {
        val fake = Fake(mutableListOf(HttpReply(429, "{}", "10"), HttpReply(200, plainOnly)))
        val client = client(fake, Random(7))
        val start = now
        val result = client.lookup("S", "A", null, 180_000, null)
        assertTrue(result is LookupResult.TryLater)
        assertEquals("429 Too Many Requests", (result as LookupResult.TryLater).reason)
        // Before the window ends: no request.
        now = start + 9_999
        assertTrue(client.lookup("S", "A", null, 180_000, null) is LookupResult.TryLater)
        assertEquals(1, fake.urls.size)
        // After the longest possible window (10 s plus 30 %): requests resume.
        now = start + 13_001
        assertTrue(client.lookup("S", "A", null, 180_000, null) is LookupResult.Answer)
        assertEquals(2, fake.urls.size)
    }

    private fun fixed(bits: Int) =
        object : Random() {
            override fun nextBits(bitCount: Int) = bits ushr (32 - bitCount)
        }

    @Test
    fun theWindowIsRetryAfterPlusUpToThirtyPercent() {
        assertEquals(100_000L, windowEnd(fixed(0), "100"))
        assertEquals(130_000L, windowEnd(fixed(-1), "100"))
        for (seed in 1..10) {
            val end = windowEnd(Random(seed), "100")
            assertTrue("window $end", end in 100_000L..130_000L)
        }
    }

    /** How long after the 429 the door stays closed, found by probing every second. */
    private fun windowEnd(random: Random, retryAfter: String?): Long {
        now = 0
        val fake = Fake(mutableListOf(HttpReply(429, "", retryAfter), HttpReply(200, plainOnly)))
        val client = client(fake, random)
        client.lookup("S", "A", null, 180_000, null)
        var t = 0L
        while (true) {
            now = t
            if (client.lookup("S", "A", null, 180_000, null) is LookupResult.Answer) return t
            t += 1000
        }
    }

    @Test
    fun a429WithoutAUsableRetryAfterWaitsAboutAMinute() {
        for (header in listOf(null, "soon", "Wed, 21 Oct 2026 07:28:00 GMT", "")) {
            val end = windowEnd(Random(3), header)
            assertTrue("$header: $end", end in 60_000L..78_000L)
        }
    }

    @Test
    fun aHugeRetryAfterIsCappedAtAnHour() {
        val end = windowEnd(Random(3), "999999999")
        assertTrue("capped: $end", end in 3_600_000L..4_680_000L)
    }

    @Test
    fun serverErrorsAreTryLater() {
        for (status in listOf(500, 503)) {
            val fake = Fake(mutableListOf(HttpReply(status, "oops")))
            assertEquals(
                LookupResult.TryLater("HTTP $status"),
                client(fake).lookup("S", "A", null, 180_000, null),
            )
        }
    }

    @Test
    fun aStatusThatSaysSomethingAboutThisSongsRequestIsNothingFound() {
        for (status in listOf(400, 408, 414, 302)) {
            val fake = Fake(mutableListOf(HttpReply(status, "no")))
            assertEquals(
                "$status",
                LookupResult.Answer(Found.NotFound),
                client(fake).lookup("S", "A", null, 180_000, null),
            )
            // The same request would meet the same answer: no search follows.
            assertEquals("$status", 1, fake.urls.size)
        }
    }

    @Test
    fun anOtherStatusOfTheSearchIsNothingFound() {
        val fake = Fake(mutableListOf(HttpReply(404, "{}"), HttpReply(400, "no")))
        assertEquals(
            LookupResult.Answer(Found.NotFound),
            client(fake).lookup("S", "A", null, 180_000, null),
        )
    }

    @Test
    fun aFailingSearchIsTryLater() {
        val fake = Fake(mutableListOf(HttpReply(404, "{}"), HttpReply(502, "")))
        assertEquals(
            LookupResult.TryLater("HTTP 502"),
            client(fake).lookup("S", "A", null, 180_000, null),
        )
    }

    @Test
    fun aNetworkFailureIsTryLaterAndTheNextLookupMayGoOn() {
        val fake = Fake(mutableListOf(IOException("no route"), HttpReply(200, plainOnly)))
        val client = client(fake)
        assertEquals(
            LookupResult.TryLater("network: no route"),
            client.lookup("S", "A", null, 180_000, null),
        )
        assertTrue(client.lookup("S", "A", null, 180_000, null) is LookupResult.Answer)
        assertEquals(listOf(500L), sleeps)
    }

    @Test
    fun aNetworkFailureWithoutAMessageNamesItsClass() {
        val fake = Fake(mutableListOf(IOException()))
        assertEquals(
            LookupResult.TryLater("network: IOException"),
            client(fake).lookup("S", "A", null, 180_000, null),
        )
    }

    @Test
    fun theUserAgentNamesTheAppTheCoreVersionAndTheProject() {
        assertEquals(
            "Tiggidy-Taggidy/${BuildConfig.VERSION_NAME} (https://github.com/niklastshiang/tiggidy-taggidy)",
            lrclibUserAgent(),
        )
    }

    @Test
    fun theDefaultsWork() {
        val fake = Fake(mutableListOf(HttpReply(200, plainOnly)))
        val result = LrclibClient(fake).lookup("S", "A", null, 180_000, null)
        assertEquals(LookupResult.Answer(Found.Plain("la")), result)
        assertEquals(lrclibUserAgent(), fake.agents.single())
    }
}
