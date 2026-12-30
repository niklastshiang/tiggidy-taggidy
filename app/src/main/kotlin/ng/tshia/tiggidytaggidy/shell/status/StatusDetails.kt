package ng.tshia.tiggidytaggidy.shell.status

import java.util.concurrent.CancellationException
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.JournalCounts
import ng.tshia.tiggidytaggidy.library.JournalRow
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.shell.owner.PassState

/** The network the phone has now (SPEC-status 14). */
enum class NetworkKind {
    NONE,
    METERED,
    UNMETERED,
}

/** How WorkManager says one of the library's jobs stands. */
enum class JobShown {
    /** Nothing is queued under its name (absent, or its last work ended). */
    NOT_QUEUED,
    ENQUEUED,
    RUNNING,
    BLOCKED,
}

/** What a queued job waits for. */
enum class JobWait {
    CHARGER,
    NETWORK,
}

/**
 * One of the library's five jobs: its unique name [work], how it [shown], what it [waits] for (a
 * waiting job only), and for the periodic one its [interval] and the next time ([nextAt], only a
 * time ahead).
 */
data class JobDetail(
    val work: String,
    val shown: Known<JobShown>,
    val waits: Known<List<JobWait>>,
    val interval: CheckInterval? = null,
    val nextAt: Long? = null,
)

/** How the door of an outside service stands. */
enum class DoorShown {
    OPEN,
    PROBING,
    CLOSED,
}

/** The door of the service named [service]; [reason] only for a closed one (the safe text). */
data class DoorDetail(val service: String, val shown: DoorShown, val reason: String? = null)

/** What the phone says (SPEC-status 14). */
data class PhoneDetails(
    val pluggedIn: Known<Boolean>,
    val percent: Known<Int>,
    val unrestricted: Known<Boolean>,
    val network: Known<NetworkKind>,
    val networkPermission: Known<Boolean>,
)

/** Everything the settings' section "What the app is doing" shows (SPEC-status 14). */
data class StatusDetails(
    val phone: PhoneDetails,
    val jobs: List<JobDetail>,
    /** The service has a song in hand now. */
    val serviceAtWork: Known<Boolean>,
    /** The last rows of the journal, the newest first. */
    val journal: Known<List<JournalRow>>,
    /** The songs with work left, as the dialog and the card count them. */
    val workLeft: Known<Int>,
    /** The counts of the work-left summary by group. */
    val left: Known<JournalCounts>,
    val waitingForApp: Known<Int>,
    val pass: PassState,
    val doors: Known<List<DoorDetail>>,
)

/** Where the section's facts come from: each may throw, and a read that throws is unknown. */
class StatusDetailsSources(
    val status: StatusSources,
    /** Null: the connectivity service cannot be read. */
    val network: () -> NetworkKind?,
    val unrestricted: () -> Boolean,
    val networkPermission: () -> Boolean,
    val interval: () -> CheckInterval,
    val serviceAtWork: () -> Boolean,
    /** The last `n` rows of the journal, the newest first. */
    val journal: (Int) -> List<JournalRow>,
    val songsLeft: () -> JournalCounts,
    val doors: () -> List<DoorDetail>,
)

/** Reads the section's facts, each as known or unknown. */
class StatusDetailsReader(private val sources: StatusDetailsSources) {
    /** With [counting] false the songs left are not counted, and the counts are unknown. */
    fun read(counting: Boolean = true): StatusDetails {
        val plugged = knownOf { sources.status.pluggedIn() }
        val network =
            when (val read = knownOf { sources.network() }) {
                is Known.Value -> read.value?.let { Known.Value(it) } ?: Known.Unknown
                Known.Unknown -> Known.Unknown
            }
        val lookups = knownOf { sources.status.lookups() }
        return StatusDetails(
            phone =
                PhoneDetails(
                    plugged,
                    knownOf { sources.status.batteryPercent() },
                    knownOf { sources.unrestricted() },
                    network,
                    knownOf { sources.networkPermission() },
                ),
            jobs = JOBS.map { job(it, plugged, lookups) },
            serviceAtWork = knownOf { sources.serviceAtWork() },
            journal = knownOf { sources.journal(ROWS_SHOWN) },
            workLeft = counted(counting) { sources.status.workLeft() },
            left = counted(counting) { sources.songsLeft() },
            waitingForApp = counted(counting) { sources.status.waitingForApp() },
            pass = sources.status.pass(),
            doors = knownOf { sources.doors() },
        )
    }

