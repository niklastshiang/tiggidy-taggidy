package ng.tshia.tiggidytaggidy.shell.status

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.MediaStore
import androidx.work.WorkInfo
import androidx.work.WorkManager
import ng.tshia.tiggidytaggidy.library.JournalKind
import ng.tshia.tiggidytaggidy.library.LibraryRun
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.RunJournal
import ng.tshia.tiggidytaggidy.library.RunProgress
import ng.tshia.tiggidytaggidy.library.RunProgressNow
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.batteryPercent
import ng.tshia.tiggidytaggidy.library.existingSongsStore
import ng.tshia.tiggidytaggidy.library.isPluggedIn
import ng.tshia.tiggidytaggidy.library.networkAndChargerWork
import ng.tshia.tiggidytaggidy.library.songsWaitingForModels
import ng.tshia.tiggidytaggidy.library.songsWithWorkLeft
import ng.tshia.tiggidytaggidy.pipeline.RequestReach
import ng.tshia.tiggidytaggidy.pipeline.ServiceDoors
import ng.tshia.tiggidytaggidy.pipeline.isBatteryLow
import ng.tshia.tiggidytaggidy.pipeline.lookupsMayUseAnyNetwork
import ng.tshia.tiggidytaggidy.pipeline.readRequestReach
import ng.tshia.tiggidytaggidy.pipeline.songExtras
import ng.tshia.tiggidytaggidy.shell.owner.GrantPassOutcome
import ng.tshia.tiggidytaggidy.shell.owner.PassState
import ng.tshia.tiggidytaggidy.shell.owner.waitingForTheApp

/** How WorkManager says a job stands, reduced to what the card asks (SPEC-status 6, 2d, 8). */
enum class JobState {
    ENQUEUED,
    RUNNING,
    BLOCKED,
    OTHER,
}

/** One piece of work of a library job: its [state], its tags and the next time it is due. */
data class JobInfo(val state: JobState, val tags: Set<String>, val nextScheduleMs: Long?)

/**
 * Where the card's facts come from (SPEC-status 5): each is read on demand, off the main thread,
 * and may throw; a read that throws is an unknown fact. Reading starts no job and writes nothing.
 */
class StatusSources(
    val runLock: () -> Boolean,
    val progress: () -> RunProgressNow,
    /** Throws when the battery status is missing. */
    val pluggedIn: () -> Boolean,
    /** Whether the lookups may use the network there is. */
    val lookups: () -> LookupsNow,
    val workLeft: () -> Int,
    /** The pieces of work under a unique name; an empty list: none (absent). */
    val jobs: (String) -> List<JobInfo>,
    /** When the journal's last job row ended; null: no row. */
    val lastLooked: () -> Long?,
    /** The doors of the outside services and the songs due for them. */
    val doors: () -> Doors = { Doors() },
    /** What the last run of the service ended with (a `LoopEnd` name); null: no row. */
    val lastServiceEnd: () -> String? = { null },
    val lowWithoutCharger: () -> Boolean = { false },
    val batteryPercent: () -> Int = { 100 },
    /** The grant passes' state since the app came to the front. */
    val pass: () -> PassState = { PassState.NoneYet },
    /** How many songs wait for the app (the notification's count). */
    val waitingForApp: () -> Int = { 0 },
    /** The app holds the permission to manage media. */
    val mayAsk: () -> Boolean = { false },
    /** The songs among those with work left that wait for a lookup. */
    val networkWaiting: () -> Int = { 0 },
    /** The songs among [networkWaiting] that have work for the charger too. */
    val networkAndCharger: () -> Int = { 0 },
    /** The songs among those with work left that only wait for the lyrics' models. */
    val waitingForModels: () -> Int = { 0 },
    val now: () -> Long = System::currentTimeMillis,
)

