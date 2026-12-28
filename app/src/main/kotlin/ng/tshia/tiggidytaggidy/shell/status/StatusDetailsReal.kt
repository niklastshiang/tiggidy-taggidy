package ng.tshia.tiggidytaggidy.shell.status

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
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
 * The section's state holder: it reads the facts on [io] when [reload], [follow] or [reloadTile] is
 * asked (the screen comes to the front, every second while it is open) and publishes them. It only
 * reads: no job, no notification, no file (SPEC-status 6).
 */
class StatusDetailsController(
    scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val reader: StatusDetailsReader,
    /** Milliseconds that only go forward. */
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    private enum class Request {
        PAGE,
        FOLLOW,
        TILE,
    }

    private val requests = Channel<Request>(Channel.CONFLATED)
    private val current = MutableStateFlow<StatusDetails?>(null)
    private val currentTile = MutableStateFlow<StatusDetails?>(null)

    /** What the section shows; null before the first reading. */
    val state: StateFlow<StatusDetails?> = current.asStateFlow()

    /** What the tile shows: the same facts without the counts, which are unknown here. */
    val tile: StateFlow<StatusDetails?> = currentTile.asStateFlow()

    /** When the songs left were last counted; null before the first time. */
    private var countedAt: Long? = null

    init {
        scope.launch {
            for (request in requests) {
                try {
                    when (request) {
                        Request.TILE ->
                            currentTile.value = withContext(io) { reader.read(counting = false) }
                        Request.PAGE -> count()
                        Request.FOLLOW -> followPage()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("TiggidyShell", "the details could not be read: $e", e)
                }
            }
        }
    }

    private suspend fun count() {
        current.value = withContext(io) { reader.read() }
        countedAt = clock()
    }

    private suspend fun followPage() {
        val shown = current.value
        val last = countedAt
        if (shown == null || last == null || clock() - last >= COUNT_EVERY_MS) return count()
        val read = withContext(io) { reader.read(counting = false) }
        current.value =
            read.copy(
                workLeft = shown.workLeft,
                left = shown.left,
                waitingForApp = shown.waitingForApp,
            )
    }

    /** Reads all facts again, soon: the page comes to the front. */
    fun reload() {
        requests.trySend(Request.PAGE)
    }

    /**
     * Reads the facts of the open page again, soon. The songs left are counted again only when the
     * last count is [COUNT_EVERY_MS] old: that asks the database several times per song, and once a
     * second it kept a core of the phone busy.
     */
    fun follow() {
        requests.trySend(Request.FOLLOW)
    }

    /** Reads the tile's facts again, soon, without counting the songs left. */
    fun reloadTile() {
        requests.trySend(Request.TILE)
    }
}

/** How long the counts of the songs left stand on the open page before they are counted again. */
internal const val COUNT_EVERY_MS = 15_000L
