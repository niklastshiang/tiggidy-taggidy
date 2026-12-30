package ng.tshia.tiggidytaggidy.pipeline

import android.util.Log
import java.io.IOException
import java.util.EnumMap

/**
 * The outside services the job asks, one door each (SPEC-pipeline, "A service that does not
 * answer"). MusicBrainz's genre lookups have a door of their own: they try once, and a refusal of
 * theirs says nothing about the recording search.
 */
enum class Service(val label: String) {
    MUSICBRAINZ("MusicBrainz"),
    /** On the same host as [MUSICBRAINZ]. */
    MUSICBRAINZ_GENRE("MusicBrainz genres"),
    ACOUSTID("AcoustID"),
    COVER_ARCHIVE("Cover Art Archive"),
    LRCLIB("LRCLIB"),
}

/**
 * The doors of the services the job asks, so that the songs behind the first are not made to wait
 * for a service that does not answer (SPEC-pipeline, "A service that does not answer").
 *
 * - **Closes at once** for a condition of the service itself: a 429, a 503 (which MusicBrainz's
 *   waits did not outlast), a rate limit it names.
 * - **Closes after three in a row** for a timeout, a dropped connection or another 5xx; any proper
 *   answer, a "not found" too, sets the count to zero.
 * - **Never counted:** an answer that cannot be used for one query, a 4xx for one query, an error
 *   of one item (too many redirects), a cancelled job (also as an `IOException`), and no network at
 *   all (the run treats that as before: it is no failure of the service).
 * - **Half open:** [HOLD_MS] after it closed (or, when the service said so, as long as its
 *   `Retry-After`), the next song that needs the service makes one probe request, without the long
 *   sequence of waits ([isProbing]); success opens the door, failure closes it for another
 *   [HOLD_MS]. A new run ([reset]) lets one probe through at once; a continuation of a run does not
 *   touch the doors. So a bad moment costs a probe a run, not a night.
 *
 * The failure is the service's, not the song's: nothing is remembered in a song's memory for it.
 * [now] is a monotonic clock in milliseconds.
 *
 * In front of all doors stands the job's network rule, [mayAsk] (SPEC-work-offline 2), asked for
 * every request: while it says no, nothing is asked and the answer's reason ends in
 * [WAITS_FOR_NETWORK]. That is no failure of a service, so no door counts it. While the rule says
 * yes, one host that cannot be found is its service's failure, counted like a timeout: only when no
 * service has answered in this run and a second host cannot be found either is it the network's.
 * Null: no rule (what the owner asks for by hand).
 */
