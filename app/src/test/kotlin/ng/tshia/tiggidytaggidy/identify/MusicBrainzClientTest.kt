package ng.tshia.tiggidytaggidy.identify

import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import ng.tshia.tiggidytaggidy.core.Choice
import ng.tshia.tiggidytaggidy.core.SongClues
import ng.tshia.tiggidytaggidy.core.Suggestion
import ng.tshia.tiggidytaggidy.core.SuggestionKind
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.core.suggestionQuery
import ng.tshia.tiggidytaggidy.lyrics.HttpReply
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The MusicBrainz client against a fake connection (SPEC-identify rules 1, 5, 7 and 9). */
class MusicBrainzClientTest {
    private val clock = TestClock()

    private fun client(
        fake: FakeService,
        pacer: Pacer = clock.pacer(1000),
        gentle: () -> Boolean = { false },
    ): MusicBrainzClient {
        fake.clock = { clock.now }
        return MusicBrainzClient(fake, pacer, clock.sleep, userAgent = "UA/1", gentle = gentle)
    }

    private val clues = SongClues("Song", "A & B", null, 200_000u, "song.mp3")

    private val answer =
        """
        {"recordings":[{"id":"r1","title":"Song","length":200000,
          "artist-credit":[{"artist":{"id":"a"},"name":"A & B"}],
          "releases":[{"id":"x","title":"LP","date":"1990","status":"Official",
            "release-group":{"id":"g","primary-type":"Album"},
            "media":[{"format":"CD","track-offset":0}]}]}]}
        """
            .trimIndent()

    @Test
    fun aSearchIsOneGetWithTheQueryEncodedAndTheUserAgent() {
        val fake = FakeService(HttpReply(200, answer))
        client(fake).search(clues)
        val request = fake.requests.single()
        val query = "recording:\"Song\" AND artist:\"A & B\" AND dur:[197000 TO 203000]"
        assertEquals(
            "https://musicbrainz.org/ws/2/recording?query=" +
                URLEncoder.encode(query, Charsets.UTF_8) +
                "&limit=25&fmt=json",
            request.url,
        )
        assertEquals("UA/1", request.headers["User-Agent"])
        assertEquals("application/json", request.headers["Accept"])
        assertEquals(null, request.form)
    }

    @Test
    fun theAnswerIsChosenFrom() {
        val result = client(FakeService(HttpReply(200, answer))).search(clues)
        val choice = (result as SearchResult.Answer).choice
        assertEquals("LP", (choice as Choice.Match).identity.release?.title)
    }

    /** AcoustID heard [recording] at [seconds] with [score]. */
    private fun heard(recording: String, seconds: Int = 200, score: Double = 0.95) =
        """
        {"status":"ok","results":[{"id":"t","score":$score,"recordings":[{"id":"$recording",
          "title":"Other","duration":$seconds,"artists":[{"id":"o","name":"Other Band"}],
          "releasegroups":[{"id":"h","type":"Album","title":"Heard LP","releases":[{"id":"y",
            "title":"Heard LP","date":{"year":2001},
            "mediums":[{"format":"CD","tracks":[{"position":4}]}]}]}]}]}]}
        """
            .trimIndent()

    @Test
    fun withWhatAcoustIdHeardTheTagsAndTheSoundAgreeing() {
        val result = client(FakeService(HttpReply(200, answer))).search(clues, heard("r1"))
        val identity = ((result as SearchResult.Answer).choice as Choice.Match).identity
        assertEquals(Via.BOTH, identity.via)
        assertEquals("LP", identity.release?.title)
    }

    @Test
    fun withWhatAcoustIdHeardTheTagsAndTheSoundDisagreeing() {
        val result = client(FakeService(HttpReply(200, answer))).search(clues, heard("r2"))
        assertTrue((result as SearchResult.Answer).choice is Choice.Unsure)
    }

