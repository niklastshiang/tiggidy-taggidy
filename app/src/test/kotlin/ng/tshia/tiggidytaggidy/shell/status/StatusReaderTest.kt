package ng.tshia.tiggidytaggidy.shell.status

import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.RunPhase
import ng.tshia.tiggidytaggidy.library.RunProgressNow
import ng.tshia.tiggidytaggidy.shell.owner.PassState
import ng.tshia.tiggidytaggidy.shell.status.Known.Unknown
import ng.tshia.tiggidytaggidy.shell.status.Known.Value
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every answer each source can give, as the facts say it (SPEC-status 4): a source that throws is
 * unknown, an empty answer is a plain no.
 */
class StatusReaderTest {
    private val now = 5_000_000L
    private val none = emptyMap<String, () -> List<JobInfo>>()

    private fun reader(
        runLock: () -> Boolean = { false },
        progress: () -> RunProgressNow = { RunProgressNow(null, 0, null) },
        plugged: () -> Boolean = { true },
        lookups: () -> LookupsNow = { LookupsNow.ALLOWED },
        workLeft: () -> Int = { 0 },
        jobs: Map<String, () -> List<JobInfo>> = none,
        lastLooked: () -> Long? = { null },
        doors: () -> Doors = { Doors() },
        lastServiceEnd: () -> String? = { null },
        lowWithoutCharger: () -> Boolean = { false },
        batteryPercent: () -> Int = { 100 },
        pass: () -> PassState = { PassState.NoneYet },
        waitingForApp: () -> Int = { 0 },
        mayAsk: () -> Boolean = { false },
        networkWaiting: () -> Int = { 0 },
        waitingForModels: () -> Int = { 0 },
    ) =
        StatusReader(
            StatusSources(
                runLock,
                progress,
                plugged,
                lookups,
                workLeft,
                { name -> (jobs[name] ?: { emptyList() })() },
                lastLooked,
                doors,
                lastServiceEnd,
                lowWithoutCharger,
                batteryPercent,
                pass,
                waitingForApp,
                mayAsk,
                networkWaiting,
                waitingForModels = waitingForModels,
            ) {
                now
            },
        )

    private fun facts(
        r: StatusReader,
        blocked: Boolean = false,
        timing: Boolean = false,
        hearing: Boolean = false,
        ownerWaits: Int = 0,
    ) = r.read(blocked, timing, hearing, ownerWaits)

    private fun job(state: JobState, vararg tags: String, next: Long? = null) =
        JobInfo(state, tags.toSet(), next)

    @Test
    fun theSongsThatWaitForTheModelsAreReadAndAFailedReadIsUnknown() {
        assertEquals(Known.Value(2), facts(reader(waitingForModels = { 2 })).waitingForModels)
        val broken = reader(waitingForModels = { error("database is locked") })
        assertEquals(Known.Unknown, facts(broken).waitingForModels)
    }

    @Test
    fun aSourceThatThrowsIsUnknownAndTheOthersAreRead() {
        val boom = { error("unreadable") }
        val f =
            facts(
                reader(
                    runLock = boom,
                    plugged = boom,
                    lookups = boom,
                    networkWaiting = boom,
                    workLeft = boom,
                    lastLooked = boom,
                    jobs = LibraryJobs.all.associateWith { boom },
                ),
                blocked = true,
            )
        assertEquals(Unknown, f.runLock)
        assertEquals(Unknown, f.pluggedIn)
        assertEquals(Unknown, f.lookups)
        assertEquals(Unknown, f.networkWaiting)
        assertEquals(Unknown, f.workLeft)
        assertEquals(Unknown, f.lastLooked)
        assertEquals(Unknown, f.jobWaits)
        assertEquals(Unknown, f.continuationWaits)
        assertEquals(true, f.blocked)
        // One unknown fact leaves the others as they were read.
        val one = facts(reader(workLeft = boom, plugged = { false }, runLock = { true }))
        assertEquals(Unknown, one.workLeft)
        assertEquals(Value(false), one.pluggedIn)
        assertEquals(Value(true), one.runLock)
    }

    @Test
    fun whatTheLookupsMayAndTheSongsThatWaitForThemAreHandedOn() {
        for (now in LookupsNow.entries) {
            assertEquals(Value(now), facts(reader(lookups = { now })).lookups)
        }
        assertEquals(Value(6), facts(reader(networkWaiting = { 6 })).networkWaiting)
    }

