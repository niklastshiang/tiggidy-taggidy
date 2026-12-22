package ng.tshia.tiggidytaggidy.shell.status

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

/**
 * Calls [onChange] while [active] whenever the plug state or the default network changes
 * (SPEC-status 5): the card reads its facts again. The receiver and the callback live only while
 * the list is open and at the front, and they only tell; reading the facts is [StatusController]'s.
 */
@Composable
fun WatchPlugAndNetwork(active: Boolean, onChange: () -> Unit) {
    val context = LocalContext.current
    val latest = rememberUpdatedState(onChange)
    DisposableEffect(active, context) {
        if (!active) return@DisposableEffect onDispose {}
        val watch = PlugAndNetworkWatch(context.applicationContext) { latest.value() }
        onDispose { watch.stop() }
    }
}

/** The receiver of the plug and the callback of the network, until [stop]. */
class PlugAndNetworkWatch(private val context: Context, private val changed: () -> Unit) {
    private val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = changed()
        }
    private val callback =
        object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = changed()

            override fun onLost(network: Network) = changed()

            override fun onCapabilitiesChanged(
                network: Network,
                capabilities: NetworkCapabilities,
            ) = changed()
        }
    private val manager = context.getSystemService(ConnectivityManager::class.java)

    init {
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
            }
        context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        manager?.registerDefaultNetworkCallback(callback)
    }

    /** Stops telling. */
    fun stop() {
        context.unregisterReceiver(receiver)
        manager?.unregisterNetworkCallback(callback)
    }
}
