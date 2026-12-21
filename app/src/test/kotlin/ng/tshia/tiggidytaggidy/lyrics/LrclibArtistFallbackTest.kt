package ng.tshia.tiggidytaggidy.lyrics

import java.io.IOException
import kotlin.random.Random
import ng.tshia.tiggidytaggidy.core.Found
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The requests with one artist name after the whole tag brought no synced lyrics
 * (SPEC-lyrics-artist-fallback, lyrics-15), against a fake connection and a clock that only moves
 * when the client sleeps. No test touches the network.
 */
class LrclibArtistFallbackTest {
    private class Fake(val replies: MutableList<Any>) : LrclibHttp {
        val urls = mutableListOf<String>()
        val agents = mutableListOf<String>()
        val times = mutableListOf<Long>()
        var clock = { 0L }

        override fun get(url: String, userAgent: String): HttpReply {
            urls += url
            agents += userAgent
            times += clock()
            check(replies.isNotEmpty()) { "an unexpected request: ${url}" }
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

    private fun client(fake: Fake): LrclibClient {
        fake.clock = { now }
        return LrclibClient(fake, { now }, sleeper, Random(1), userAgent = "UA/1")
    }

    private fun record(
        seconds: Double = 186.0,
        synced: String? = null,
        plain: String? = null,
        instrumental: Boolean = false,
        track: String = "S",
        artist: String = "Duo A",
    ): String {
        fun text(value: String?) = value?.let { "\"${it}\"" }
        return """{"trackName":"${track}","artistName":"${artist}","duration":${seconds},""" +
            """"instrumental":${instrumental},""" +
            """"plainLyrics":${text(plain)},"syncedLyrics":${text(synced)}}"""
    }

    private val goNutsPlain = record(184.0, plain = "one\\ntwo")
    private val matstubsSynced = syncedBy("Matstubs", "Go Nuts!")

    private fun syncedBy(artist: String, track: String = "S") =
        record(186.0, synced = "[00:01.00] one\\n[00:03.00] two", track = track, artist = artist)

    private val searchBase = "https://lrclib.net/api/search?track_name=Go+Nuts%21&artist_name="

    private fun goNuts(client: LrclibClient) =
        client.lookup("Go Nuts!", "Matstubs, Chain\$aw Huey", "Sonder", 185_977, "Matstubs")

    private fun lookup(
        fake: Fake,
        artist: String = "Duo A, Guest",
        albumArtist: String? = null,
    ) = client(fake).lookup("S", artist, null, 186_000, albumArtist)

    private fun answer(result: LookupResult) = (result as LookupResult.Answer).found

    private val nothing = HttpReply(200, "[]")
    private val notFound = HttpReply(404, "{}")

    private fun one(vararg records: String) = HttpReply(200, records.joinToString(",", "[", "]"))

    @Test
    fun theCaseOfGoNutsAsksMatstubsAloneAndTakesItsSyncedLyrics() {
        val fake = Fake(mutableListOf(HttpReply(200, goNutsPlain), one(matstubsSynced)))
        val found = answer(goNuts(client(fake))) as Found.Synced
        assertEquals(listOf("one", "two"), found.lines.map { it.text })
        assertEquals(
            listOf(
                "https://lrclib.net/api/get?track_name=Go+Nuts%21&artist_name=Matstubs%2C+Chain%24aw+Huey" +
                    "&album_name=Sonder&duration=186",
                searchBase + "Matstubs",
            ),
            fake.urls,
        )
    }

    @Test
    fun theFurtherRequestIsASearchWithTheTrackAndTheOneName() {
        val fake = Fake(mutableListOf(notFound, nothing, nothing))
        lookup(fake)
        assertEquals(
            "https://lrclib.net/api/search?track_name=S&artist_name=Duo+A",
            fake.urls.last(),
        )
    }

    @Test
    fun noFurtherRequestAfterSyncedLyricsOfTheWholeTag() {
        val fake = Fake(mutableListOf(HttpReply(200, matstubsSynced)))
        assertTrue(answer(lookup(fake, albumArtist = "Duo")) is Found.Synced)
        assertEquals(1, fake.urls.size)
    }

    @Test
    fun noFurtherRequestAfterTheInstrumentalMarkerOfTheWholeTag() {
        val fake = Fake(mutableListOf(HttpReply(200, record(instrumental = true))))
        assertEquals(Found.Instrumental, answer(lookup(fake, albumArtist = "Duo")))
        assertEquals(1, fake.urls.size)
    }

    @Test
    fun noFurtherRequestAfterATryLaterOfTheWholeTag() {
        for (reply in
            listOf<Any>(HttpReply(503, ""), HttpReply(429, "", "5"), IOException("down"))) {
            val fake = Fake(mutableListOf(reply))
            assertTrue(lookup(fake, albumArtist = "Duo") is LookupResult.TryLater)
            assertEquals(1, fake.urls.size)
        }
    }

    @Test
    fun noFurtherRequestWhenNoNameDiffersFromTheWholeTag() {
        val fake = Fake(mutableListOf(notFound, nothing))
        assertEquals(Found.NotFound, answer(lookup(fake, artist = "Band", albumArtist = " BAND ")))
        assertEquals(2, fake.urls.size)
    }

    @Test
    fun noFurtherRequestForAVariousArtistsAlbumArtist() {
        val fake = Fake(mutableListOf(notFound, nothing))
        lookup(fake, artist = "Band", albumArtist = "Various Artists")
        assertEquals(2, fake.urls.size)
    }

    @Test
    fun theAlbumArtistIsAskedBeforeTheFirstNameAndAtMostTwoAreAsked() {
        val fake = Fake(mutableListOf(notFound, nothing, nothing, nothing))
        assertEquals(Found.NotFound, answer(lookup(fake, "A, B, C, D", "E")))
        assertEquals(
            listOf(
                "https://lrclib.net/api/search?track_name=S&artist_name=E",
                "https://lrclib.net/api/search?track_name=S&artist_name=A",
            ),
            fake.urls.drop(2),
        )
        assertEquals(4, fake.urls.size)
    }

    @Test
    fun theFirstSyncedAnswerEndsTheAsking() {
        val fake = Fake(mutableListOf(HttpReply(200, goNutsPlain), one(syncedBy("E"))))
        assertTrue(answer(lookup(fake, "A, B", "E")) is Found.Synced)
        assertEquals(2, fake.urls.size)
    }

    @Test
    fun syncedLyricsOfASecondFurtherRequestWinOverPlainOnesOfTheWholeTag() {
        val fake = Fake(mutableListOf(HttpReply(200, goNutsPlain), nothing, one(syncedBy("A"))))
        assertTrue(answer(lookup(fake, "A, B", "E")) is Found.Synced)
        assertEquals(3, fake.urls.size)
    }

    @Test
    fun theTableWholeTagNothing() {
        fun run(vararg further: Any): LookupResult =
            lookup(Fake(mutableListOf(notFound, nothing, *further)))
        assertEquals(LookupResult.Answer(Found.NotFound), run(nothing))
        assertEquals(LookupResult.Answer(Found.Plain("p")), run(one(record(plain = "p"))))
        assertTrue(answer(run(one(syncedBy("Duo A")))) is Found.Synced)
        assertEquals(
            LookupResult.Answer(Found.Instrumental),
            run(one(record(instrumental = true))),
        )
        assertEquals(LookupResult.TryLater("HTTP 503", Found.NotFound), run(HttpReply(503, "")))
        assertEquals(LookupResult.TryLater("network: x", Found.NotFound), run(IOException("x")))
        assertEquals(
            LookupResult.TryLater("429 Too Many Requests", Found.NotFound),
            run(HttpReply(429, "", "5")),
        )
        assertEquals(LookupResult.Answer(Found.NotFound), run(notFound))
        // Any other status says something about that request only.
        assertEquals(LookupResult.Answer(Found.NotFound), run(HttpReply(400, "no")))
    }

    @Test
    fun theTableWholeTagPlain() {
        fun run(vararg further: Any): LookupResult =
            lookup(Fake(mutableListOf(HttpReply(200, goNutsPlain), *further)))
        val whole = LookupResult.Answer(Found.Plain("one\ntwo"))
        assertEquals(whole, run(nothing))
        assertEquals(whole, run(notFound))
        assertEquals(whole, run(one(record(plain = "other"))))
        assertTrue(answer(run(one(syncedBy("Duo A")))) is Found.Synced)
        assertEquals(whole, run(one(record(instrumental = true))))
        // A failure of the further request is "try later": the plain lyrics are found again.
        assertEquals(
            LookupResult.TryLater("HTTP 503", Found.Plain("one\ntwo")),
            run(HttpReply(503, "")),
        )
        assertEquals(
            LookupResult.TryLater("network: x", Found.Plain("one\ntwo")),
            run(IOException("x")),
        )
        assertEquals(
            LookupResult.TryLater("429 Too Many Requests", Found.Plain("one\ntwo")),
            run(HttpReply(429, "", "5")),
        )
        // Any other status is no failure: the plain lyrics stay.
        assertEquals(whole, run(HttpReply(400, "no")))
    }

    @Test
    fun aFailureOfTheFirstFurtherRequestMeansNoMoreRequests() {
        val fake = Fake(mutableListOf(HttpReply(200, goNutsPlain), HttpReply(503, "")))
        assertEquals(
            LookupResult.TryLater("HTTP 503", Found.Plain("one\ntwo")),
            lookup(fake, "A, B", "E"),
        )
        assertEquals(2, fake.urls.size)
    }

    @Test
    fun nothingThenAFailureOfTheSecondFurtherRequestIsTryLater() {
        val fake = Fake(mutableListOf(notFound, nothing, nothing, HttpReply(502, "")))
        assertEquals(LookupResult.TryLater("HTTP 502", Found.NotFound), lookup(fake, "A, B", "E"))
        assertEquals(4, fake.urls.size)
    }

    @Test
    fun plainThenAFailureOfTheSecondFurtherRequestIsTryLater() {
        val fake =
            Fake(
                mutableListOf(
                    notFound,
                    nothing,
                    one(record(plain = "p", artist = "E")),
                    IOException("x"),
                ),
            )
        assertEquals(LookupResult.TryLater("network: x", Found.NotFound), lookup(fake, "A, B", "E"))
    }

    @Test
    fun anInstrumentalFlagAndAFailureOfTheOtherFurtherRequestIsTryLaterInBothOrders() {
        val instrumental = one(record(instrumental = true, artist = "E"))
        val first = Fake(mutableListOf(notFound, nothing, instrumental, HttpReply(503, "")))
        assertEquals(LookupResult.TryLater("HTTP 503", Found.NotFound), lookup(first, "A, B", "E"))
        assertEquals(4, first.urls.size)
        val second = Fake(mutableListOf(notFound, nothing, HttpReply(503, ""), instrumental))
        assertEquals(LookupResult.TryLater("HTTP 503", Found.NotFound), lookup(second, "A, B", "E"))
        assertEquals(3, second.urls.size)
    }

    @Test
    fun anInstrumentalFlagAloneIsTakenWhenEveryFurtherRequestAnswered() {
        val fake =
            Fake(
                mutableListOf(
                    notFound,
                    nothing,
                    one(record(instrumental = true, artist = "E")),
                    nothing,
                ),
            )
        assertEquals(LookupResult.Answer(Found.Instrumental), lookup(fake, "A, B", "E"))
    }

    @Test
    fun aRecordOfAnotherArtistOrTitleInAFurtherAnswerIsNotTaken() {
        val other = one(syncedBy("Somebody Else"), syncedBy("Duo A", track = "Other Song"))
        assertEquals(
            LookupResult.Answer(Found.NotFound),
            lookup(Fake(mutableListOf(notFound, nothing, other))),
        )
    }

    @Test
    fun a400Or414OfGetCountsAsNothingAndTheFurtherRequestsFollow() {
        for (status in listOf(400, 414)) {
            val fake = Fake(mutableListOf(HttpReply(status, "no"), one(syncedBy("Duo A"))))
            assertTrue("$status", answer(lookup(fake)) is Found.Synced)
            assertEquals(
                "$status",
                listOf("https://lrclib.net/api/search?track_name=S&artist_name=Duo+A"),
                fake.urls.drop(1),
            )
        }
    }

    @Test
    fun instrumentalOfOneFurtherRequestGivesWayToAnythingFoundLater() {
        val fake =
            Fake(
                mutableListOf(
                    notFound,
                    nothing,
                    one(record(instrumental = true, artist = "E")),
                    one(syncedBy("A")),
                ),
            )
        assertTrue(answer(lookup(fake, "A, B", "E")) is Found.Synced)
    }

    @Test
    fun a429OfAFurtherRequestIsTryLaterAndClosesTheDoorForTheNextLookup() {
        val fake = Fake(mutableListOf(HttpReply(200, goNutsPlain), HttpReply(429, "", "10")))
        val client = client(fake)
        assertEquals(
            LookupResult.TryLater("429 Too Many Requests", Found.Plain("one\ntwo")),
            client.lookup("S", "A, B", null, 186_000, null),
        )
        assertTrue(client.lookup("S2", "A, B", null, 186_000, null) is LookupResult.TryLater)
        // The second request of the first lookup was the further one, the 429 came to it.
        assertEquals("https://lrclib.net/api/search?track_name=S&artist_name=A", fake.urls[1])
        assertEquals(2, fake.urls.size)
    }

    @Test
    fun theFurtherRequestsAreAsPoliteAsTheOthers() {
        val fake = Fake(mutableListOf(notFound, nothing, nothing, nothing))
        lookup(fake, "A, B", "E")
        assertEquals(List(4) { "UA/1" }, fake.agents)
        assertEquals(listOf(10_000L, 10_500L, 11_000L, 11_500L), fake.times)
        assertEquals(listOf(500L, 500L, 500L), sleeps)
    }

    @Test
    fun aFailureOfTheWholeTagCarriesNoWholeResult() {
        for (reply in
            listOf<Any>(HttpReply(503, ""), HttpReply(429, "", "5"), IOException("down"))) {
            val failed =
                lookup(Fake(mutableListOf(reply)), albumArtist = "Duo") as LookupResult.TryLater
            assertEquals(null, failed.whole)
        }
        // The second request of the whole tag, the search, failing is a failure of the whole tag
        // too.
        val search = lookup(Fake(mutableListOf(notFound, HttpReply(503, ""))), albumArtist = "Duo")
        assertEquals(null, (search as LookupResult.TryLater).whole)
    }

    @Test
    fun aFailureOfAFurtherRequestCarriesTheWholeTagsResultPlainOrNothing() {
        val instrumental = HttpReply(200, record(instrumental = true))
        // The instrumental marker of the whole tag ends the asking: no further request at all.
        val ended = lookup(Fake(mutableListOf(instrumental)), "A, B", "E")
        assertEquals(LookupResult.Answer(Found.Instrumental), ended)
        val plain =
            lookup(
                Fake(mutableListOf(HttpReply(200, goNutsPlain), nothing, IOException("x"))),
                "A, B",
                "E",
            )
        assertEquals(Found.Plain("one\ntwo"), (plain as LookupResult.TryLater).whole)
        val none =
            lookup(Fake(mutableListOf(notFound, nothing, nothing, HttpReply(500, ""))), "A, B", "E")
        assertEquals(Found.NotFound, (none as LookupResult.TryLater).whole)
    }
}
