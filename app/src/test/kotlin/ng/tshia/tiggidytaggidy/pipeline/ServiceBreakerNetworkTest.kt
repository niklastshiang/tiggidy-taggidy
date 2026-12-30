package ng.tshia.tiggidytaggidy.pipeline

import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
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
        val reason = ask(noHost)
        assertTrue(reason, ServiceBreaker.isNetworkWait(reason))
        for (service in Service.entries) {
            assertTrue(ServiceBreaker.isNetworkWait(ask(null, service)))
        }
        assertEquals(1, asked)
        breaker.reset()
        assertNull(ask())
        assertEquals(2, asked)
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
