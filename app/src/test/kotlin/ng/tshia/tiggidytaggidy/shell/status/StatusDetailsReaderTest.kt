package ng.tshia.tiggidytaggidy.shell.status

import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.JournalCounts
import ng.tshia.tiggidytaggidy.library.JournalFollowUp
import ng.tshia.tiggidytaggidy.library.JournalKind
import ng.tshia.tiggidytaggidy.library.JournalRow
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.RunProgressNow
import ng.tshia.tiggidytaggidy.shell.owner.PassState
import ng.tshia.tiggidytaggidy.shell.status.Known.Unknown
import ng.tshia.tiggidytaggidy.shell.status.Known.Value
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The section "What the app is doing" reads its facts (SPEC-status 14): every answer a source can
 * give, as known or unknown; a source that throws is unknown and the others are still read.
 */
class StatusDetailsReaderTest {
    private val now = 5_000_000L
    private var asked = -1

    private fun job(state: JobState, vararg tags: String, next: Long? = null) =
        JobInfo(state, tags.toSet(), next)

    private fun reader(
        plugged: () -> Boolean = { true },
        percent: () -> Int = { 80 },
        network: () -> NetworkKind? = { NetworkKind.UNMETERED },
        lookups: () -> LookupsNow = { LookupsNow.ALLOWED },
        jobs: Map<String, List<JobInfo>> = emptyMap(),
        journal: (Int) -> List<JournalRow> = { emptyList() },
        left: () -> JournalCounts = { JournalCounts() },
        workLeft: () -> Int = { 0 },
        doors: () -> List<DoorDetail> = { emptyList() },
        waitingForApp: () -> Int = { 0 },
        pass: () -> PassState = { PassState.NoneYet },
        unrestricted: () -> Boolean = { true },
        permission: () -> Boolean = { true },
        interval: () -> CheckInterval = { CheckInterval.HOUR_4 },
        service: () -> Boolean = { false },
    ) =
        StatusDetailsReader(
            StatusDetailsSources(
                StatusSources(
                    runLock = { false },
                    progress = { RunProgressNow(null, 0, null) },
                    pluggedIn = plugged,
                    lookups = lookups,
                    workLeft = workLeft,
                    jobs = { name -> jobs[name].orEmpty() },
                    lastLooked = { null },
                    batteryPercent = percent,
                    pass = pass,
                    waitingForApp = waitingForApp,
                    now = { now },
                ),
                network = network,
                unrestricted = unrestricted,
                networkPermission = permission,
                interval = interval,
                serviceAtWork = service,
                journal = {
                    asked = it
                    journal(it)
                },
                songsLeft = left,
                doors = doors,
            ),
        )

    private fun StatusDetails.job(work: String) = jobs.single { it.work == work }

    @Test
    fun aSourceThatThrowsIsUnknownAndTheOthersAreRead() {
        val boom = { error("unreadable") }
        val details =
            reader(
                    plugged = boom,
                    percent = boom,
                    network = boom,
                    jobs = emptyMap(),
                    journal = { boom() },
                    left = boom,
                    workLeft = boom,
                    doors = boom,
                    waitingForApp = boom,
                    unrestricted = boom,
                    permission = boom,
                    service = boom,
                )
                .read()
        assertEquals(
            PhoneDetails(Unknown, Unknown, Unknown, Unknown, Unknown),
            details.phone,
        )
        assertEquals(Unknown, details.journal)
        assertEquals(Unknown, details.left)
        assertEquals(Unknown, details.workLeft)
        assertEquals(Unknown, details.doors)
        assertEquals(Unknown, details.waitingForApp)
        assertEquals(Unknown, details.serviceAtWork)
        // The jobs are read on their own: a charging job that cannot say what it waits for.
        assertEquals(5, details.jobs.size)
    }

    @Test
    fun theFactsOfThePhoneAreRead() {
        val phone =
            reader(
                    plugged = { false },
                    percent = { 42 },
                    network = { NetworkKind.METERED },
                    unrestricted = { false },
                    permission = { false },
                )
                .read()
                .phone
        assertEquals(
            PhoneDetails(
                Value(false),
                Value(42),
                Value(false),
                Value(NetworkKind.METERED),
                Value(false),
            ),
            phone,
        )
    }

    @Test
    fun aConnectivityServiceThatAnswersNullIsUnknownAndNoNetworkIsNone() {
        assertEquals(Unknown, reader(network = { null }).read().phone.network)
        assertEquals(
            Value(NetworkKind.NONE),
            reader(network = { NetworkKind.NONE }).read().phone.network,
        )
    }

    @Test
    fun theFiveJobsAreListedInOrderAndAnAbsentOneIsNotQueued() {
        val details = reader().read()
        assertEquals(
            listOf(
                LibraryScheduler.TRIGGER_WORK,
                LibraryScheduler.PERIODIC_WORK,
                LibraryScheduler.FOLLOW_UP_WORK,
                LibraryScheduler.CHARGING_WORK,
                LibraryScheduler.LOOKUPS_WORK,
            ),
            details.jobs.map { it.work },
        )
        assertEquals(List(5) { Value(JobShown.NOT_QUEUED) }, details.jobs.map { it.shown })
        assertEquals(List(5) { Value(emptyList<JobWait>()) }, details.jobs.map { it.waits })
    }

