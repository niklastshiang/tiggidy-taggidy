package ng.tshia.tiggidytaggidy.shell.status

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.RunJournal
import ng.tshia.tiggidytaggidy.library.canOpenInetSocket
import ng.tshia.tiggidytaggidy.library.checkIntervalStore
import ng.tshia.tiggidytaggidy.library.songsLeftNow
import ng.tshia.tiggidytaggidy.pipeline.AlignmentProgress
import ng.tshia.tiggidytaggidy.pipeline.Service
import ng.tshia.tiggidytaggidy.pipeline.ServiceDoors
import ng.tshia.tiggidytaggidy.pipeline.readBatteryExempt

/**
 * The details' sources on the real battery setting, network, permission, preferences, journal and
 * doors. Reading them starts no job and writes nothing: the permission is a socket that is opened
 * and closed at once and sends nothing.
 */
fun realStatusDetailsSources(context: Context): StatusDetailsSources {
    val app = context.applicationContext
    val database = QueueDatabase.shared(app)
    val journal = RunJournal(database)
    return StatusDetailsSources(
        status = realStatusSources(app),
        network = {
            val manager = app.getSystemService(ConnectivityManager::class.java)
            when (manager) {
                null -> null
                else -> {
                    val capabilities = manager.activeNetwork?.let(manager::getNetworkCapabilities)
                    when {
                        capabilities == null -> NetworkKind.NONE
                        capabilities.hasCapability(
                            NetworkCapabilities.NET_CAPABILITY_NOT_METERED,
                        ) -> NetworkKind.UNMETERED
                        else -> NetworkKind.METERED
                    }
                }
            }
        },
        unrestricted = { readBatteryExempt(app) },
        networkPermission = { canOpenInetSocket() },
        interval = { checkIntervalStore(app).interval },
        serviceAtWork = { AlignmentProgress.now.value != null },
        journal = journal::last,
        songsLeft = { songsLeftNow(app, database) },
        doors = {
            val closed = ServiceDoors.shared.closed().associateBy { it.service }
            Service.entries.map { service ->
                val door = closed[service]
                when {
                    door == null -> DoorDetail(service.label, DoorShown.OPEN)
                    // 0 ms left: the next song that needs the service makes the probe.
                    door.remainingMs == 0L -> DoorDetail(service.label, DoorShown.PROBING)
                    else -> DoorDetail(service.label, DoorShown.CLOSED, door.reason)
                }
            }
        },
    )
}

/**
 * The section's state holder: it reads the facts on [io] when [reload] or [reloadTile] is asked
 * (the screen comes to the front, every second while it is open) and publishes them. It only reads:
 * no job, no notification, no file (SPEC-status 6).
 */
class StatusDetailsController(
    scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val reader: StatusDetailsReader,
) {
    /** What is asked for: whether the songs left are counted too. */
    private val requests = Channel<Boolean>(Channel.CONFLATED)
    private val current = MutableStateFlow<StatusDetails?>(null)
    private val currentTile = MutableStateFlow<StatusDetails?>(null)

    /** What the section shows; null before the first reading. */
    val state: StateFlow<StatusDetails?> = current.asStateFlow()

    /** What the tile shows: the same facts without the counts, which are unknown here. */
    val tile: StateFlow<StatusDetails?> = currentTile.asStateFlow()

    init {
        scope.launch {
            for (counting in requests) {
                try {
                    val read = withContext(io) { reader.read(counting) }
                    (if (counting) current else currentTile).value = read
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("TiggidyShell", "the details could not be read: $e", e)
                }
            }
        }
    }

    /** Reads the facts again, soon. */
    fun reload() {
        requests.trySend(true)
    }

    /**
     * Reads the tile's facts again, soon, without counting the songs left: that asks the database
     * several times per song.
     */
    fun reloadTile() {
        requests.trySend(false)
    }
}
