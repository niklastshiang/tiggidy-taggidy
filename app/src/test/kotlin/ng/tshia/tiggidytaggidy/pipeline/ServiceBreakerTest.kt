package ng.tshia.tiggidytaggidy.pipeline

import ng.tshia.tiggidytaggidy.core.SongClues
import ng.tshia.tiggidytaggidy.cover.CoverArchive
import ng.tshia.tiggidytaggidy.cover.FrontResult
import ng.tshia.tiggidytaggidy.identify.AcoustIdResult
import ng.tshia.tiggidytaggidy.identify.GenreLookup
import ng.tshia.tiggidytaggidy.identify.SearchResult
import ng.tshia.tiggidytaggidy.identify.SuggestResult
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The door in front of each outside service (SPEC-pipeline, "A service that does not answer"), on a
 * clock the test moves.
 */
@RunWith(RobolectricTestRunner::class)
class ServiceBreakerTest {
    private var now = 1_000_000L
    private val breaker = ServiceBreaker { now }
    private var asked = 0
    private val minutes = 60_000L

    private fun ServiceBreaker.askWith(
        answer: LookupResult,
        service: Service = Service.LRCLIB,
        during: () -> Unit = {},
    ): LookupResult =
        guard<LookupResult>(
            service,
            { (it as? LookupResult.TryLater)?.reason },
            { LookupResult.TryLater(it) },
        ) {
            asked++
            during()
            answer
        }

    private fun ask(
        answer: LookupResult,
        service: Service = Service.LRCLIB,
        during: () -> Unit = {},
    ): LookupResult = breaker.askWith(answer, service, during)

    private fun later(reason: String) = LookupResult.TryLater(reason)

    private fun isOpen(service: Service = Service.LRCLIB) = breaker.reasonClosed(service) != null

    @Test
    fun anAnswerPassesAndTheDoorStaysOpen() {
        repeat(5) { assertEquals(LookupResult.NoQuery, ask(LookupResult.NoQuery)) }
        assertEquals(5, asked)
        assertFalse(isOpen())
    }

    @Test
    fun aConditionOfTheServiceItselfClosesTheDoorAtOnce() {
        for (reason in listOf("HTTP 503", "429 Too Many Requests", "HTTP 429")) {
            val fresh = ServiceBreaker { now }
            fresh.askWith(later(reason))
            assertTrue(reason, fresh.reasonClosed(Service.LRCLIB) != null)
        }
    }

    @Test
    fun theFirstFailureNamesTheServiceAndTheClosedDoorAsksNothing() {
        assertEquals(later("LRCLIB: HTTP 503"), ask(later("HTTP 503")))
        val refused = ask(LookupResult.NoQuery) as LookupResult.TryLater
        assertTrue(refused.reason, refused.reason.startsWith("LRCLIB: not asked again"))
        assertEquals(1, asked)
    }

    @Test
    fun aTimeoutAnotherServerErrorOrADroppedConnectionClosesTheDoorOnlyAfterThreeInARow() {
        for (reason in listOf("network: timeout", "HTTP 500", "HTTP 502", "network: reset")) {
            val fresh = ServiceBreaker { now }
            repeat(2) {
                fresh.askWith(later(reason))
            }
            assertNull(reason, fresh.reasonClosed(Service.LRCLIB))
            fresh.askWith(later(reason))
            assertTrue(reason, fresh.reasonClosed(Service.LRCLIB) != null)
        }
    }

    @Test
    fun aProperAnswerEvenNotFoundSetsTheCountToZero() {
        repeat(2) { ask(later("network: timeout")) }
        ask(LookupResult.NoQuery)
        repeat(2) { ask(later("network: timeout")) }
        assertFalse(isOpen())
    }

    @Test
    fun whatIsOneQueryOrOneItemsOwnIsNeverCounted() {
        val reasons =
            listOf(
                "unusable answer: bad json",
                "unusable answer: redirect",
                "HTTP 400",
                "HTTP 403",
                "HTTP 413",
                "HTTP 414",
                "too many redirects",
                "AcoustID error 3 (HTTP 400)",
            )
        repeat(5) { for (reason in reasons) ask(later(reason)) }
        assertFalse(isOpen())
    }

    @Test
    fun aCancelledJobIsNeverCountedAlsoWhenItSurfacesAsAnIOException() {
        repeat(5) { ask(later("network: thread interrupted")) }
        repeat(5) { ask(later("network: Canceled")) }
        assertFalse(isOpen())
        // The thread's own flag counts too, whatever the message says.
        Thread.currentThread().interrupt()
        try {
            repeat(5) { ask(later("network: timeout")) }
        } finally {
            Thread.interrupted()
        }
        assertFalse(isOpen())
    }

    @Test
    fun noNetworkAtAllIsNotAFailureOfTheService() {
        repeat(6) {
            ask(later("network: Unable to resolve host \"lrclib.net\": No address associated"))
            ask(later("network: Network is unreachable"))
        }
        assertFalse(isOpen())
    }