    private fun <T> counted(counting: Boolean, count: () -> T): Known<T> =
        if (counting) knownOf(count) else Known.Unknown

    private fun job(
        work: String,
        plugged: Known<Boolean>,
        lookups: Known<LookupsNow>,
    ): JobDetail {
        val infos = knownOf { sources.status.jobs(work) }
        val shown =
            when (infos) {
                Known.Unknown -> Known.Unknown
                is Known.Value -> Known.Value(strongest(infos.value))
            }
        val manual =
            (infos as? Known.Value)?.value.orEmpty().any {
                it.state == JobState.ENQUEUED && LibraryScheduler.MANUAL_TAG in it.tags
            }
        val periodic = work == LibraryScheduler.PERIODIC_WORK
        val next =
            (infos as? Known.Value)
                ?.value
                ?.firstOrNull { it.state == JobState.ENQUEUED }
                ?.nextScheduleMs
                ?.takeIf { it > sources.status.now() }
        return JobDetail(
            work = work,
            shown = shown,
            waits =
                if (shown == Known.Value(JobShown.ENQUEUED)) waits(work, plugged, lookups, manual)
                else shown.noWaits(),
            interval =
                if (periodic) (knownOf { sources.interval() } as? Known.Value)?.value else null,
            nextAt = if (periodic) next else null,
        )
    }

    /** A job that is not waiting waits for nothing; one that cannot be read says nothing. */
    private fun Known<JobShown>.noWaits(): Known<List<JobWait>> =
        when (this) {
            Known.Unknown -> Known.Unknown
            is Known.Value -> Known.Value(emptyList())
        }

    /**
     * What a queued job waits for: the run for the charger waits for the plug, the run for the
     * lookups for a network they may use and, unless the owner started it, for the plug; the others
     * are not named by a wait (SPEC-work-offline 1, 4).
     */
    private fun waits(
        work: String,
        plugged: Known<Boolean>,
        lookups: Known<LookupsNow>,
        manual: Boolean,
    ): Known<List<JobWait>> {
        val needsNetwork = work == LibraryScheduler.LOOKUPS_WORK
        val needsCharger = work == LibraryScheduler.CHARGING_WORK || (needsNetwork && !manual)
        val charger =
            when {
                !needsCharger -> false
                plugged is Known.Value -> !plugged.value
                else -> return Known.Unknown
            }
        val net =
            when {
                !needsNetwork -> false
                lookups is Known.Value ->
                    lookups.value != LookupsNow.ALLOWED &&
                        !(manual && lookups.value == LookupsNow.WAIT_BUT_A_TAP_HELPS)
                else -> return Known.Unknown
            }
        return Known.Value(
            listOfNotNull(JobWait.CHARGER.takeIf { charger }, JobWait.NETWORK.takeIf { net }),
        )
    }

    private fun strongest(infos: List<JobInfo>): JobShown =
        when {
            infos.any { it.state == JobState.RUNNING } -> JobShown.RUNNING
            infos.any { it.state == JobState.ENQUEUED } -> JobShown.ENQUEUED
            infos.any { it.state == JobState.BLOCKED } -> JobShown.BLOCKED
            else -> JobShown.NOT_QUEUED
        }

    private companion object {
        /** The rows of the journal the section shows. */
        const val ROWS_SHOWN = 5

        val JOBS =
            listOf(
                LibraryScheduler.TRIGGER_WORK,
                LibraryScheduler.PERIODIC_WORK,
                LibraryScheduler.FOLLOW_UP_WORK,
                LibraryScheduler.CHARGING_WORK,
                LibraryScheduler.LOOKUPS_WORK,
            )
    }
}

/** A fact read by [read]: a read that throws (but is not cancelled) is unknown. */
internal fun <T> knownOf(read: () -> T): Known<T> =
    try {
        Known.Value(read())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Known.Unknown
    }
