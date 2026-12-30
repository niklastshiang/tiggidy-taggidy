package ng.tshia.tiggidytaggidy.shell.status

import android.content.Context
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.JournalCounts
import ng.tshia.tiggidytaggidy.library.JournalFollowUp
import ng.tshia.tiggidytaggidy.library.JournalKind
import ng.tshia.tiggidytaggidy.library.JournalRow
import ng.tshia.tiggidytaggidy.library.JournalWhyNot
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.shell.owner.PassState
import ng.tshia.tiggidytaggidy.shell.status.Known.Unknown
import ng.tshia.tiggidytaggidy.shell.status.Known.Value
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The words of the section "What the app is doing", in both languages (SPEC-status 14, 15). */
abstract class StatusDetailsTextsBase {
    protected val context: Context = RuntimeEnvironment.getApplication()
    private val NOW = 5_000_000L

    protected fun details(
        phone: PhoneDetails =
            PhoneDetails(
                Value(true),
                Value(80),
                Value(true),
                Value(NetworkKind.UNMETERED),
                Value(true),
            ),
        jobs: List<JobDetail> = emptyList(),
        service: Known<Boolean> = Value(false),
        journal: Known<List<JournalRow>> = Value(emptyList()),
        workLeft: Known<Int> = Value(0),
        left: Known<JournalCounts> = Value(JournalCounts()),
        waiting: Known<Int> = Value(0),
        pass: PassState = PassState.NoneYet,
        doors: Known<List<DoorDetail>> = Value(emptyList()),
    ) = StatusDetails(phone, jobs, service, journal, workLeft, left, waiting, pass, doors)

    protected fun groups(details: StatusDetails) =
        detailGroups(context.resources, details, NOW) { "14:05" }

    protected fun group(groups: List<DetailGroup>, title: Int) = groups.single {
        it.title == context.getString(title)
    }

    protected fun text(groups: List<DetailGroup>) = groups.flatMap {
        listOf(it.title) + it.lines.flatMap { l -> listOf(l.label, l.value) }
    }

    protected fun value(group: DetailGroup, label: Int) =
        group.lines.single { it.label == context.getString(label) }.value

    protected fun s(id: Int, vararg args: Any) = context.getString(id, *args)

    @Test
    fun theBlocksComeInTheOrderOfTheSpec() {
        assertEquals(
            listOf(
                    R.string.status_details_phone,
                    R.string.status_details_jobs,
                    R.string.status_details_journal,
                    R.string.status_details_left,
                    R.string.status_details_access,
                    R.string.status_details_doors,
                )
                .map { context.getString(it) },
            groups(details()).map { it.title },
        )
    }

    @Test
    fun thePhoneBlockSaysEachFact() {
        val shown =
            group(
                groups(
                    details(
                        phone =
                            PhoneDetails(
                                Value(false),
                                Value(42),
                                Value(false),
                                Value(NetworkKind.METERED),
                                Value(false),
                            ),
                    ),
                ),
                R.string.status_details_phone,
            )
        assertEquals(
            s(R.string.status_details_unplugged),
            value(shown, R.string.status_details_charger),
        )
        assertEquals(
            s(R.string.status_details_percent, 42),
            value(shown, R.string.status_details_charge),
        )
        assertEquals(
            s(R.string.status_details_no),
            value(shown, R.string.status_details_battery_setting),
        )
        assertEquals(
            s(R.string.status_details_net_metered),
            value(shown, R.string.status_details_network),
        )
        assertEquals(
            s(R.string.status_details_not_allowed),
            value(shown, R.string.status_details_net_permission),
        )
        val other =
            group(
                groups(
                    details(
                        phone =
                            PhoneDetails(
                                Value(true),
                                Value(100),
                                Value(true),
                                Value(NetworkKind.NONE),
                                Value(true),
                            ),
                    ),
                ),
                R.string.status_details_phone,
            )
        assertEquals(
            s(R.string.status_details_plugged),
            value(other, R.string.status_details_charger),
        )
        assertEquals(
            s(R.string.status_details_yes),
            value(other, R.string.status_details_battery_setting),
        )
        assertEquals(
            s(R.string.status_details_net_none),
            value(other, R.string.status_details_network),
        )
        assertEquals(
            s(R.string.status_details_allowed),
            value(other, R.string.status_details_net_permission),
        )
        val unmetered = group(groups(details()), R.string.status_details_phone)
        assertEquals(
            s(R.string.status_details_net_unmetered),
            value(unmetered, R.string.status_details_network),
        )
    }

