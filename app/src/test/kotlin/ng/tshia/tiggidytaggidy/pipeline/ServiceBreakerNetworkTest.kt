package ng.tshia.tiggidytaggidy.pipeline

import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.cover.BytesReply
import ng.tshia.tiggidytaggidy.cover.CoverArchiveClient
import ng.tshia.tiggidytaggidy.cover.FrontResult
import ng.tshia.tiggidytaggidy.cover.PictureHttp
import ng.tshia.tiggidytaggidy.identify.ServiceHttp
import ng.tshia.tiggidytaggidy.identify.ServiceRequest
import ng.tshia.tiggidytaggidy.lyrics.HttpReply
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import ng.tshia.tiggidytaggidy.lyrics.LrclibHttp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The network rule in front of the services' doors (SPEC-work-offline 2). */
@RunWith(RobolectricTestRunner::class)
class ServiceBreakerNetworkTest {
    private val noHost = "network: Unable to resolve host \"lrclib.net\": No address"
    private var may = true
    private var asked = 0
    private val breaker = ServiceBreaker({ may }) { 0L }

    /** A request that ends with [raw]: a failure's reason, or null for an answer. */
    private fun ask(
        raw: String? = null,
        service: Service = Service.LRCLIB,
        on: ServiceBreaker = breaker,
        meanwhile: () -> Unit = {},
    ): String? =
        on.guard<String?>(service, { it }, { it }) {
            asked++
            meanwhile()
            raw
        }

    @Test
    fun whileTheRuleSaysNoNothingIsAskedAndNoDoorCloses() {
        may = false
        repeat(5) {
            for (service in Service.entries) {
                val reason = ask("HTTP 503", service)
                assertTrue(reason, ServiceBreaker.isNetworkWait(reason))
                assertTrue(reason, reason!!.startsWith(service.label))
                assertEquals(
                    ServiceBreaker.WAITS_FOR_NETWORK,
                    breaker.reasonNotAsked(service),
                )
                assertNull(breaker.reasonClosed(service))
            }
        }
        assertEquals(0, asked)
        assertEquals(emptyList<ServiceBreaker.Failure>(), breaker.failures())
        // The rule is asked for every request: the next one goes out.
        may = true
        assertNull(ask())
        assertNull(breaker.reasonNotAsked(Service.LRCLIB))
        assertEquals(1, asked)
    }

    @Test
    fun aRequestTheNetworkLeftIsNoFailureOfTheService() {
        repeat(5) {
            may = true
            val reason = ask("network: timeout") { may = false }
            assertTrue(reason, ServiceBreaker.isNetworkWait(reason))
        }
        assertEquals(5, asked)
        assertNull(breaker.reasonClosed(Service.LRCLIB))
        assertEquals(emptyList<ServiceBreaker.Failure>(), breaker.failures())
    }

    @Test
    fun aFailureOfTheServiceStaysOneWhileThereIsANetwork() {
        repeat(3) { assertEquals("LRCLIB: network: timeout", ask("network: timeout")) }
        assertTrue(breaker.reasonClosed(Service.LRCLIB) != null)
        assertEquals("MusicBrainz: HTTP 503", ask("HTTP 503", Service.MUSICBRAINZ))
        assertEquals("HTTP 503", breaker.reasonNotAsked(Service.MUSICBRAINZ))
        // The server answered: that the network went a moment later changes nothing.
        val answered = ask("HTTP 503", Service.ACOUSTID) { may = false }
        assertEquals("AcoustID: HTTP 503", answered)
    }

    @Test
    fun aNetworkWithoutTheInternetIsTriedOnceARunAndNotAtEverySong() {
        ask(noHost)
        // The second host that cannot be found, and none has answered: there is no internet.
        val reason = ask(noHost, Service.MUSICBRAINZ)
        assertTrue(reason, ServiceBreaker.isNetworkWait(reason))
        for (service in Service.entries) {
            assertTrue(ServiceBreaker.isNetworkWait(ask(null, service)))
        }
        assertEquals(2, asked)
        breaker.reset()
        assertNull(ask())
        assertEquals(3, asked)
    }