    @Test
    fun withWhatAcoustIdHeardAndNothingToSearchByTheSoundDecidesWithoutARequest() {
        val fake = FakeService()
        val bare = SongClues(null, null, null, 200_000u, "x.mp3")
        val result = client(fake).search(bare, heard("r2"))
        val identity = ((result as SearchResult.Answer).choice as Choice.Match).identity
        assertEquals(Via.FINGERPRINT, identity.via)
        assertEquals("Heard LP", identity.release?.title)
        assertEquals(0, fake.requests.size)
    }

    @Test
    fun anAcoustIdAnswerThatDoesNotParseEndsTheRunForNow() {
        val result = client(FakeService(HttpReply(200, answer))).search(clues, "{}")
        assertTrue(result is SearchResult.TryLater)
    }

    @Test
    fun withoutATitleNothingIsAsked() {
        val fake = FakeService()
        val result = client(fake).search(SongClues(null, null, null, null, "x.mp3"))
        assertEquals(SearchResult.NoQuery, result)
        assertEquals(0, fake.requests.size)
    }

    @Test
    fun twoSearchesAreASecondApartAlsoFromTwoClients() {
        val pacer = clock.pacer(1000)
        val fake = FakeService(HttpReply(200, answer), HttpReply(200, answer))
        client(fake, pacer).search(clues)
        client(fake, pacer).search(clues)
        assertTrue(fake.times[1] - fake.times[0] >= 1000)
    }

    /** [count] refusals. */
    private fun refusals(count: Int) = Array<Any>(count) { HttpReply(503, "") }

    @Test
    fun a503WaitsFiveSecondsAndAsksAgain() {
        val fake = FakeService(*refusals(1), HttpReply(200, answer))
        val result = client(fake).search(clues)
        assertTrue(result is SearchResult.Answer)
        assertEquals(listOf(5_000L), clock.sleeps)
        assertEquals(2, fake.requests.size)
    }

    @Test
    fun a503IsAskedAgainFiveTimesWithGrowingWaits() {
        val fake = FakeService(*refusals(5), HttpReply(200, answer))
        val result = client(fake).search(clues)
        assertTrue(result is SearchResult.Answer)
        assertEquals(listOf(5_000L, 10_000L, 20_000L, 40_000L, 60_000L), clock.sleeps)
        assertEquals(1, fake.requests.distinct().size)
    }

    @Test
    fun theSixth503EndsTheRunForNow() {
        val fake = FakeService(*refusals(6))
        assertEquals(SearchResult.TryLater("HTTP 503"), client(fake).search(clues))
        assertEquals(6, fake.requests.size)
        assertEquals(135_000L, clock.sleeps.sum())
    }

    @Test
    fun aRetryAfterLongerThanTheNextWaitIsWaitedForAndTheWaitsStayWithin135Seconds() {
        val fake = FakeService(HttpReply(503, "", "100"), *refusals(5))
        assertEquals(SearchResult.TryLater("HTTP 503"), client(fake).search(clues))
        // 100 s instead of 5 s, then 10 s and 20 s; the 40 s that follow would pass 135 s.
        assertEquals(listOf(100_000L, 10_000L, 20_000L), clock.sleeps)
        assertEquals(4, fake.requests.size)
    }

    @Test
    fun aRetryAfterThatDoesNotFitIsNotWaitedForAndEndsTheAsking() {
        val fake = FakeService(HttpReply(503, "", "600"), *refusals(5))
        // The reason carries what the service said, so that the breaker keeps the door closed
        // that long (SPEC-pipeline, "A service that does not answer").
        assertEquals(
            SearchResult.TryLater("HTTP 503 (Retry-After 600 s)"),
            client(fake).search(clues),
        )
        assertEquals(emptyList<Long>(), clock.sleeps)
        assertEquals(1, fake.requests.size)
    }

