package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.content.ContextWrapper
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.shell.status.LookupsNow
import ng.tshia.tiggidytaggidy.shell.status.realStatusSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities

/**
 * Which network the job's requests may use (SPEC-work-offline 2, 6): every answer the system can
 * give, and every position of the two switches.
 */
@RunWith(RobolectricTestRunner::class)
class RequestNetworkTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val internet = NetworkCapabilities.NET_CAPABILITY_INTERNET
    private val validated = NetworkCapabilities.NET_CAPABILITY_VALIDATED
    private val notMetered = NetworkCapabilities.NET_CAPABILITY_NOT_METERED

    private fun phoneHas(vararg capabilities: Int) {
        val now = ShadowNetworkCapabilities.newInstance()
        // A new one comes with some set.
        for (capability in listOf(internet, validated, notMetered)) {
            shadowOf(now).removeCapability(capability)
        }
        for (capability in capabilities) shadowOf(now).addCapability(capability)
        shadowOf(manager).setNetworkCapabilities(manager.activeNetwork, now)
    }

    @Test
    fun theSystemsAnswerIsReadAndAnythingUnclearIsNoNetwork() {
        phoneHas(internet, validated, notMetered)
        assertEquals(RequestReach.UNMETERED, readRequestReach(context))
        phoneHas(internet, validated)
        assertEquals(RequestReach.METERED, readRequestReach(context))
        // A Wi-Fi with a sign-in page, one that is just connecting, and one without the internet.
        phoneHas(internet, notMetered)
        assertEquals(RequestReach.NONE, readRequestReach(context))
        phoneHas(validated, notMetered)
        assertEquals(RequestReach.NONE, readRequestReach(context))
        // No capabilities known for the network, and no network at all.
        shadowOf(manager).setNetworkCapabilities(manager.activeNetwork, null)
        assertEquals(RequestReach.NONE, readRequestReach(context))
        shadowOf(manager).setActiveNetworkInfo(null)
        assertEquals(RequestReach.NONE, readRequestReach(context))
    }

    @Test
    fun aServiceThatIsMissingOrThrowsIsNoNetwork() {
        fun with(service: () -> Any?) =
            object : ContextWrapper(context) {
                override fun getSystemService(name: String): Any? =
                    if (name == CONNECTIVITY_SERVICE) service() else super.getSystemService(name)
            }
        assertEquals(RequestReach.NONE, readRequestReach(with { null }))
        val dead = with { throw IllegalStateException("the system service is dead") }
        assertEquals(RequestReach.NONE, readRequestReach(dead))
    }

    @Test
    fun aNetworkWithALimitIsUsedOnlyAsTheSwitchesSay() {
        for (onTap in listOf(false, true)) for (always in listOf(false, true)) {
            for (manual in listOf(false, true)) for (reach in RequestReach.entries) {
                val network = RequestNetwork()
                network.connect({ reach }, { onTap }, { always })
                network.begin(manual)
                val expected =
                    when (reach) {
                        RequestReach.NONE -> false
                        RequestReach.UNMETERED -> true
                        RequestReach.METERED -> always || (manual && onTap)
                    }
                assertEquals("$onTap $always $manual $reach", expected, network.mayAsk())
            }
        }
    }

    @Test
    fun beforeItIsConnectedNothingMayBeAsked() {
        assertFalse(RequestNetwork().mayAsk())
        assertFalse(ServiceDoors().network.mayAsk())
    }

    @Test
    fun theRealRuleReadsTheNetworkAndTheSwitchesForEveryRequest() {
        val store = settingsStore(context)
        val network = RequestNetwork()
        network.connect(context)
        phoneHas(internet, validated)
        network.begin(manual = true)
        assertFalse(network.mayAsk())
        store.manualMetered = true
        assertTrue(network.mayAsk())
        // The next run is one the app started: the owner's switch was for theirs.
        network.begin(manual = false)
        assertFalse(network.mayAsk())
        store.lookupsMetered = true
        assertTrue(network.mayAsk())
        phoneHas(internet)
        assertFalse(network.mayAsk())
    }

    @Test
    fun theCardIsToldByTheSameRule() {
        val store = settingsStore(context)
        fun now() = realStatusSources(context).lookups()
        phoneHas(internet, validated, notMetered)
        assertEquals(LookupsNow.ALLOWED, now())
        phoneHas(internet, validated)
        assertEquals(LookupsNow.WAIT, now())
        store.manualMetered = true
        assertEquals(LookupsNow.WAIT_BUT_A_TAP_HELPS, now())
        phoneHas()
        assertEquals(LookupsNow.WAIT, now())
        store.lookupsMetered = true
        assertEquals(LookupsNow.OFFLINE, now())
        phoneHas(internet, validated)
        assertEquals(LookupsNow.ALLOWED, now())
    }
}