    @Test
    fun everyUnknownFactSaysSoAndNothingElse() {
        val all =
            groups(
                details(
                    phone = PhoneDetails(Unknown, Unknown, Unknown, Unknown, Unknown),
                    service = Unknown,
                    journal = Unknown,
                    workLeft = Unknown,
                    left = Unknown,
                    waiting = Unknown,
                    doors = Unknown,
                    jobs =
                        listOf(
                                LibraryScheduler.TRIGGER_WORK,
                                LibraryScheduler.PERIODIC_WORK,
                                LibraryScheduler.FOLLOW_UP_WORK,
                                LibraryScheduler.CHARGING_WORK,
                                LibraryScheduler.LOOKUPS_WORK,
                            )
                            .map { JobDetail(it, Unknown, Unknown) },
                ),
            )
        val unknown = s(R.string.status_details_unknown)
        val phone = group(all, R.string.status_details_phone)
        assertEquals(List(5) { unknown }, phone.lines.map { it.value })
        assertTrue(group(all, R.string.status_details_jobs).lines.all { it.value == unknown })
        assertEquals(
            listOf(unknown),
            group(all, R.string.status_details_journal).lines.map { it.value },
        )
        assertTrue(group(all, R.string.status_details_left).lines.all { it.value == unknown })
        assertEquals(
            unknown,
            value(
                group(all, R.string.status_details_access),
                R.string.status_details_waiting_songs,
            ),
        )
        assertEquals(
            listOf(unknown),
            group(all, R.string.status_details_doors).lines.map { it.value },
        )
    }

    private fun jobLine(
        shown: JobShown,
        waits: List<JobWait> = emptyList(),
        work: String = LibraryScheduler.TRIGGER_WORK,
        interval: CheckInterval? = null,
        next: Long? = null,
    ): String {
        val job = JobDetail(work, Value(shown), Value(waits), interval, next)
        val block = group(groups(details(jobs = listOf(job))), R.string.status_details_jobs)
        return block.lines.first().value
    }

    @Test
    fun aJobIsNamedForWhatItDoesAndItsStateIsInWords() {
        val names =
            mapOf(
                LibraryScheduler.TRIGGER_WORK to R.string.status_details_job_trigger,
                LibraryScheduler.PERIODIC_WORK to R.string.status_details_job_periodic,
                LibraryScheduler.FOLLOW_UP_WORK to R.string.status_details_job_follow_up,
                LibraryScheduler.CHARGING_WORK to R.string.status_details_job_charging,
                LibraryScheduler.LOOKUPS_WORK to R.string.status_details_job_lookups,
            )
        for ((work, name) in names) {
            val job = JobDetail(work, Value(JobShown.RUNNING), Value(emptyList()))
            val block = group(groups(details(jobs = listOf(job))), R.string.status_details_jobs)
            assertEquals(s(name), block.lines.first().label)
        }
        assertEquals(s(R.string.status_details_job_not_queued), jobLine(JobShown.NOT_QUEUED))
        assertEquals(s(R.string.status_details_job_running), jobLine(JobShown.RUNNING))
        assertEquals(s(R.string.status_details_job_blocked), jobLine(JobShown.BLOCKED))
        assertEquals(s(R.string.status_details_job_enqueued), jobLine(JobShown.ENQUEUED))
    }

    @Test
    fun aWaitingJobSaysWhatItWaitsFor() {
        assertEquals(
            s(R.string.status_details_job_charger),
            jobLine(JobShown.ENQUEUED, listOf(JobWait.CHARGER)),
        )
        assertEquals(
            s(R.string.status_details_job_network),
            jobLine(JobShown.ENQUEUED, listOf(JobWait.NETWORK)),
        )
        assertEquals(
            s(R.string.status_details_job_both),
            jobLine(JobShown.ENQUEUED, listOf(JobWait.CHARGER, JobWait.NETWORK)),
        )
    }