    @Test
    fun aClosedDoorIsHalfOpenAfterTenMinutesAndOneProbeDecides() {
        ask(later("HTTP 503"))
        now += 9 * minutes
        assertTrue(isOpen())
        now += minutes
        assertFalse(isOpen())
        // The probe is the only request; while it is on its way nobody else is let through.
        var other: LookupResult? = null
        ask(LookupResult.NoQuery) {
            assertTrue(breaker.isProbing(Service.LRCLIB))
            other = ask(LookupResult.NoQuery)
        }
        assertTrue(other is LookupResult.TryLater)
        // The probe succeeded: the door is shut no more.
        assertFalse(isOpen())
        assertFalse(breaker.isProbing(Service.LRCLIB))
        assertEquals(LookupResult.NoQuery, ask(LookupResult.NoQuery))
    }

    @Test
    fun aProbeThatFailsClosesTheDoorForTenMoreMinutes() {
        ask(later("HTTP 503"))
        now += 10 * minutes
        assertEquals(later("LRCLIB: HTTP 503"), ask(later("HTTP 503")))
        assertTrue(isOpen())
        now += 9 * minutes
        assertTrue(isOpen())
        now += minutes
        assertFalse(isOpen())
    }

    @Test
    fun aProbeThatFailsWithATimeoutClosesItAgainToo() {
        ask(later("HTTP 503"))
        now += 10 * minutes
        ask(later("network: timeout"))
        assertTrue(isOpen())
    }

    @Test
    fun aLongerRetryAfterThanTenMinutesIsRespected() {
        ask(later("HTTP 429 (Retry-After 1800 s)"))
        now += 29 * minutes
        assertTrue(isOpen())
        now += minutes
        assertFalse(isOpen())
    }

    @Test
    fun aShorterRetryAfterDoesNotOpenTheDoorSoonerThanTenMinutes() {
        ask(later("HTTP 503 (Retry-After 30 s)"))
        now += 5 * minutes
        assertTrue(isOpen())
    }

    @Test
    fun aNewRunLetsOneProbeThroughAtOnceAndAContinuationDoesNot() {
        ask(later("HTTP 503"))
        now += minutes
        // A continuation keeps the state: nothing is done to the breaker.
        assertTrue(isOpen())
        breaker.reset()
        assertFalse(isOpen())
        ask(later("HTTP 503"))
        assertTrue(isOpen())
    }

    @Test
    fun theGenreLookupsHaveADoorOfTheirOwn() {
        ask(later("HTTP 503"), Service.MUSICBRAINZ_GENRE)
        assertTrue(isOpen(Service.MUSICBRAINZ_GENRE))
        assertFalse(isOpen(Service.MUSICBRAINZ))
        assertFalse(isOpen(Service.ACOUSTID))
        assertFalse(isOpen(Service.COVER_ARCHIVE))
    }

    @Test
    fun theReasonNeverCarriesAUrlATitleOrAnArtist() {
        val raw =
            listOf(
                "HTTP 503 for https://musicbrainz.org/ws/2/recording?query=Song%20Title&limit=25",
                "network: Unable to resolve host \"musicbrainz.org\" for query Song Title by Band",
                "network: failed to connect to /93.1.2.3 (port 443) to Band - Song Title",
                "unusable answer: expected value at line 1 of {\"title\":\"Song Title\"}",
                "something else with Song Title and Band in it",
            )
        for (reason in raw) {
            val safe = ServiceBreaker.safeReason(reason)
            for (secret in listOf("://", "Song", "Title", "Band", "musicbrainz", "93.1.2.3", "{")) {
                assertFalse("$reason -> $safe", safe.contains(secret, ignoreCase = true))
            }
        }
        assertEquals("HTTP 503", ServiceBreaker.safeReason("HTTP 503 for https://x/y?z=Song"))
        assertEquals(
            "HTTP 503 (Retry-After 600 s)",
            ServiceBreaker.safeReason("HTTP 503 (Retry-After 600 s)"),
        )
        // What a failed request hands on is the safe text, however the client wrote it.
        val answer = ask(later("HTTP 503 for https://x/y?q=Song%20Title")) as LookupResult.TryLater
        assertEquals("LRCLIB: HTTP 503", answer.reason)
    }

    @Test
    fun theGuardOfTheFingerprintsClosesAcoustIdAndAnswersTryLaterWithoutAsking() {
        var requests = 0
        val lookUp =
            breaker.guardingFingerprints { _, _ ->
                requests++
                AcoustIdResult.TryLater("HTTP 503")
            }!!
        assertEquals(AcoustIdResult.TryLater("AcoustID: HTTP 503"), lookUp("fp", 180))
        val again = lookUp("fp", 180) as AcoustIdResult.TryLater
        assertTrue(again.reason, again.reason.startsWith("AcoustID: not asked again"))
        assertEquals(1, requests)
        assertTrue(breaker.reasonClosed(Service.ACOUSTID) != null)
        assertNull(breaker.reasonClosed(Service.MUSICBRAINZ))
        // No key, no lookup at all: null stays null.
        assertNull(breaker.guardingFingerprints(null))
        // A refused key is an answer, not a failure of the service.
        val fresh = ServiceBreaker { now }
        val refused = fresh.guardingFingerprints { _, _ -> AcoustIdResult.UserKeyRefused }!!
        repeat(5) { assertEquals(AcoustIdResult.UserKeyRefused, refused("fp", 180)) }
        assertNull(fresh.reasonClosed(Service.ACOUSTID))
    }