    @Test
    fun everyStateWorkManagerGivesIsNamed() {
        val states =
            mapOf(
                JobState.ENQUEUED to JobShown.ENQUEUED,
                JobState.RUNNING to JobShown.RUNNING,
                JobState.BLOCKED to JobShown.BLOCKED,
                JobState.OTHER to JobShown.NOT_QUEUED,
            )
        for ((state, shown) in states) {
            val details =
                reader(jobs = mapOf(LibraryScheduler.TRIGGER_WORK to listOf(job(state)))).read()
            assertEquals(state.name, Value(shown), details.job(LibraryScheduler.TRIGGER_WORK).shown)
        }
    }

    @Test
    fun aRunningPieceOfWorkBeatsAWaitingOneAndAnEndedOneSaysNothing() {
        val works = listOf(job(JobState.OTHER), job(JobState.ENQUEUED), job(JobState.RUNNING))
        val details = reader(jobs = mapOf(LibraryScheduler.FOLLOW_UP_WORK to works)).read()
        assertEquals(Value(JobShown.RUNNING), details.job(LibraryScheduler.FOLLOW_UP_WORK).shown)
    }

    @Test
    fun aJobWhoseWorkCannotBeReadIsUnknownAndTheOthersAreRead() {
        val sources =
            StatusDetailsSources(
                StatusSources(
                    runLock = { false },
                    progress = { RunProgressNow(null, 0, null) },
                    pluggedIn = { true },
                    lookups = { LookupsNow.ALLOWED },
                    workLeft = { 0 },
                    jobs = { name ->
                        if (name == LibraryScheduler.CHARGING_WORK) error("no") else emptyList()
                    },
                    lastLooked = { null },
                ),
                network = { NetworkKind.UNMETERED },
                unrestricted = { true },
                networkPermission = { true },
                interval = { CheckInterval.HOUR_1 },
                serviceAtWork = { false },
                journal = { emptyList() },
                songsLeft = { JournalCounts() },
                doors = { emptyList() },
            )
        val details = StatusDetailsReader(sources).read()
        assertEquals(Unknown, details.job(LibraryScheduler.CHARGING_WORK).shown)
        assertEquals(Unknown, details.job(LibraryScheduler.CHARGING_WORK).waits)
        assertEquals(Value(JobShown.NOT_QUEUED), details.job(LibraryScheduler.TRIGGER_WORK).shown)
    }

    @Test
    fun theWaitingChargingJobWaitsForTheChargerOnly() {
        val queued = mapOf(LibraryScheduler.CHARGING_WORK to listOf(job(JobState.ENQUEUED)))
        fun waits(plugged: () -> Boolean) =
            reader(
                    plugged = plugged,
                    network = { NetworkKind.NONE },
                    lookups = { LookupsNow.WAIT },
                    jobs = queued,
                )
                .read()
                .job(LibraryScheduler.CHARGING_WORK)
                .waits
        assertEquals(Value(listOf(JobWait.CHARGER)), waits { false })
        assertEquals(Value(emptyList<JobWait>()), waits { true })
        assertEquals(Unknown, waits { error("no battery") })
    }

    @Test
    fun theWaitingRunForTheLookupsWaitsForTheChargerAndForTheNetworkAsTheFactsSay() {
        fun waits(vararg tags: String, plugged: () -> Boolean, lookups: () -> LookupsNow) =
            reader(
                    plugged = plugged,
                    lookups = lookups,
                    jobs =
                        mapOf(
                            LibraryScheduler.LOOKUPS_WORK to listOf(job(JobState.ENQUEUED, *tags)),
                        ),
                )
                .read()
                .job(LibraryScheduler.LOOKUPS_WORK)
                .waits
        val network = Value(listOf(JobWait.NETWORK))
        val nothing = Value(emptyList<JobWait>())
        assertEquals(
            Value(listOf(JobWait.CHARGER, JobWait.NETWORK)),
            waits(plugged = { false }) { LookupsNow.WAIT },
        )
        assertEquals(
            Value(listOf(JobWait.CHARGER)),
            waits(plugged = { false }) { LookupsNow.ALLOWED },
        )
        assertEquals(network, waits(plugged = { true }) { LookupsNow.OFFLINE })
        assertEquals(network, waits(plugged = { true }) { LookupsNow.WAIT_BUT_A_TAP_HELPS })
        assertEquals(nothing, waits(plugged = { true }) { LookupsNow.ALLOWED })
        assertEquals(Unknown, waits(plugged = { error("no battery") }) { LookupsNow.ALLOWED })
        assertEquals(Unknown, waits(plugged = { true }) { error("no settings") })
        // After a run the owner started: no charger, and any network once that is allowed.
        val manual = LibraryScheduler.MANUAL_TAG
        assertEquals(network, waits(manual, plugged = { false }) { LookupsNow.WAIT })
        assertEquals(
            nothing,
            waits(manual, plugged = { false }) { LookupsNow.WAIT_BUT_A_TAP_HELPS },
        )
    }