    @Test
    fun aWaitingJobWhoseWaitCannotBeReadSaysSo() {
        val job = JobDetail(LibraryScheduler.CHARGING_WORK, Value(JobShown.ENQUEUED), Unknown)
        val block = group(groups(details(jobs = listOf(job))), R.string.status_details_jobs)
        assertEquals(
            s(R.string.status_details_job_enqueued) + " · " + s(R.string.status_details_unknown),
            block.lines.first().value,
        )
    }

    @Test
    fun thePeriodicJobSaysItsIntervalAndItsNextTimeWhenItHasOne() {
        val line =
            jobLine(
                JobShown.ENQUEUED,
                work = LibraryScheduler.PERIODIC_WORK,
                interval = CheckInterval.HOUR_4,
                next = 5_000_000L + 601_000L,
            )
        val minutes = context.resources.getQuantityString(R.plurals.status_details_next_in, 11, 11)
        assertEquals(
            listOf(
                    s(R.string.status_details_job_enqueued),
                    s(R.string.status_details_every, s(R.string.settings_interval_240)),
                    minutes,
                )
                .joinToString(" · "),
            line,
        )
        val noNext =
            jobLine(
                JobShown.RUNNING,
                work = LibraryScheduler.PERIODIC_WORK,
                interval = CheckInterval.MIN_15,
            )
        assertEquals(
            s(R.string.status_details_job_running) +
                " · " +
                s(R.string.status_details_every, s(R.string.settings_interval_15)),
            noNext,
        )
    }

    @Test
    fun theServiceIsAtWorkOrNot() {
        fun line(at: Known<Boolean>) =
            group(groups(details(service = at)), R.string.status_details_jobs)
                .lines
                .single {
                    it.label == s(R.string.status_details_service)
                }
                .value
        assertEquals(s(R.string.status_details_service_busy), line(Value(true)))
        assertEquals(s(R.string.status_details_service_idle), line(Value(false)))
        assertEquals(s(R.string.status_details_unknown), line(Unknown))
    }

    @Test
    fun withoutAnyRowTheJournalSaysNoRunIsNoted() {
        val block = group(groups(details()), R.string.status_details_journal)
        assertEquals(listOf(DetailLine(s(R.string.status_details_journal_none), "")), block.lines)
    }

    private val ended = 1_000L

    private fun rowLine(row: JournalRow): DetailLine {
        val block =
            group(groups(details(journal = Value(listOf(row)))), R.string.status_details_journal)
        return block.lines.single()
    }

    @Test
    fun aRowOfARunWhoseLookupsWaitSaysThatARunForThemIsPlanned() {
        val line =
            rowLine(
                JournalRow(
                    JournalKind.JOB,
                    1,
                    ended,
                    false,
                    "HandedOver",
                    followUp = JournalFollowUp.NETWORK,
                ),
            )
        val planned = s(R.string.status_details_row_lookups)
        assertTrue(line.value, planned in line.value)
    }

    @Test
    fun aRowOfTheJobSaysTimeKindOutcomeStopCountsAndTheFollowUp() {
        val line =
            rowLine(
                JournalRow(
                    JournalKind.JOB,
                    1,
                    ended,
                    true,
                    "HandedOver",
                    stop = "BUDGET",
                    done = 3,
                    left = JournalCounts(queued = 12),
                    followUp = JournalFollowUp.CHARGING,
                    closed = listOf("LRCLIB", "AcoustID"),
                ),
            )
        assertEquals(
            s(R.string.status_details_row_title, "14:05", s(R.string.status_details_kind_job)),
            line.label,
        )
        for (part in
            listOf(
                s(R.string.status_details_out_handed),
                s(R.string.status_details_stopped, s(R.string.status_details_stop_budget)),
                s(R.string.status_details_row_done, 3),
                s(R.string.status_details_row_left, 12),
                s(R.string.status_details_row_charging),
                s(R.string.status_details_row_closed, "LRCLIB, AcoustID"),
                s(R.string.status_details_row_manual),
            )) {
            assertTrue("\"$part\" in \"${line.value}\"", line.value.contains(part))
        }
    }