class ServiceBreaker(
    private val mayAsk: (() -> Boolean)? = null,
    private val now: () -> Long = { System.nanoTime() / NANOS_PER_MS },
) {
    private class Door {
        var failures = 0
        var closedUntil: Long? = null
        var probing = false
        var reason = ""
    }

    /** The system says there is a network, but no host can be reached: over with [reset]. */
    @Volatile private var nothingReached = false

    /** The services whose host could not be found since [reset], and whether any answered. */
    private val notFound = mutableSetOf<Service>()
    private var anyAnswered = false

    /**
     * Before each further request of one lookup (a redirect, a repeat): an [IOException] when the
     * network rule says no by now, so the lookup ends as one the network cut short.
     */
    fun checkNetwork() {
        if (waitsForNetwork()) throw IOException("the lookup may not use the network there is")
    }

    private fun waitsForNetwork(): Boolean = mayAsk != null && (nothingReached || !mayAsk.invoke())

    private val doors = EnumMap<Service, Door>(Service::class.java)

    /**
     * A request that was no answer: which [service] and why (the safe reason, see [safeReason]).
     */
    data class Failure(val service: Service, val reason: String, val noNetwork: Boolean)

    private val noted = ArrayList<Failure>()

    /**
     * Every request that was no answer since this breaker was made (the newest [MAX_NOTED]),
     * whatever the door did with it (the owner's "Look for suggestions" asks with a breaker of its
     * own and reads what it could not ask).
     */
    @Synchronized fun failures(): List<Failure> = noted.toList()

    private fun door(service: Service) = doors.getOrPut(service) { Door() }

    /** A new run begins: a closed door lets one probe through at once. */
    @Synchronized
    fun reset() {
        nothingReached = false
        notFound.clear()
        anyAnswered = false
        for (door in doors.values) {
            if (door.closedUntil != null) door.closedUntil = now()
            door.failures = 0
            door.probing = false
        }
    }

    /**
     * Why [service] would not be asked now (it is closed, or a probe is on its way); null when it
     * would. Asking changes nothing.
     */
    @Synchronized
    fun reasonClosed(service: Service): String? {
        val door = door(service)
        val until = door.closedUntil ?: return null
        return if (now() < until || door.probing) door.reason else null
    }

    /**
     * Why a request to [service] would not be made now: the network rule says no, or its door is
     * closed ([reasonClosed]); null when it would.
     */
    fun reasonNotAsked(service: Service): String? =
        if (waitsForNetwork()) WAITS_FOR_NETWORK else reasonClosed(service)

    /**
     * How long [service] stays closed until its next probe is due, in milliseconds; 0 while a probe
     * is on its way; null when it would be asked ([reasonClosed] is null). Asking changes nothing.
     */
    @Synchronized
    fun closedForMs(service: Service): Long? {
        reasonClosed(service) ?: return null
        val until = door(service).closedUntil ?: return null
        return maxOf(0L, until - now())
    }

    /** Whether any service is closed now (a probe is not yet due, or is on its way). */
    @Synchronized fun anyClosed(): Boolean = Service.entries.any { reasonClosed(it) != null }

    /** Whether the request being made for [service] is the probe of a door that was closed. */
    @Synchronized fun isProbing(service: Service): Boolean = door(service).probing

    /**
     * [ask] while [service] lets a request through; its answer is looked at by [failure] (the
     * reason when it is no answer, null when it is one). A failure is named in its reason
     * ("MusicBrainz: HTTP 503": the service and the status, and nothing a client wrote beyond that:
     * [safeReason]), [makeFailure] builds the answer for it; a service that is closed is answered
     * the same way without a request, and so is every service while the network rule says no.
     */
    fun <T> guard(
        service: Service,
        failure: (T) -> String?,
        makeFailure: (String) -> T,
        ask: () -> T,
    ): T {
        if (waitsForNetwork()) return makeFailure("${service.label}: $WAITS_FOR_NETWORK")
        enter(service)?.let {
            return makeFailure("${service.label}: not asked again for now ($it)")
        }
        val answer =
            try {
                ask()
            } catch (e: Throwable) {
                left(service)
                throw e
            }
        val raw = failure(answer)
        if (raw == null) {
            succeeded(service)
            return answer
        }
        var safe = safeReason(raw)
        var kind = kindOf(raw)
        if (HTTP.containsMatchIn(safe)) answered()
        if (mayAsk != null && raw.startsWith("network:") && kind != Kind.IGNORED) {
            // The network went while the request was under way, or was none: not the service's.
            if (kind == Kind.NO_NETWORK) hostNotFound(service)
            if (waitsForNetwork()) {
                left(service)
                return makeFailure("${service.label}: $WAITS_FOR_NETWORK")
            }
            if (kind == Kind.NO_NETWORK) {
                // There is a network, so the songs behind and the other services do not wait.
                kind = Kind.COUNTED
                safe = HOST_NOT_FOUND
            }
        }
        failed(service, kind, safe)
        return makeFailure("${service.label}: $safe")
    }

    @Synchronized
    private fun answered() {
        anyAnswered = true
    }

    /** Two hosts that cannot be found and no answer in this run: there is no internet. */
    @Synchronized
    private fun hostNotFound(service: Service) {
        notFound += if (service == Service.MUSICBRAINZ_GENRE) Service.MUSICBRAINZ else service
        if (!anyAnswered && notFound.size > 1) nothingReached = true
    }

    /** The reason the door refuses with; null lets the request through (a probe is marked). */
    @Synchronized
    private fun enter(service: Service): String? {
        val door = door(service)
        val until = door.closedUntil ?: return null
        if (door.probing || now() < until) return door.reason
        door.probing = true
        return null
    }

    @Synchronized
    private fun left(service: Service) {
        door(service).probing = false
    }

    @Synchronized
    private fun succeeded(service: Service) {
        anyAnswered = true
        val door = door(service)
        door.failures = 0
        door.closedUntil = null
        door.probing = false
    }

    @Synchronized
    private fun failed(service: Service, kind: Kind, safe: String) {
        val door = door(service)
        val probe = door.probing
        door.probing = false
        // The job's breaker lives as long as the process and nobody reads it: the newest only.
        if (noted.size >= MAX_NOTED) noted.removeAt(0)
        noted += Failure(service, safe, kind == Kind.NO_NETWORK)
        when (kind) {
            Kind.OPEN_NOW -> close(service, door, safe)
            Kind.COUNTED -> {
                door.failures++
                if (probe || door.failures >= IN_A_ROW) close(service, door, safe)
            }
            // Not the service's: the door stays as it was (a probe's turn comes again).
            Kind.IGNORED,
            Kind.NO_NETWORK -> Unit
        }
    }

    private fun close(service: Service, door: Door, safe: String) {
        val saidMs = RETRY_AFTER.find(safe)?.groupValues?.get(1)?.toLongOrNull()?.times(MS_PER_S)
        val limitMs = RATE_LIMITED.find(safe)?.groupValues?.get(1)?.toLongOrNull()
        door.closedUntil = now() + maxOf(HOLD_MS, saidMs ?: 0L, limitMs ?: 0L)
        door.failures = 0
        door.reason = safe
        Log.w(TAG, "${service.label}: $safe; not asked again for now")
    }

    private enum class Kind {
        OPEN_NOW,
        COUNTED,
        IGNORED,
        NO_NETWORK,
    }

    companion object {
        /** How long a closed door stays closed before one probe is let through. */
        const val HOLD_MS = 10 * 60_000L

        /** What [safeReason] says of a failure for want of any network (no host to be found). */
        const val NO_CONNECTION = "network: no connection"

        /** The reason when one host cannot be found while there is a network. */
        private const val HOST_NOT_FOUND = "network: host not found"

        /** How the reason of a request ends that was not made for want of a network it may use. */
        const val WAITS_FOR_NETWORK = "waits for a network"

        /** Whether [reason] is that of a request that waits for a network. */
        fun isNetworkWait(reason: String?): Boolean = reason?.endsWith(WAITS_FOR_NETWORK) == true

        private const val IN_A_ROW = 3

        /** How many failed requests [failures] keeps (a lookup makes far fewer). */
        const val MAX_NOTED = 100
        private const val NANOS_PER_MS = 1_000_000L
        private const val MS_PER_S = 1_000L
        private const val TAG = "TiggidyService"
        private val HTTP = Regex("""HTTP (\d{3})""")
        private val TOO_MANY = Regex("""^429\b""")
        private val ACOUSTID_ERROR = Regex("""AcoustID error (\d+) \(HTTP (\d{3})\)""")
        private val RETRY_AFTER = Regex("""Retry-After (\d+) s""")
        private val RATE_LIMITED = Regex("""rate limited for (\d+) ms""")
        private val NO_NETWORK =
            Regex(
                "unable to resolve host|network is unreachable|no address associated|" +
                    "unknownhost|no route to host",
                RegexOption.IGNORE_CASE,
            )
        private val CANCELLED = Regex("interrupt|cancel", RegexOption.IGNORE_CASE)

        /**
         * [reason] as the log and the answer carry it: built from what is known (a status, a
         * `Retry-After`, a kind of network failure), never copied. A client's text can hold a URL,
         * a host, a title or an artist (a query, a message of the system); none of it gets through.
         */
        fun safeReason(reason: String): String {
            val retry =
                RETRY_AFTER.find(reason)
                    ?.groupValues
                    ?.get(1)
                    ?.let { " (Retry-After $it s)" }
                    .orEmpty()
            val limit = RATE_LIMITED.find(reason)?.groupValues?.get(1)
            return when {
                limit != null -> "rate limited for $limit ms"
                ACOUSTID_ERROR.containsMatchIn(reason) ->
                    ACOUSTID_ERROR.find(reason)!!.value + retry
                HTTP.containsMatchIn(reason) -> "HTTP ${HTTP.find(reason)!!.groupValues[1]}$retry"
                TOO_MANY.containsMatchIn(reason) -> "HTTP 429$retry"
                reason.startsWith("unusable answer") -> "unusable answer"
                reason.startsWith("too many redirects") -> "too many redirects"
                reason.startsWith("network:") ->
                    when {
                        CANCELLED.containsMatchIn(reason) -> "network: cancelled"
                        NO_NETWORK.containsMatchIn(reason) -> NO_CONNECTION
                        reason.contains("time", ignoreCase = true) -> "network: timeout"
                        else -> "network: error"
                    }
                else -> "no usable answer"
            }
        }

        private fun kindOf(raw: String): Kind {
            if (Thread.currentThread().isInterrupted || CANCELLED.containsMatchIn(raw)) {
                return Kind.IGNORED
            }
            if (raw.startsWith("network:") && NO_NETWORK.containsMatchIn(raw))
                return Kind.NO_NETWORK
            val safe = safeReason(raw)
            if (RATE_LIMITED.containsMatchIn(safe)) return Kind.OPEN_NOW
            val status =
                HTTP.find(safe)?.groupValues?.get(1)?.toInt()
                    ?: return if (safe.startsWith("network:")) Kind.COUNTED else Kind.IGNORED
            return when {
                status == 429 || status == 503 -> Kind.OPEN_NOW
                status == 408 || status >= 500 -> Kind.COUNTED
                else -> Kind.IGNORED
            }
        }
    }
}