    @Test
    fun onlyAWaitingRunOfTheOwnerForTheLookupsNeedsNoCharger() {
        fun without(name: String, read: () -> List<JobInfo>) =
            facts(reader(jobs = none + (name to read))).lookupsWithoutCharger
        val lookups = LibraryScheduler.LOOKUPS_WORK
        val manual = LibraryScheduler.MANUAL_TAG
        assertTrue(without(lookups) { listOf(job(JobState.ENQUEUED, manual)) })
        assertFalse(without(lookups) { listOf(job(JobState.ENQUEUED)) })
        assertFalse(without(lookups) { listOf(job(JobState.OTHER, manual)) })
        assertFalse(without(lookups) { error("unreadable") })
        val followUp = LibraryScheduler.FOLLOW_UP_WORK
        assertFalse(without(followUp) { listOf(job(JobState.ENQUEUED, manual)) })
    }

    @Test
    fun theProgressAndTheTimingAreHandedOnAsTheyAre() {
        val now = RunProgressNow(RunPhase.HANDING_OVER, 3, 9)
        val f = facts(reader(progress = { now }), timing = true)
        assertEquals(now, f.progress)
        assertEquals(true, f.timing)
    }

    @Test
    fun aJobWaitsOnlyWhileAnyOfTheFiveIsEnqueued() {
        fun waits(vararg answers: Pair<String, () -> List<JobInfo>>) =
            facts(reader(jobs = answers.toMap())).jobWaits
        assertEquals(Value(false), waits())
        assertEquals(
            Value(false),
            waits(LibraryScheduler.TRIGGER_WORK to { listOf(job(JobState.RUNNING)) }),
        )
        assertEquals(
            Value(false),
            waits(LibraryScheduler.CHARGING_WORK to { listOf(job(JobState.BLOCKED)) }),
        )
        assertEquals(
            Value(true),
            waits(LibraryScheduler.CHARGING_WORK to { listOf(job(JobState.ENQUEUED)) }),
        )
        assertEquals(
            Value(true),
            waits(LibraryScheduler.PERIODIC_WORK to { listOf(job(JobState.ENQUEUED)) }),
        )
        assertEquals(
            Value(true),
            waits(LibraryScheduler.LOOKUPS_WORK to { listOf(job(JobState.ENQUEUED)) }),
        )
        // One job that cannot be read does not hide one that waits, and does not pass for none.
        val boom = { error("the work database is closed") }
        assertEquals(
            Value(true),
            waits(
                LibraryScheduler.TRIGGER_WORK to boom,
                LibraryScheduler.CHARGING_WORK to { listOf(job(JobState.ENQUEUED)) },
            ),
        )
        assertEquals(Unknown, waits(LibraryScheduler.TRIGGER_WORK to boom))
    }

    @Test
    fun theFollowUpOfAStretchWaitsOnlyAsAnEnqueuedContinuation() {
        fun gap(plugged: () -> Boolean, vararg infos: JobInfo) =
            facts(
                    reader(
                        plugged = plugged,
                        jobs = mapOf(LibraryScheduler.FOLLOW_UP_WORK to { infos.toList() }),
                    ),
                )
                .continuationWaits
        val continuation = LibraryScheduler.CONTINUATION_TAG
        val manual = LibraryScheduler.MANUAL_TAG
        assertEquals(Value(false), gap({ true }))
        assertEquals(Value(false), gap({ true }, job(JobState.ENQUEUED)))
        assertEquals(Value(false), gap({ true }, job(JobState.RUNNING, continuation)))
        assertEquals(Value(true), gap({ true }, job(JobState.ENQUEUED, continuation)))
        // Unplugged it waits for the charger, unless the stretch is the owner's own.
        assertEquals(Value(false), gap({ false }, job(JobState.ENQUEUED, continuation)))
        assertEquals(Value(true), gap({ false }, job(JobState.ENQUEUED, continuation, manual)))
        assertEquals(
            Unknown,
            gap({ error("no battery status") }, job(JobState.ENQUEUED, continuation)),
        )
    }

    @Test
    fun theNextLookIsTheEnqueuedPeriodicJobsFutureTimeAndNothingElse() {
        fun next(vararg infos: JobInfo) =
            facts(reader(jobs = mapOf(LibraryScheduler.PERIODIC_WORK to { infos.toList() })))
                .nextLookAt
        assertEquals(now + 59_000, next(job(JobState.ENQUEUED, next = now + 59_000)))
        assertEquals(null, next(job(JobState.RUNNING, next = now + 59_000)))
        assertEquals(null, next(job(JobState.ENQUEUED, next = now - 1)))
        assertEquals(null, next(job(JobState.ENQUEUED, next = now)))
        assertEquals(null, next(job(JobState.ENQUEUED)))
        assertEquals(null, next())
    }