    @Test
    fun aRowSaysItsOutcomeOnALineOfItsOwnAndWhyNoRunWasPlannedOnTheLastLine() {
        for (why in JournalWhyNot.entries) {
            val line =
                rowLine(
                    JournalRow(
                        JournalKind.JOB,
                        1,
                        ended,
                        false,
                        "HandedOver",
                        stop = "EMPTY",
                        done = 3,
                        whyNot = why,
                    ),
                )
            val lines = line.value.lines()
            // The outcome is a heading, not the first piece of a dotted list.
            assertEquals("$why", s(R.string.status_details_out_handed), lines.first())
            assertTrue("$why: the facts follow dotted", lines[1].contains(" · "))
            // The cause is one whole sentence of its own, never a clause after a colon of "no run".
            val cause = lines.last()
            assertEquals("$why", 3, lines.size)
            assertTrue("$why: \"$cause\"", cause.endsWith("."))
            assertFalse("$why: \"$cause\"", cause.contains("%"))
        }
    }

    /** The outcome table of a job's row: the heading and whether the stop fact is still said. */
    @Test
    fun aRunThatEndedWithNothingToDoHasItsOwnHeadingAndSaysItOnce() {
        class Case(
            val name: String,
            val row: JournalRow,
            val heading: Int,
            val saysStop: Boolean,
        )

        fun job(outcome: String, stop: String?, done: Int) =
            JournalRow(JournalKind.JOB, 1, ended, false, outcome, stop, done)

        val cases =
            listOf(
                Case(
                    "nothing done, nothing left",
                    job("HandedOver", "EMPTY", 0),
                    R.string.status_details_out_nothing,
                    false,
                ),
                Case(
                    "songs done, nothing left",
                    job("HandedOver", "EMPTY", 3),
                    R.string.status_details_out_handed,
                    true,
                ),
                Case(
                    "nothing done, time limit",
                    job("HandedOver", "BUDGET", 0),
                    R.string.status_details_out_handed,
                    true,
                ),
                Case(
                    "songs done, time limit",
                    job("HandedOver", "BUDGET", 3),
                    R.string.status_details_out_handed,
                    true,
                ),
                Case(
                    "only looked for songs",
                    job("QueuedOnly", null, 0),
                    R.string.status_details_out_queued,
                    false,
                ),
                Case(
                    "permission missing",
                    job("PermissionMissing", null, 0),
                    R.string.status_details_out_permission,
                    false,
                ),
                Case("failed", job("failed", null, 0), R.string.status_details_out_failed, false),
                Case(
                    "cancelled",
                    job("cancelled", null, 0),
                    R.string.status_details_out_cancelled,
                    false,
                ),
                Case(
                    "the service ran to its end with nothing to do",
                    JournalRow(JournalKind.SERVICE, 1, ended, false, "ended", "EMPTY"),
                    R.string.status_details_out_ended,
                    true,
                ),
            )
        val stop = s(R.string.status_details_stopped, s(R.string.status_details_stop_empty))
        for (case in cases) {
            val value = rowLine(case.row).value
            assertEquals(case.name, s(case.heading), value.lines().first())
            assertEquals(case.name, case.saysStop && case.row.stop == "EMPTY", value.contains(stop))
        }
        // The heading is no other heading's word, and the row still counts the songs: 0.
        val nothing = rowLine(cases.first().row).value
        assertTrue(nothing.contains(s(R.string.status_details_row_done, 0)))
        assertFalse(s(R.string.status_details_out_nothing) == s(R.string.status_details_out_handed))
    }

