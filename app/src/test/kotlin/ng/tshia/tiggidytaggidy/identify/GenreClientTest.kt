package ng.tshia.tiggidytaggidy.identify

import java.io.IOException
import ng.tshia.tiggidytaggidy.lyrics.HttpReply
import org.junit.Assert.assertEquals
import org.junit.Test

/** The genre lookups against a fake connection (SPEC-genre-mood 3 and 5). */
class GenreClientTest {
    private val clock = TestClock()

    private fun client(fake: FakeService): GenreClient {
        fake.clock = { clock.now }
        return GenreClient(MusicBrainzSender(fake, clock.pacer(1000), clock.sleep), "UA/1")
    }

    private fun genres(vararg of: Pair<String, Int>) =
        HttpReply(
            200,
            """{"id":"x","genres":[${of.joinToString(",") { """{"count":${it.second},"name":"${it.first}"}""" }}]}""",
        )

    @Test
    fun theRecordingsGenresOfTheTableAreTheAnswerAndTheGroupIsNotAsked() {
        val fake = FakeService(genres("hardstyle" to 4, "rock" to 9))
        assertEquals(GenreLookup.Answer(listOf("Hardstyle")), client(fake).lookUp("rec-1", "grp-1"))
        val request = fake.requests.single()
        assertEquals(
            "https://musicbrainz.org/ws/2/recording/rec-1?inc=genres&fmt=json",
            request.url,
        )
        assertEquals("UA/1", request.headers["User-Agent"])
        assertEquals("application/json", request.headers["Accept"])
        assertEquals(null, request.form)
    }

    @Test
    fun withoutAGenreOfTheTableTheReleaseGroupIsAskedToo() {
        val fake = FakeService(genres("electronic" to 3), genres("frenchcore" to 2))
        assertEquals(
            GenreLookup.Answer(listOf("Frenchcore")),
            client(fake).lookUp("rec-1", "grp-1"),
        )
        assertEquals(
            listOf(
                "https://musicbrainz.org/ws/2/recording/rec-1?inc=genres&fmt=json",
                "https://musicbrainz.org/ws/2/release-group/grp-1?inc=genres&fmt=json",
            ),
            fake.requests.map { it.url },
        )
    }

    @Test
    fun withoutAReleaseThereIsNoGroupLookup() {
        val fake = FakeService(genres("electronic" to 3))
        assertEquals(GenreLookup.Answer(emptyList()), client(fake).lookUp("rec-1", null))
        assertEquals(1, fake.requests.size)
    }

    @Test
    fun aRecordingMusicBrainzDoesNotKnowHasNoGenresAndTheGroupIsAsked() {
        val fake =
            FakeService(HttpReply(404, """{"error":"Not Found"}"""), genres("hardstyle" to 1))
        assertEquals(GenreLookup.Answer(listOf("Hardstyle")), client(fake).lookUp("rec-1", "grp-1"))
    }

    @Test
    fun aGenreOutsideTheTableIsTakenWhenTheGroupHasNoneEither() {
        val fake = FakeService(genres("post-dubstep" to 2), genres())
        assertEquals(
            GenreLookup.Answer(listOf("Post-Dubstep")),
            client(fake).lookUp("rec-1", "grp-1"),
        )
    }

    @Test
    fun a503AfterItsWaitsMeansTryLater() {
        val fake = FakeService(*Array<Any>(6) { HttpReply(503, "") })
        assertEquals(GenreLookup.TryLater("HTTP 503"), client(fake).lookUp("rec-1", "grp-1"))
        assertEquals(listOf(5_000L, 10_000L, 20_000L, 40_000L, 60_000L), clock.sleeps)
    }

    @Test
    fun aNetworkErrorMeansTryLaterAlsoOnTheSecondLookup() {
        val first = FakeService(IOException("no route"))
        assertEquals(
            GenreLookup.TryLater("network: no route"),
            client(first).lookUp("rec-1", "grp-1"),
        )
        val second = FakeService(genres("electronic" to 1), IOException("reset"))
        assertEquals(
            GenreLookup.TryLater("network: reset"),
            client(second).lookUp("rec-1", "grp-1"),
        )
    }

    @Test
    fun anotherStatusOrAnAnswerThatIsNoListMeansTryLater() {
        assertEquals(
            GenreLookup.TryLater("HTTP 500"),
            client(FakeService(HttpReply(500, "oops"))).lookUp("rec-1", null),
        )
        val bad = client(FakeService(HttpReply(200, "<html>")))
        assertEquals(
            true,
            (bad.lookUp("rec-1", null) as GenreLookup.TryLater)
                .reason
                .startsWith("unusable answer"),
        )
    }
}