    @Test
    fun aProbeIsOneRequestWithoutTheWaitsOfA503() {
        val fake = FakeService(*refusals(6))
        assertEquals(
            SearchResult.TryLater("HTTP 503"),
            client(fake, gentle = { true }).search(clues),
        )
        assertEquals(1, fake.requests.size)
        assertEquals(emptyList<Long>(), clock.sleeps)
    }

    @Test
    fun aProbeThatIsTakenIsAnAnswerLikeAnyOther() {
        val fake = FakeService(HttpReply(200, answer))
        assertTrue(client(fake, gentle = { true }).search(clues) is SearchResult.Answer)
    }

    @Test
    fun theOneMoreSearchIsAProbeToo() {
        val fake = FakeService(*refusals(6))
        assertTrue(client(fake, gentle = { true }).suggest(clues) is SuggestResult.TryLater)
        assertEquals(1, fake.requests.size)
    }

    @Test
    fun aRetryAfterShorterThanTheWaitOrNoNumberChangesNothing() {
        val fake =
            FakeService(HttpReply(503, "", "1"), HttpReply(503, "", "soon"), HttpReply(200, answer))
        assertTrue(client(fake).search(clues) is SearchResult.Answer)
        assertEquals(listOf(5_000L, 10_000L), clock.sleeps)
    }

    @Test
    fun anotherFailureAfterA503EndsTheRunWithoutMoreWaits() {
        val fake = FakeService(*refusals(1), HttpReply(500, ""))
        assertEquals(SearchResult.TryLater("HTTP 500"), client(fake).search(clues))
        assertEquals(listOf(5_000L), clock.sleeps)
    }

    @Test
    fun aNetworkFailureEndsTheRunForNow() {
        val result = client(FakeService(IOException("no route"))).search(clues)
        assertEquals(SearchResult.TryLater("network: no route"), result)
    }

    @Test
    fun anAnswerThatDoesNotParseEndsTheRunForNow() {
        val result = client(FakeService(HttpReply(200, "<html>"))).search(clues)
        assertTrue(result is SearchResult.TryLater)
    }

    @Test
    fun anyOtherStatusEndsTheRunForNow() {
        val result = client(FakeService(HttpReply(403, "{}"))).search(clues)
        assertEquals(SearchResult.TryLater("HTTP 403"), result)
    }

    @Test
    fun aSearchMusicBrainzWillNeverTakeIsNotFoundAndTheSoundStillCounts() {
        // Review of release 3, finding 2: a title of 2,800 characters is answered with 414.
        for (status in listOf(400, 413, 414, 431)) {
            val byText = client(FakeService(HttpReply(status, ""))).search(clues)
            assertEquals(SearchResult.Answer(Choice.NotFound), byText)
            val heard = client(FakeService(HttpReply(status, ""))).search(clues, heard("r2"))
            val identity = ((heard as SearchResult.Answer).choice as Choice.Match).identity
            assertEquals(Via.FINGERPRINT, identity.via)
        }
    }

    // ---- the one more search for a suggestion (SPEC-names 7) ----

    private val misspelt = SongClues("Sonng Title", "Bandname", null, 200_000u, "song.mp3")

    private val known =
        """
        {"recordings":[{"id":"r1","title":"Song Title","length":201000,
          "artist-credit":[{"artist":{"id":"a","name":"Bandname"},"name":"Bandname"}]}]}
        """
            .trimIndent()

    private val suggestion = Suggestion("Song Title", "Bandname", SuggestionKind.MISSPELT)

    @Test
    fun aSuggestionIsOneMoreGetWithItsQueryAndTheNameMusicBrainzKnows() {
        val fake = FakeService(HttpReply(200, known))
        assertEquals(SuggestResult.Answer(suggestion), client(fake).suggest(misspelt))
        val request = fake.requests.single()
        assertEquals(
            "https://musicbrainz.org/ws/2/recording?query=" +
                URLEncoder.encode(suggestionQuery(misspelt)!!, Charsets.UTF_8) +
                "&limit=25&fmt=json",
            request.url,
        )
        assertEquals("UA/1", request.headers["User-Agent"])
    }