    @Test
    fun noSentenceOfWhyNoRunWasPlannedDeniesTheRegularLook() {
        val denial = Regex("further run|weiterer Lauf|weiteren Lauf|weitere Lauf")
        for (why in JournalWhyNot.entries) {
            val sentence =
                rowLine(
                        JournalRow(
                            JournalKind.JOB,
                            1,
                            ended,
                            false,
                            "HandedOver",
                            stop = "EMPTY",
                            done = 1,
                            whyNot = why,
                        ),
                    )
                    .value
                    .lines()
                    .last()
            assertFalse("$why: \"$sentence\"", denial.containsMatchIn(sentence))
            // Each says what kind of run is not planned: a follow-up run, or the charger's.
            val kind = Regex("follow-up run|Folgelauf|for charging|fürs Ladegerät")
            assertTrue("$why: \"$sentence\"", kind.containsMatchIn(sentence))
        }
        assertFalse(
            s(R.string.status_details_row_follow_up).contains(Regex("Next run|Nächster Lauf")),
        )
    }

    @Test
    fun noRunForChargingIsExplainedAsAPhoneThatAlreadyChargesAndARegularRunThatComes() {
        val cause = s(R.string.status_details_why_plugged)
        val words =
            if (cause.startsWith("No")) listOf("already charging", "regular run")
            else listOf("lädt schon", "reguläre Lauf")
        for (word in words) assertTrue("\"$cause\" says \"$word\"", cause.contains(word))
        assertFalse(cause.contains("Kein weiterer Lauf:"))
        assertFalse(cause.startsWith("No further run:"))
    }

    @Test
    fun aRowWithoutAFactOrACauseIsJustItsOutcome() {
        val line = rowLine(JournalRow(JournalKind.SERVICE, 1, ended, false, "cancelled"))
        assertEquals(s(R.string.status_details_out_cancelled), line.value)
    }

    @Test
    fun aRowNamesWhatWaitsAndSaysNothingWhenNoSongWaitsForARun() {
        fun row(queued: Int) =
            rowLine(
                    JournalRow(
                        JournalKind.JOB,
                        1,
                        ended,
                        false,
                        "HandedOver",
                        stop = "EMPTY",
                        left = JournalCounts(queued = queued),
                    ),
                )
                .value
        assertTrue(row(8).contains(s(R.string.status_details_row_left, 8)))
        assertFalse(row(0).contains(s(R.string.status_details_row_left, 0)))
    }

    @Test
    fun aRowOfTheServiceHasItsKindAndNoCountOfDoneSongs() {
        val line =
            rowLine(JournalRow(JournalKind.SERVICE, 1, ended, false, "ended", stop = "BATTERY_LOW"))
        assertEquals(
            s(R.string.status_details_row_title, "14:05", s(R.string.status_details_service)),
            line.label,
        )
        assertTrue(line.value.contains(s(R.string.status_details_out_ended)))
        assertTrue(
            line.value.contains(
                s(R.string.status_details_stopped, s(R.string.status_details_stop_battery)),
            ),
        )
        assertFalse(line.value.contains(s(R.string.status_details_row_done, 0)))
    }

    @Test
    fun aRefusedARowThatWasCancelledAndOneThatFailedHaveWords() {
        assertEquals(
            s(R.string.status_details_out_refused),
            rowLine(JournalRow(JournalKind.SERVICE, 1, ended, false, "refused")).value,
        )
        assertTrue(
            rowLine(JournalRow(JournalKind.SERVICE, 1, ended, false, "cancelled"))
                .value
                .contains(s(R.string.status_details_out_cancelled)),
        )
        assertTrue(
            rowLine(
                    JournalRow(
                        JournalKind.JOB,
                        1,
                        ended,
                        false,
                        "failed",
                        whyNot = JournalWhyNot.RUN_FAILED,
                    ),
                )
                .value
                .contains(s(R.string.status_details_out_failed)),
        )
    }

    @Test
    fun aRowWithNullCountsShowsNoNumberAndAnAnswerWeDoNotKnowIsPlainEnded() {
        val line =
            rowLine(
                JournalRow(
                    JournalKind.JOB,
                    1,
                    ended,
                    false,
                    "SomethingNew",
                    stop = "SOMETHING_NEW",
                    left = JournalCounts(null, null, null, null, null, null, null, null),
                ),
            )
        assertEquals(s(R.string.status_details_out_ended), line.value.lines().first())
        assertFalse(line.value.contains("SomethingNew"))
        assertFalse(line.value.contains("SOMETHING_NEW"))
        assertFalse(line.value.contains(s(R.string.status_details_row_left, 0)))
    }