    @Test
    fun oneHostThatCannotBeFoundHoldsUpNoOtherServiceAndClosesItsOwnDoorAfterThree() {
        repeat(3) {
            assertEquals(
                "Cover Art Archive: network: host not found",
                ask(noHost, Service.COVER_ARCHIVE),
            )
            assertNull(ask(null, Service.LRCLIB))
        }
        assertTrue(breaker.reasonClosed(Service.COVER_ARCHIVE) != null)
        assertNull(breaker.reasonNotAsked(Service.LRCLIB))
        // A second one, in a run that had an answer: still no missing internet.
        assertEquals("MusicBrainz: network: host not found", ask(noHost, Service.MUSICBRAINZ))
        assertNull(ask(null, Service.LRCLIB))
    }

    @Test
    fun oneCoverThatCannotBeFetchedDoesNotCloseTheDoorForTheCoversBehind() {
        repeat(5) {
            ask(noHost, Service.COVER_ARCHIVE)
            assertNull(ask(null, Service.COVER_ARCHIVE))
        }
        assertEquals(10, asked)
    }

    @Test
    fun theTwoDoorsOfMusicBrainzAreOneHost() {
        ask(noHost, Service.MUSICBRAINZ)
        val reason = ask(noHost, Service.MUSICBRAINZ_GENRE)
        assertEquals("MusicBrainz genres: network: host not found", reason)
        assertNull(ask(null, Service.LRCLIB))
    }

    @Test
    fun aRefusalOfAServerIsAnAnswerOfTheInternet() {
        ask("HTTP 503", Service.ACOUSTID)
        ask(noHost, Service.MUSICBRAINZ)
        assertEquals("LRCLIB: network: host not found", ask(noHost))
        assertNull(breaker.reasonNotAsked(Service.COVER_ARCHIVE))
    }

    @Test
    fun aLookupUnderWayMakesNoFurtherRequestWhenTheWifiGoes() {
        var sent = 0
        val http =
            breaker.checking(
                PictureHttp { _, _, _ ->
                    sent++
                    may = false
                    BytesReply(307, ByteArray(0), "https://example.org/picture")
                },
            )
        val archive = GuardedCoverArchive(CoverArchiveClient(http), breaker)
        val answer = archive.small("group") as FrontResult.TryLater
        assertTrue(answer.reason, ServiceBreaker.isNetworkWait(answer.reason))
        assertEquals(1, sent)
        assertEquals(emptyList<ServiceBreaker.Failure>(), breaker.failures())
    }

    @Test
    fun everyKindOfRequestAsksTheRuleAndWithoutARuleNoneDoes() {
        may = false
        for ((on, sent) in listOf(breaker to 0, ServiceBreaker { 0L } to 3)) {
            var count = 0
            val picture = PictureHttp { _, _, _ ->
                count++
                BytesReply(404, ByteArray(0))
            }
            val service = ServiceHttp {
                count++
                HttpReply(404, "")
            }
            val lrclib = LrclibHttp { _, _ ->
                count++
                HttpReply(404, "")
            }
            val answers =
                listOf(
                    runCatching { on.checking(picture).get("https://example.org", emptyMap(), 1) },
                    runCatching {
                        on.checking(service).send(ServiceRequest("https://example.org", emptyMap()))
                    },
                    runCatching { on.checking(lrclib).get("https://example.org", "UA/1") },
                )
            assertEquals(sent, answers.count { it.isSuccess })
            assertEquals(sent, count)
        }
    }

    @Test
    fun withoutARuleNothingWaitsForANetwork() {
        val owners = ServiceBreaker { 0L }
        may = false
        val reason = ask(noHost, on = owners)
        assertEquals("LRCLIB: " + ServiceBreaker.NO_CONNECTION, reason)
        assertNull(ask(null, on = owners))
        assertEquals(2, asked)
    }

    @Test
    fun aLyricsLookupTheNetworkCutShortIsNoFailedFurtherRequest() {
        val guarded = breaker.guardingLyrics { _, _, _, _, _ ->
            may = false
            LookupResult.TryLater("network: timeout", Found.Plain("words"))
        }
        val answer = guarded.lookup("Song", "Band", null, 200_000, null) as LookupResult.TryLater
        assertTrue(answer.reason, ServiceBreaker.isNetworkWait(answer.reason))
        assertNull(answer.whole)
    }
}