    @Test
    fun theSearchForASuggestionWaitsItsTurnBehindTheSearch() {
        val pacer = clock.pacer(1000)
        val fake = FakeService(HttpReply(200, answer), HttpReply(200, known))
        client(fake, pacer).search(misspelt)
        client(fake, pacer).suggest(misspelt)
        assertEquals(2, fake.times.size)
        assertTrue(fake.times[1] - fake.times[0] >= 1000)
    }

    @Test
    fun aSongWithoutBothNamesOrALengthIsNotAskedForASuggestion() {
        val fake = FakeService()
        for (clues in
            listOf(
                misspelt.copy(title = null),
                misspelt.copy(artist = " "),
                misspelt.copy(durationMs = null),
            )) {
            assertEquals(SuggestResult.Answer(null), client(fake).suggest(clues))
        }
        assertEquals(0, fake.requests.size)
    }

    @Test
    fun anAnswerWithNothingLikeTheSongIsNoSuggestion() {
        val fake = FakeService(HttpReply(200, """{"recordings":[]}"""))
        assertEquals(SuggestResult.Answer(null), client(fake).suggest(misspelt))
        assertEquals(1, fake.requests.size)
    }

    @Test
    fun aSearchForASuggestionThatGetsNoAnswerEndsTheRunForNow() {
        val refused = FakeService(*refusals(1), HttpReply(200, known))
        assertEquals(SuggestResult.Answer(suggestion), client(refused).suggest(misspelt))
        assertEquals(listOf(5_000L), clock.sleeps)
        val network = client(FakeService(IOException("no route"))).suggest(misspelt)
        assertEquals(SuggestResult.TryLater("network: no route"), network)
        val status = client(FakeService(HttpReply(500, ""))).suggest(misspelt)
        assertEquals(SuggestResult.TryLater("HTTP 500"), status)
        val html = client(FakeService(HttpReply(200, "<html>"))).suggest(misspelt)
        assertTrue(html is SuggestResult.TryLater)
    }

    @Test
    fun aSearchForASuggestionMusicBrainzWillNeverTakeIsNoSuggestion() {
        for (status in listOf(400, 413, 414, 431)) {
            val result = client(FakeService(HttpReply(status, ""))).suggest(misspelt)
            assertEquals("$status", SuggestResult.Answer(null), result)
        }
    }

    @Test
    fun theOwnersSearchSendsWhatWasTypedWithoutTheLength() {
        val fake = FakeService(HttpReply(200, answer))
        val result = client(fake).matches("Song", "A & B", 200_000u)
        val match = (result as AssignResult.Answer).matches.single()
        assertEquals("LP", match.identity.release?.title)
        assertEquals(200_000uL, match.lengthMs)
        val sent = URLDecoder.decode(fake.requests.single().url, Charsets.UTF_8)
        assertTrue(sent, "recording:(+song~)" in sent && "dur:" !in sent)
    }

    @Test
    fun theOwnersSearchWithoutATitleAsksNothing() {
        val fake = FakeService()
        assertEquals(AssignResult.Answer(emptyList()), client(fake).matches(" ", "Band", null))
        assertEquals(0, fake.requests.size)
    }

    @Test
    fun theOwnersSearchThatGetsNoUsableAnswerSaysSo() {
        fun ask(vararg replies: Any) = client(FakeService(*replies)).matches("Song", "", null)
        assertTrue(ask(IOException("no network")) is AssignResult.TryLater)
        assertTrue(ask(HttpReply(500, "")) is AssignResult.TryLater)
        assertTrue(ask(HttpReply(200, "<html>")) is AssignResult.TryLater)
        assertEquals(AssignResult.Answer(emptyList()), ask(HttpReply(400, "")))
    }
}