    @Test
    fun noRowShowsAnEnumNameOrAnId() {
        val rows =
            JournalKind.entries.flatMap { kind ->
                listOf(
                        "HandedOver",
                        "QueuedOnly",
                        "PermissionMissing",
                        "cancelled",
                        "failed",
                        "ended",
                        "refused",
                    )
                    .flatMap { outcome ->
                        listOf(
                                "EMPTY",
                                "BUDGET",
                                "UNPLUGGED",
                                "SINK_NOT_READY",
                                "BATTERY_LOW",
                                "CANCELLED",
                                "MODEL",
                                "NOT_READY",
                                "TIME_LIMIT",
                                null,
                            )
                            .flatMap { stop ->
                                JournalFollowUp.entries.flatMap { follow ->
                                    listOf(null).plus(JournalWhyNot.entries).map { why ->
                                        JournalRow(
                                            kind,
                                            1,
                                            ended,
                                            false,
                                            outcome,
                                            stop,
                                            1,
                                            JournalCounts(1),
                                            follow,
                                            why,
                                        )
                                    }
                                }
                            }
                    }
            }
        val shown = groups(details(journal = Value(rows)))
        val all =
            group(shown, R.string.status_details_journal).lines.flatMap {
                listOf(it.label, it.value)
            }
        val raw = Regex("[A-Z]{3,}_[A-Z_]+|HandedOver|QueuedOnly|PermissionMissing|NOTHING_LEFT")
        for (t in all) assertFalse("raw name in \"$t\"", raw.containsMatchIn(t))
        assertEquals(rows.size, group(shown, R.string.status_details_journal).lines.size)
    }

    @Test
    fun theWorkLeftBlockHasTheTotalAndEveryGroup() {
        val block =
            group(
                groups(
                    details(
                        workLeft = Value(729),
                        left = Value(JournalCounts(1, 2, 3, 4, 5, 6, 7, 8)),
                    ),
                ),
                R.string.status_details_left,
            )
        assertEquals("729", value(block, R.string.status_details_left_total))
        assertEquals("1", value(block, R.string.status_details_left_queued))
        assertEquals("2", value(block, R.string.status_details_left_align))
        assertEquals("3", value(block, R.string.status_details_left_check))
        assertEquals("4", value(block, R.string.status_details_left_tempo))
        assertEquals("5", value(block, R.string.status_details_left_quality))
        assertEquals("6", value(block, R.string.status_details_left_genre))
        assertEquals("7", value(block, R.string.status_details_left_aside))
        val partial =
            group(
                groups(details(left = Value(JournalCounts(queued = 1)))),
                R.string.status_details_left,
            )
        assertEquals(
            s(R.string.status_details_unknown),
            value(partial, R.string.status_details_left_align),
        )
    }

    @Test
    fun theWriteAccessBlockSaysTheSongsAndTheStateOfThePass() {
        fun block(pass: PassState, waiting: Int = 3) =
            group(
                groups(details(pass = pass, waiting = Value(waiting))),
                R.string.status_details_access,
            )
        assertEquals("3", value(block(PassState.NoneYet), R.string.status_details_waiting_songs))
        assertEquals(
            s(R.string.status_details_pass_none),
            value(block(PassState.NoneYet), R.string.status_details_pass),
        )
        assertEquals(
            s(R.string.status_details_pass_going),
            value(block(PassState.Going), R.string.status_details_pass),
        )
        assertEquals(
            s(R.string.status_details_pass_ended_none),
            value(block(PassState.Ended(0)), R.string.status_details_pass),
        )
        assertEquals(
            context.resources.getQuantityString(R.plurals.status_details_pass_ended, 1, 1),
            value(block(PassState.Ended(1)), R.string.status_details_pass),
        )
        assertEquals(
            context.resources.getQuantityString(R.plurals.status_details_pass_ended, 2, 2),
            value(block(PassState.Ended(2)), R.string.status_details_pass),
        )
    }