    @Test
    fun theOtherWaitingJobsWaitForNothingNamed() {
        val queued = JobInfo(JobState.ENQUEUED, emptySet(), null)
        val works =
            listOf(
                LibraryScheduler.FOLLOW_UP_WORK,
                LibraryScheduler.TRIGGER_WORK,
                LibraryScheduler.PERIODIC_WORK,
            )
        val details =
            reader(
                    plugged = { false },
                    lookups = { LookupsNow.WAIT },
                    jobs = works.associateWith { listOf(queued) },
                )
                .read()
        for (work in works) assertEquals(Value(emptyList<JobWait>()), details.job(work).waits)
    }

    @Test
    fun aJobThatIsNotQueuedWaitsForNothingEvenWithoutTheCharger() {
        val running = mapOf(LibraryScheduler.CHARGING_WORK to listOf(job(JobState.RUNNING)))
        val details =
            reader(plugged = { false }, network = { NetworkKind.NONE }, jobs = running).read()
        assertEquals(Value(emptyList<JobWait>()), details.job(LibraryScheduler.CHARGING_WORK).waits)
    }

    @Test
    fun thePeriodicJobHasItsIntervalAndOnlyAFutureNextTime() {
        val ahead =
            reader(
                    jobs =
                        mapOf(
                            LibraryScheduler.PERIODIC_WORK to
                                listOf(job(JobState.ENQUEUED, next = now + 60_000)),
                        ),
                )
                .read()
                .job(LibraryScheduler.PERIODIC_WORK)
        assertEquals(CheckInterval.HOUR_4, ahead.interval)
        assertEquals(now + 60_000, ahead.nextAt)
        for (next in listOf(now - 1, now, null)) {
            val other =
                reader(
                        jobs =
                            mapOf(
                                LibraryScheduler.PERIODIC_WORK to
                                    listOf(job(JobState.ENQUEUED, next = next)),
                            ),
                    )
                    .read()
                    .job(LibraryScheduler.PERIODIC_WORK)
            assertEquals("next $next", null, other.nextAt)
        }
        val running =
            reader(
                    jobs =
                        mapOf(
                            LibraryScheduler.PERIODIC_WORK to
                                listOf(job(JobState.RUNNING, next = now + 60_000)),
                        ),
                )
                .read()
                .job(LibraryScheduler.PERIODIC_WORK)
        assertEquals("a running job says no next time", null, running.nextAt)
        assertEquals(null, reader().read().job(LibraryScheduler.TRIGGER_WORK).interval)
    }

    @Test
    fun anUnreadableIntervalLeavesTheJobWithoutOne() {
        val details = reader(interval = { error("no prefs") }).read()
        assertEquals(null, details.job(LibraryScheduler.PERIODIC_WORK).interval)
    }

    @Test
    fun theJournalIsAskedForItsLastFiveRowsAndAnEmptyOneIsKnown() {
        assertEquals(Value(emptyList<JournalRow>()), reader().read().journal)
        assertEquals(5, asked)
    }

    @Test
    fun everyKindOfRowComesThroughAsItWasWritten() {
        val rows =
            listOf(
                JournalRow(JournalKind.JOB, 1, 2, false, "HandedOver", stop = "BUDGET", done = 3),
                JournalRow(JournalKind.SERVICE, 3, 4, true, "refused"),
                JournalRow(JournalKind.SERVICE, 5, 6, false, "cancelled"),
                JournalRow(
                    JournalKind.JOB,
                    7,
                    8,
                    false,
                    "failed",
                    left = JournalCounts(null, null, null, null, null, null, null, null),
                    followUp = JournalFollowUp.CHARGING,
                ),
            )
        assertEquals(Value(rows), reader(journal = { rows }).read().journal)
    }

    @Test
    fun theWorkLeftTheCountsTheWaitingSongsAndThePassAreRead() {
        val counts = JournalCounts(1, 2, 3, 4, 5, 6, 7, 8)
        val details =
            reader(
                    left = { counts },
                    workLeft = { 12 },
                    waitingForApp = { 8 },
                    pass = { PassState.Ended(2) },
                    service = { true },
                )
                .read()
        assertEquals(Value(counts), details.left)
        assertEquals(Value(12), details.workLeft)
        assertEquals(Value(8), details.waitingForApp)
        assertEquals(PassState.Ended(2), details.pass)
        assertEquals(Value(true), details.serviceAtWork)
    }

    @Test
    fun theDoorsComeAsTheSourceGivesThem() {
        val doors =
            listOf(
                DoorDetail("LRCLIB", DoorShown.OPEN),
                DoorDetail("AcoustID", DoorShown.PROBING),
                DoorDetail("MusicBrainz", DoorShown.CLOSED, "HTTP 503"),
            )
        assertEquals(Value(doors), reader(doors = { doors }).read().doors)
    }
}
