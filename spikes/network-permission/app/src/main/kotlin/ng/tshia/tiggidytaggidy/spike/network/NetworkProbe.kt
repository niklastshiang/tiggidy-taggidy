package ng.tshia.tiggidytaggidy.spike.network

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.net.DatagramSocket
import java.net.InetAddress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

private const val TAG = "NetProbe"
private const val MAX_EVENTS = 5

private fun now(): String = SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date())

private fun grantedName(result: Int): String =
    if (result == PackageManager.PERMISSION_GRANTED) "GRANTED" else "DENIED ($result)"

private fun failure(e: Throwable): String = "${e.javaClass.name}: ${e.message}"

private fun probe(block: () -> String): String =
    try {
        block()
    } catch (e: Exception) {
        failure(e)
    }

class NetworkProbeActivity : Activity() {
    private lateinit var output: TextView
    private lateinit var connectivity: ConnectivityManager
    private val worker = Executors.newSingleThreadExecutor()
    private val events = ArrayDeque<String>()

    private fun record(text: String) {
        val line = "${now()} $text"
        Log.i(TAG, "event $line")
        synchronized(events) {
            events.addLast(line)
            while (events.size > MAX_EVENTS) events.removeFirst()
        }
    }

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = record("onAvailable $network")

        override fun onLost(network: Network) = record("onLost $network")

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val notMetered = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            record("onCapabilitiesChanged $network NOT_METERED=$notMetered VALIDATED=$validated")
        }

        override fun onBlockedStatusChanged(network: Network, blocked: Boolean) =
            record("onBlockedStatusChanged $network blocked=$blocked")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        connectivity = getSystemService(ConnectivityManager::class.java)
        try {
            connectivity.registerDefaultNetworkCallback(callback)
        } catch (e: Exception) {
            record("registerDefaultNetworkCallback failed: ${failure(e)}")
        }
        val refresh = Button(this).apply {
            text = "Refresh"
            setOnClickListener { refresh() }
        }
        output = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START
            addView(refresh)
            addView(output)
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        val root = ScrollView(this).apply {
            addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                WindowInsets.CONSUMED
            }
        }
        setContentView(root)
        refresh()
    }

    override fun onDestroy() {
        try {
            connectivity.unregisterNetworkCallback(callback)
        } catch (e: IllegalArgumentException) {
            Log.i(TAG, "unregister: ${failure(e)}")
        }
        worker.shutdown()
        super.onDestroy()
    }

    private fun refresh() {
        output.text = "${now()} refreshing..."
        worker.execute {
            val text = report()
            Log.i(TAG, text)
            runOnUiThread { output.text = text }
        }
    }

    private fun report(): String {
        val lines = mutableListOf(now())
        lines += "1a checkSelfPermission(INTERNET): " +
            probe { grantedName(checkSelfPermission(Manifest.permission.INTERNET)) }
        lines += "1b pm.checkPermission(INTERNET): " +
            probe { grantedName(packageManager.checkPermission(Manifest.permission.INTERNET, packageName)) }
        val network = try {
            connectivity.activeNetwork
        } catch (e: Exception) {
            lines += "2a activeNetwork: ${failure(e)}"
            null
        }
        if (lines.none { it.startsWith("2a") }) lines += "2a activeNetwork: ${network ?: "null"}"
        if (network != null) {
            lines += "2b capabilities: " + probe { connectivity.getNetworkCapabilities(network).toString() }
            lines += "2c link interface: " + probe { connectivity.getLinkProperties(network)?.interfaceName.toString() }
        }
        lines += "3 restrictBackgroundStatus: " + probe { restrictName(connectivity.restrictBackgroundStatus) }
        lines += "4 callback events (last $MAX_EVENTS):"
        val snapshot = synchronized(events) { events.toList() }
        if (snapshot.isEmpty()) lines += "  (none)" else snapshot.forEach { lines += "  $it" }
        lines += "5 DatagramSocket(): " + probe {
            DatagramSocket().close()
            "ok"
        }
        lines += "6 Os.socket(AF_INET, SOCK_DGRAM): " + osSocket()
        lines += "7 InetAddress.getByName(localhost): " + probe { InetAddress.getByName("localhost").toString() }
        return lines.joinToString("\n")
    }

    private fun restrictName(status: Int): String = when (status) {
        ConnectivityManager.RESTRICT_BACKGROUND_STATUS_DISABLED -> "DISABLED (1)"
        ConnectivityManager.RESTRICT_BACKGROUND_STATUS_WHITELISTED -> "WHITELISTED (2)"
        ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED -> "ENABLED (3)"
        else -> "unknown ($status)"
    }

    private fun osSocket(): String =
        try {
            Os.close(Os.socket(OsConstants.AF_INET, OsConstants.SOCK_DGRAM, 0))
            "ok"
        } catch (e: ErrnoException) {
            "ErrnoException ${OsConstants.errnoName(e.errno)} (${e.errno}): ${e.message}"
        } catch (e: Exception) {
            failure(e)
        }
}
