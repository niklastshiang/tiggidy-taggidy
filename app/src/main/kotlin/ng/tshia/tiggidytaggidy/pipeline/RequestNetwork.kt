package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.work.WorkManager
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.LookupNetwork
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore

/** The network the phone has now, as far as the job's requests go. */
enum class RequestReach {
    /** None, or one Android has not reached the internet through (yet). */
    NONE,

    /** One with a data limit. */
    METERED,

    /** One without. */
    UNMETERED,
}

/**
 * The network the system names now. The same three facts WorkManager's constraints ask for: a
 * default network, with the internet behind it (`VALIDATED`), without a data limit. A service that
 * is missing or throws gives no network: no request is made on a guess.
 */
fun readRequestReach(context: Context): RequestReach =
    try {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val now = manager?.activeNetwork?.let(manager::getNetworkCapabilities)
        when {
            now == null ||
                !now.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                !now.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ->
                RequestReach.NONE
            now.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ->
                RequestReach.UNMETERED
            else -> RequestReach.METERED
        }
    } catch (e: RuntimeException) {
        Log.w("TiggidyService", "the network could not be read: $e", e)
        RequestReach.NONE
    }

/**
 * Whether the job's requests may use the network there is (SPEC-work-offline 2, 6): one without a
 * data limit always; one with a limit when the owner allowed it for every run ([always]), or for
 * the runs they start ([onTap]) and this is one. Everything is read for every request, so a network
 * that changes and a switch turned off hold from the next one on. Before [connect] nothing is known
 * and nothing may be asked.
 */
class RequestNetwork : LookupNetwork {
    private class Sources(
        val reach: () -> RequestReach,
        val onTap: () -> Boolean,
        val always: () -> Boolean,
    )

    @Volatile private var sources: Sources? = null
    @Volatile private var manual = false

    /** Asks [reach], [onTap] and [always] from now on. */
    fun connect(
        reach: () -> RequestReach,
        onTap: () -> Boolean = { false },
        always: () -> Boolean = { false },
    ) {
        sources = Sources(reach, onTap, always)
    }

    /** Reads the phone's network and the owner's switches from [context] from now on. */
    fun connect(context: Context) =
        connect(
            { readRequestReach(context) },
            { settingsStore(context).manualMetered },
            { settingsStore(context).lookupsMetered },
        )

    override fun begin(manual: Boolean) {
        this.manual = manual
    }

    override fun mayAsk(): Boolean {
        val from = sources ?: return false
        return when (from.reach()) {
            RequestReach.NONE -> false
            RequestReach.UNMETERED -> true
            RequestReach.METERED -> from.always() || (manual && from.onTap())
        }
    }
}

/**
 * Whether the owner allowed the lookups of every run, or of a [manual] one, to use a network with a
 * data limit (SPEC-work-offline 6).
 */
fun lookupsMayUseAnyNetwork(context: Context, manual: Boolean): Boolean {
    val settings = settingsStore(context)
    return settings.lookupsMetered || (manual && settings.manualMetered)
}

/**
 * The library's jobs follow the owner's two switches, and those an older version queued lose their
 * wait for a network: after a switch was turned, after a restore, and at the start of the process.
 * A failure is logged and left to the next start.
 */
fun followNetworkRule(context: Context) {
    try {
        LibraryScheduler(WorkManager.getInstance(context)).followNetworkRule { manual ->
            lookupsMayUseAnyNetwork(context, manual)
        }
    } catch (e: Exception) {
        Log.w("TiggidyLibrary", "the jobs kept their network rule: $e", e)
    }
}