    @Test
    fun aServiceIsAskedAgainAtTheEarlierOfTheLookAndTheRetryThatHasItsCharger() {
        fun ask(retry: JobInfo?, look: Long? = now + 900_000, plugged: () -> Boolean = { true }) =
            facts(
                    reader(
                        plugged = plugged,
                        jobs =
                            mapOf(
                                LibraryScheduler.PERIODIC_WORK to
                                    {
                                        listOf(job(JobState.ENQUEUED, next = look))
                                    },
                                LibraryScheduler.CHARGING_WORK to { listOfNotNull(retry) },
                            ),
                    ),
                )
                .nextAskAt
        val soon = job(JobState.ENQUEUED, next = now + 60_000)
        assertEquals(now + 60_000, ask(soon))
        assertEquals(now + 60_000, ask(soon, look = null))
        assertEquals(now + 900_000, ask(job(JobState.ENQUEUED, next = now + 1_000_000)))
        // Without a charger, or when that is not known, the retry's time says nothing.
        assertEquals(now + 900_000, ask(soon) { false })
        assertEquals(now + 900_000, ask(soon) { error("no battery status") })
        // No retry, one that is past its time and still waits, one that runs, one without a time.
        assertEquals(now + 900_000, ask(null))
        assertEquals(now + 900_000, ask(job(JobState.ENQUEUED, next = now)))
        assertEquals(now + 900_000, ask(job(JobState.RUNNING, next = now + 60_000)))
        assertEquals(now + 900_000, ask(job(JobState.ENQUEUED)))
        assertEquals(null, ask(null, look = null))
    }

    @Test
    fun theLastLookIsWhatTheJournalSaysOrNothing() {
        assertEquals(Value(1234L), facts(reader(lastLooked = { 1234L })).lastLooked)
        assertEquals(Value(null), facts(reader(lastLooked = { null })).lastLooked)
    }

    @Test
    fun theHearingAndTheSuggestionsThatWaitAreHandedOn() {
        val f = facts(reader(), hearing = true, ownerWaits = 4)
        assertEquals(true, f.hearing)
        assertEquals(4, f.ownerWaits)
    }

    @Test
    fun theDoorsTheServiceEndAndTheBatteryAreReadOrUnknown() {
        val doors = Doors(listOf("LRCLIB"), 2, 5)
        val f =
            facts(
                reader(
                    doors = { doors },
                    lastServiceEnd = { "BATTERY_LOW" },
                    lowWithoutCharger = { true },
                    batteryPercent = { 18 },
                ),
            )
        assertEquals(Value(doors), f.doors)
        assertEquals(Value<String?>("BATTERY_LOW"), f.lastServiceEnd)
        assertEquals(Value(true), f.lowWithoutCharger)
        assertEquals(Value(18), f.batteryPercent)
        assertEquals(Value<String?>(null), facts(reader()).lastServiceEnd)
        val boom = { error("unreadable") }
        val broken =
            facts(
                reader(
                    doors = boom,
                    lastServiceEnd = boom,
                    lowWithoutCharger = boom,
                    batteryPercent = boom,
                ),
            )
        assertEquals(Unknown, broken.doors)
        assertEquals(Unknown, broken.lastServiceEnd)
        assertEquals(Unknown, broken.lowWithoutCharger)
        assertEquals(Unknown, broken.batteryPercent)
    }

    @Test
    fun theGrantPassTheCountOfTheSongsThatWaitAndThePermissionAreReadOrUnknown() {
        val f =
            facts(
                reader(pass = { PassState.Ended(3) }, waitingForApp = { 2 }, mayAsk = { true }),
            )
        assertEquals(PassState.Ended(3), f.pass)
        assertEquals(Value(2), f.waitingForApp)
        assertEquals(Value(true), f.mayAsk)
        val boom = { error("unreadable") }
        val broken = facts(reader(waitingForApp = boom, mayAsk = boom))
        assertEquals(Unknown, broken.waitingForApp)
        assertEquals(Unknown, broken.mayAsk)
    }
}

/** The five unique names of the library's jobs. */
private object LibraryJobs {
    val all =
        listOf(
            LibraryScheduler.TRIGGER_WORK,
            LibraryScheduler.FOLLOW_UP_WORK,
            LibraryScheduler.CHARGING_WORK,
            LibraryScheduler.PERIODIC_WORK,
            LibraryScheduler.LOOKUPS_WORK,
        )
}