/** Reads every fact the resolver needs, each as known or unknown (SPEC-status 4). */
class StatusReader(private val sources: StatusSources) {
    /** [blocked] and [timing] come from the list's own state and the service's progress. */
    fun read(
        blocked: Boolean,
        timing: Boolean,
        hearing: Boolean = false,
        ownerWaits: Int = 0,
    ): StatusFacts {
        val now = sources.now()
        val plugged = known { sources.pluggedIn() }
        val libraryJobs = JOBS.map { name -> name to known { sources.jobs(name) } }
        val jobsOf = { name: String ->
            libraryJobs.first { it.first == name }.second
        }
        val waits = libraryJobs.map { (_, jobs) ->
            when (jobs) {
                is Known.Value -> Known.Value(jobs.value.any { it.state == JobState.ENQUEUED })
                Known.Unknown -> Known.Unknown
            }
        }
        val jobWaits =
            when {
                waits.any { it.isTrue() } -> Known.Value(true)
                waits.any { it is Known.Unknown } -> Known.Unknown
                else -> Known.Value(false)
            }
        val continuation =
            when (val follow = jobsOf(LibraryScheduler.FOLLOW_UP_WORK)) {
                Known.Unknown -> Known.Unknown
                is Known.Value -> {
                    val waiting =
                        follow.value.filter {
                            it.state == JobState.ENQUEUED &&
                                LibraryScheduler.CONTINUATION_TAG in it.tags
                        }
                    when {
                        waiting.isEmpty() -> Known.Value(false)
                        // A manual stretch carries on without the charger; others need it.
                        waiting.any { LibraryScheduler.MANUAL_TAG in it.tags } -> Known.Value(true)
                        else -> plugged
                    }
                }
            }
        val nextOf = { name: String ->
            (jobsOf(name) as? Known.Value)
                ?.value
                ?.firstOrNull { it.state == JobState.ENQUEUED }
                ?.nextScheduleMs
                ?.takeIf { it > now }
        }
        val next = nextOf(LibraryScheduler.PERIODIC_WORK)
        // The retry waits for the charger: its time says something only while the phone has one.
        val retry = if (plugged.isTrue()) nextOf(LibraryScheduler.CHARGING_WORK) else null
        val lookupsWithoutCharger =
            (jobsOf(LibraryScheduler.LOOKUPS_WORK) as? Known.Value)?.value.orEmpty().any {
                it.state == JobState.ENQUEUED && LibraryScheduler.MANUAL_TAG in it.tags
            }
        return StatusFacts(
            blocked = blocked,
            runLock = known { sources.runLock() },
            progress = sources.progress(),
            timing = timing,
            hearing = hearing,
            ownerWaits = ownerWaits,
            doors = known { sources.doors() },
            lastServiceEnd = known { sources.lastServiceEnd() },
            lowWithoutCharger = known { sources.lowWithoutCharger() },
            batteryPercent = known { sources.batteryPercent() },
            pass = sources.pass(),
            waitingForApp = known { sources.waitingForApp() },
            mayAsk = known { sources.mayAsk() },
            pluggedIn = plugged,
            workLeft = known { sources.workLeft() },
            waitingForModels = known { sources.waitingForModels() },
            networkWaiting = known { sources.networkWaiting() },
            networkAndCharger = known { sources.networkAndCharger() },
            lookupsWithoutCharger = lookupsWithoutCharger,
            lookups = known { sources.lookups() },
            jobWaits = jobWaits,
            continuationWaits = continuation,
            lastLooked = known { sources.lastLooked() },
            nextLookAt = next,
            retryAt = retry,
        )
    }

    private fun <T> known(read: () -> T): Known<T> = knownOf(read)

    private companion object {
        val JOBS =
            listOf(
                LibraryScheduler.TRIGGER_WORK,
                LibraryScheduler.FOLLOW_UP_WORK,
                LibraryScheduler.CHARGING_WORK,
                LibraryScheduler.PERIODIC_WORK,
                LibraryScheduler.LOOKUPS_WORK,
            )
    }
}

/** The sources on the real run lock, battery, network, WorkManager, queue and journal. */
fun realStatusSources(context: Context): StatusSources {
    val app = context.applicationContext
    val database = QueueDatabase.shared(app)
    val battery = {
        app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: error("the battery status is missing")
    }
    val journal = RunJournal(database)
    return StatusSources(
        runLock = LibraryRun::isRunning,
        progress = { RunProgress.shared.state.value },
        pluggedIn = { isPluggedIn(battery()) },
        lookups = { lookupsNow(app) },
        workLeft = { songsWithWorkLeft(app, database) },
        jobs = { name ->
            WorkManager.getInstance(app).getWorkInfosForUniqueWork(name).get().map {
                JobInfo(
                    when (it.state) {
                        WorkInfo.State.ENQUEUED -> JobState.ENQUEUED
                        WorkInfo.State.RUNNING -> JobState.RUNNING
                        WorkInfo.State.BLOCKED -> JobState.BLOCKED
                        else -> JobState.OTHER
                    },
                    it.tags,
                    it.nextScheduleTimeMillis.takeIf { time -> time != Long.MAX_VALUE },
                )
            }
        },
        lastLooked = {
            journal.last(KEPT_FOR_LOOK).firstOrNull { it.kind == JournalKind.JOB }?.ended
        },
        doors = {
            val doors = ServiceDoors.shared
            val queue = SongQueue(database)
            Doors(
                closed = doors.closed().map { it.service.label },
                lyricsWaiting = doors.songsWaitingForLyrics(),
                // The songs due for a service, as the job counts them (it asks for them again).
                due =
                    (songExtras(app, database, queue, doors.breaker).due() - queue.waitingUris())
                        .size,
            )
        },
        lastServiceEnd = {
            journal.last(KEPT_FOR_LOOK).firstOrNull { it.kind == JournalKind.SERVICE }?.stop
        },
        lowWithoutCharger = {
            val status = battery()
            !isPluggedIn(status) && isBatteryLow(batteryPercent(status))
        },
        batteryPercent = { batteryPercent(battery()) },
        pass = GrantPassOutcome::state,
        waitingForApp = { waitingForTheApp(app).count() },
        mayAsk = { MediaStore.canManageMedia(app) },
        networkWaiting = {
            SongQueue(database).networkWaitingUris(existingSongsStore(app).workOnExisting).size
        },
        networkAndCharger = { networkAndChargerWork(app, database) },
        waitingForModels = { songsWaitingForModels(app, database) },
    )
}

/** Whether the lookups may use the network there is, by the rule of the job's own requests. */
private fun lookupsNow(context: Context): LookupsNow {
    val always = lookupsMayUseAnyNetwork(context, manual = false)
    val reach = readRequestReach(context)
    return when {
        reach == RequestReach.UNMETERED -> LookupsNow.ALLOWED
        always -> if (reach == RequestReach.METERED) LookupsNow.ALLOWED else LookupsNow.OFFLINE
        reach == RequestReach.METERED && lookupsMayUseAnyNetwork(context, manual = true) ->
            LookupsNow.WAIT_BUT_A_TAP_HELPS
        else -> LookupsNow.WAIT
    }
}

private const val KEPT_FOR_LOOK = 20