    @Test
    fun everyDoorSaysOpenProbingOrClosedWithItsReason() {
        val block =
            group(
                groups(
                    details(
                        doors =
                            Value(
                                listOf(
                                    DoorDetail("LRCLIB", DoorShown.OPEN),
                                    DoorDetail("AcoustID", DoorShown.PROBING),
                                    DoorDetail("MusicBrainz", DoorShown.CLOSED, "HTTP 503"),
                                    DoorDetail("Cover Art Archive", DoorShown.CLOSED, null),
                                    DoorDetail("MusicBrainz genres", DoorShown.OPEN),
                                ),
                            ),
                    ),
                ),
                R.string.status_details_doors,
            )
        assertEquals(
            listOf(
                DetailLine("LRCLIB", s(R.string.status_details_door_open)),
                DetailLine("AcoustID", s(R.string.status_details_door_probing)),
                DetailLine("MusicBrainz", s(R.string.status_details_door_closed, "HTTP 503")),
                DetailLine("Cover Art Archive", s(R.string.status_details_door_closed_plain)),
                // The one name that is not a proper name is translated (review fix F14).
                DetailLine(
                    s(R.string.status_service_musicbrainz_genres),
                    s(R.string.status_details_door_open),
                ),
            ),
            block.lines,
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class StatusDetailsTextsEnglishTest : StatusDetailsTextsBase() {
    @Test
    fun theFollowUpWordsAndTheHeadingForNothingToDo() {
        assertEquals("Nothing to do", s(R.string.status_details_out_nothing))
        assertEquals("Follow-up run planned", s(R.string.status_details_row_follow_up))
        assertEquals(
            "No follow-up run planned: you started this run yourself.",
            s(R.string.status_details_why_manual),
        )
        assertEquals(
            "No follow-up run needed: nothing is left to do.",
            s(R.string.status_details_why_nothing),
        )
    }

    @Test
    fun anOpenDoorIsReachableAndAClosedOneIsNotAnsweringNeverOpenOrClosed() {
        assertEquals("Reachable", s(R.string.status_details_door_open))
        assertEquals("Not answering right now", s(R.string.status_details_door_closed_plain))
        assertEquals("Not answering: HTTP 503", s(R.string.status_details_door_closed, "HTTP 503"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de")
class StatusDetailsTextsGermanTest : StatusDetailsTextsBase() {
    @Test
    fun theFollowUpWordsAndTheHeadingForNothingToDo() {
        assertEquals("Nichts zu tun", s(R.string.status_details_out_nothing))
        assertEquals("Folgelauf geplant", s(R.string.status_details_row_follow_up))
        assertEquals(
            "Kein Folgelauf geplant: Du hast diesen Lauf selbst gestartet.",
            s(R.string.status_details_why_manual),
        )
        assertEquals(
            "Kein Folgelauf nötig: Es ist nichts mehr zu tun.",
            s(R.string.status_details_why_nothing),
        )
    }

    @Test
    fun anOpenDoorIsReachableAndAClosedOneIsNotAnsweringNeverOffenOrGeschlossen() {
        assertEquals("Erreichbar", s(R.string.status_details_door_open))
        assertEquals("Antwortet gerade nicht", s(R.string.status_details_door_closed_plain))
        assertEquals(
            "Antwortet nicht: HTTP 503",
            s(R.string.status_details_door_closed, "HTTP 503"),
        )
    }

    @Test
    fun theGermanWordsAreTheListsAndHaveTheirUmlauts() {
        val shown = text(groups(details(workLeft = Value(2))))
        assertTrue(shown.contains("Ladegerät"))
        assertTrue(shown.contains("Das Handy"))
        assertEquals("Was die App gerade tut", context.getString(R.string.settings_status_title))
        assertEquals("Läuft", context.getString(R.string.status_details_job_running))
        assertEquals(
            "Akkueinstellung „Uneingeschränkt“",
            context.getString(R.string.status_details_battery_setting),
        )
        val all = shown.joinToString(" ")
        for (banned in listOf("Telefon", "Ladekabel", "synchronisier", "Künstler")) {
            assertFalse(banned, all.contains(banned))
        }
    }
}
