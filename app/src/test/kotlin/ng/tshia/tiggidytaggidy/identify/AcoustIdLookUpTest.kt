package ng.tshia.tiggidytaggidy.identify

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The job's AcoustID lookup: only with both keys (SPEC-identify decision 2, app-shell). */
@RunWith(RobolectricTestRunner::class)
class AcoustIdLookUpTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val keys = acoustIdKeys(context)
    private val asked = mutableListOf<Triple<String, Long, String?>>()
    private var answer: AcoustIdResult = AcoustIdResult.Answer("{}")

    private fun lookUp(appKey: String) =
        acoustIdLookUp(appKey, keys) { fingerprint, seconds, userKey ->
            asked += Triple(fingerprint, seconds, userKey)
            answer
        }

    @Test
    fun withoutTheAppsKeyThereIsNoLookUp() {
        keys.connected("user-key")
        assertNull(lookUp(""))
    }

    @Test
    fun withoutTheOwnersKeyThereIsNoLookUp() {
        assertNull(lookUp("app-key"))
        keys.waiting("pending-key", "https://acoustid.org/link/abc")
        assertNull(lookUp("app-key"))
    }

    @Test
    fun withBothKeysTheLookUpSendsTheOwnersKey() {
        keys.connected("user-key")
        val result = lookUp("app-key")!!("AQAA", 180)
        assertEquals(AcoustIdResult.Answer("{}"), result)
        assertEquals(listOf(Triple("AQAA", 180L, "user-key")), asked)
    }

    @Test
    fun aKeyNoLongerAcceptedIsForgottenWithItsReason() {
        keys.connected("user-key")
        answer = AcoustIdResult.UserKeyRefused
        assertEquals(AcoustIdResult.UserKeyRefused, lookUp("app-key")!!("AQAA", 180))
        assertNull(keys.userKey)
        assertEquals(KeyStanding.Failed(KeyProblem.NOT_ACCEPTED), keys.standing)
    }
}
