package ng.tshia.tiggidytaggidy.shell.status

import android.content.Intent
import android.net.ConnectivityManager
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** The plug and the network tell the card to read again, only while the list is in front. */
@RunWith(RobolectricTestRunner::class)
class StatusWatchersTest {
    @get:Rule val compose = createComposeRule()

    private val context = RuntimeEnvironment.getApplication()
    private var changes = 0
    private val active = mutableStateOf(true)

    private fun show() {
        compose.setContent { WatchPlugAndNetwork(active.value) { changes++ } }
        compose.waitForIdle()
    }

    @Test
    fun aPlugOrAnUnplugTellsTheCard() {
        show()
        context.sendBroadcast(Intent(Intent.ACTION_POWER_DISCONNECTED))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(1, changes)
        context.sendBroadcast(Intent(Intent.ACTION_POWER_CONNECTED))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(2, changes)
    }

    @Test
    fun aNetworkThatComesOrGoesTellsTheCard() {
        show()
        val shadow = shadowOf(context.getSystemService(ConnectivityManager::class.java))
        val network = context.getSystemService(ConnectivityManager::class.java).activeNetwork!!
        val callback = shadow.networkCallbacks.single()
        callback.onAvailable(network)
        callback.onLost(network)
        assertEquals(2, changes)
    }

    @Test
    fun noneListensWhileTheListIsNotInFront() {
        active.value = false
        show()
        val shadow = shadowOf(context.getSystemService(ConnectivityManager::class.java))
        assertEquals(0, shadow.networkCallbacks.size)
        context.sendBroadcast(Intent(Intent.ACTION_POWER_DISCONNECTED))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(0, changes)
        // Back in front: it listens; and leaving it again lets go of both.
        active.value = true
        compose.waitForIdle()
        assertEquals(1, shadow.networkCallbacks.size)
        active.value = false
        compose.waitForIdle()
        assertEquals(0, shadow.networkCallbacks.size)
        context.sendBroadcast(Intent(Intent.ACTION_POWER_CONNECTED))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(0, changes)
    }
}