    @Test
    fun theGuardOfTheSuggestionsSharesTheDoorOfTheSearch() {
        var requests = 0
        val clues = SongClues("Song", "Band", null, 200_000u, "song.mp3")
        val search = breaker.guardingSearch { _, _ -> SearchResult.TryLater("HTTP 503") }
        val suggest = breaker.guardingSuggestions {
            requests++
            SuggestResult.Answer(null)
        }
        assertEquals(SearchResult.TryLater("MusicBrainz: HTTP 503"), search(clues, null))
        // The search closed MusicBrainz: the one more search is not made either.
        assertTrue(suggest(clues) is SuggestResult.TryLater)
        assertEquals(0, requests)
        now += 10 * minutes
        assertEquals(SuggestResult.Answer(null), suggest(clues))
        assertEquals(1, requests)
    }

    @Test
    fun theGuardOfTheGenresIsADoorOfItsOwnAndItsReasonNamesIt() {
        var requests = 0
        val lookUp = breaker.guardingGenres { _, _ ->
            requests++
            GenreLookup.TryLater("HTTP 503 (Retry-After 1200 s)")
        }
        assertEquals(
            GenreLookup.TryLater("MusicBrainz genres: HTTP 503 (Retry-After 1200 s)"),
            lookUp("rec", "grp"),
        )
        assertTrue(lookUp("rec", null) is GenreLookup.TryLater)
        assertEquals(1, requests)
        assertNull(breaker.reasonClosed(Service.MUSICBRAINZ))
        // The recording search is asked as before.
        val search = breaker.guardingSearch { _, _ -> SearchResult.NoQuery }
        assertEquals(SearchResult.NoQuery, search(SongClues(null, null, null, null, "a.mp3"), null))
        // Its Retry-After holds the genre door longer than ten minutes.
        now += 15 * minutes
        assertTrue(lookUp("rec", null) is GenreLookup.TryLater)
        now += 5 * minutes
        assertTrue(lookUp("rec", null) is GenreLookup.TryLater)
        assertEquals(2, requests)
    }

    @Test
    fun theArchiveIsOneDoorForEveryKindOfPicture() {
        var requests = 0
        val inner =
            object : CoverArchive {
                override fun front(groupId: String, releaseId: String): FrontResult {
                    requests++
                    return FrontResult.TryLater("HTTP 503")
                }

                override fun small(groupId: String): FrontResult {
                    requests++
                    return FrontResult.NoneThere
                }
            }
        val archive = GuardedCoverArchive(inner, breaker)
        assertEquals(FrontResult.TryLater("Cover Art Archive: HTTP 503"), archive.front("g", "r"))
        assertTrue(archive.small("g") is FrontResult.TryLater)
        assertTrue(archive.full("release/r") is FrontResult.TryLater)
        assertEquals(1, requests)
    }

    @Test
    fun everyRequestThatWasNoAnswerIsNotedWithItsServiceWhateverTheDoorDoesWithIt() {
        assertEquals(emptyList<ServiceBreaker.Failure>(), breaker.failures())
        ask(LookupResult.NoQuery)
        // One timeout does not close the door, but the owner's lookup reads what could not be
        // asked.
        ask(later("timeout"))
        assertFalse(isOpen())
        ask(later("HTTP 503"), Service.MUSICBRAINZ)
        ask(later("network: Unable to resolve host"), Service.COVER_ARCHIVE)
        val noted = breaker.failures()
        assertEquals(
            listOf(Service.LRCLIB, Service.MUSICBRAINZ, Service.COVER_ARCHIVE),
            noted.map { it.service },
        )
        assertTrue(noted[1].reason, noted[1].reason.contains("503"))
        assertTrue(noted[2].noNetwork)
        assertFalse(noted[1].noNetwork)
        // A door that is closed answers without a request and notes nothing new.
        val closed = ServiceBreaker { now }
        repeat(3) { closed.askWith(later("timeout")) }
        val before = closed.failures().size
        closed.askWith(LookupResult.NoQuery)
        assertEquals(before, closed.failures().size)
        // Another breaker has none of them.
        assertEquals(emptyList<ServiceBreaker.Failure>(), ServiceBreaker { now }.failures())
    }

    @Test
    fun theNotedFailuresAreBoundedAndTheNewestStayWithoutChangingTheDoor() {
        val long = ServiceBreaker { now }
        repeat(ServiceBreaker.MAX_NOTED + 20) { n ->
            long.askWith(later("network: Unable to resolve host"))
            if (n == 0) assertEquals(1, long.failures().size)
        }
        assertEquals(ServiceBreaker.MAX_NOTED, long.failures().size)
        // No network is no fault of the service: the door was never closed by the notes.
        assertEquals(null, long.reasonClosed(Service.LRCLIB))
    }
}
