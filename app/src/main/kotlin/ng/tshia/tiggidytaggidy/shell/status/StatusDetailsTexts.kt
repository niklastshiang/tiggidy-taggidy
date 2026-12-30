package ng.tshia.tiggidytaggidy.shell.status

import android.content.res.Resources
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.JournalCounts
import ng.tshia.tiggidytaggidy.library.JournalFollowUp
import ng.tshia.tiggidytaggidy.library.JournalKind
import ng.tshia.tiggidytaggidy.library.JournalRow
import ng.tshia.tiggidytaggidy.library.JournalWhyNot
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.pipeline.Service
import ng.tshia.tiggidytaggidy.shell.owner.PassState
import ng.tshia.tiggidytaggidy.shell.settings.label

/** One line of the section: a [label] and what it says, [value] (empty: the label stands alone). */
data class DetailLine(val label: String, val value: String)

/** A block of lines under a [title]. */
data class DetailGroup(val title: String, val lines: List<DetailLine>)

/**
 * The words of the section "What the app is doing" (SPEC-status 14, 15): the blocks of lines for
 * [details], in the order of the spec; [now] is the clock for "next in about", [time] writes a time
 * of day. The models' block is the screen's own. Nothing here is a raw name of the journal: a word
 * that is not known reads as plain "Ended".
 */
fun detailGroups(
    resources: Resources,
    details: StatusDetails,
    now: Long,
    time: (Long) -> String,
): List<DetailGroup> {
    val texts = DetailTexts(resources, now, time)
    return listOf(
        texts.phone(details.phone),
        texts.jobs(details),
        texts.journal(details.journal),
        texts.left(details),
        texts.access(details),
        texts.doors(details.doors),
    )
}

private class DetailTexts(
    private val resources: Resources,
    private val now: Long,
    private val time: (Long) -> String,
) {
    private fun s(id: Int, vararg args: Any) = resources.getString(id, *args)

    private val unknown
        get() = s(R.string.status_details_unknown)

    private fun <T> Known<T>.say(words: (T) -> String): String =
        when (this) {
            Known.Unknown -> unknown
            is Known.Value -> words(value)
        }

    private fun yesNo(on: Boolean) =
        s(if (on) R.string.status_details_yes else R.string.status_details_no)

    fun phone(phone: PhoneDetails) =
        DetailGroup(
            s(R.string.status_details_phone),
            listOf(
                DetailLine(
                    s(R.string.status_details_charger),
                    phone.pluggedIn.say {
                        s(
                            if (it) R.string.status_details_plugged
                            else R.string.status_details_unplugged,
                        )
                    },
                ),
                DetailLine(
                    s(R.string.status_details_charge),
                    phone.percent.say { s(R.string.status_details_percent, it) },
                ),
                DetailLine(
                    s(R.string.status_details_battery_setting),
                    phone.unrestricted.say(::yesNo),
                ),
                DetailLine(
                    s(R.string.status_details_network),
                    phone.network.say {
                        s(
                            when (it) {
                                NetworkKind.NONE -> R.string.status_details_net_none
                                NetworkKind.METERED -> R.string.status_details_net_metered
                                NetworkKind.UNMETERED -> R.string.status_details_net_unmetered
                            },
                        )
                    },
                ),
                DetailLine(
                    s(R.string.status_details_net_permission),
                    phone.networkPermission.say {
                        s(
                            if (it) R.string.status_details_allowed
                            else R.string.status_details_not_allowed,
                        )
                    },
                ),
            ),
        )

    fun jobs(details: StatusDetails) =
        DetailGroup(
            s(R.string.status_details_jobs),
            details.jobs.map(::job) +
                DetailLine(
                    s(R.string.status_details_service),
                    details.serviceAtWork.say {
                        s(
                            if (it) R.string.status_details_service_busy
                            else R.string.status_details_service_idle,
                        )
                    },
                ),
        )

    private fun job(job: JobDetail): DetailLine {
        val name =
            when (job.work) {
                LibraryScheduler.TRIGGER_WORK -> R.string.status_details_job_trigger
                LibraryScheduler.PERIODIC_WORK -> R.string.status_details_job_periodic
                LibraryScheduler.FOLLOW_UP_WORK -> R.string.status_details_job_follow_up
                LibraryScheduler.LOOKUPS_WORK -> R.string.status_details_job_lookups
                else -> R.string.status_details_job_charging
            }
        val shown = job.shown
        val state =
            when (shown) {
                Known.Unknown -> return DetailLine(s(name), unknown)
                is Known.Value -> shown.value
            }
        val parts = mutableListOf(stateWords(state, job.waits))
        job.interval?.let { parts += s(R.string.status_details_every, s(it.label)) }
        job.nextAt?.let {
            val minutes = ((it - now + 59_999) / 60_000).toInt().coerceAtLeast(1)
            parts += resources.getQuantityString(R.plurals.status_details_next_in, minutes, minutes)
        }
        return DetailLine(s(name), parts.joinToString(SEPARATOR))
    }

    private fun stateWords(state: JobShown, waits: Known<List<JobWait>>): String =
        when (state) {
            JobShown.NOT_QUEUED -> s(R.string.status_details_job_not_queued)
            JobShown.RUNNING -> s(R.string.status_details_job_running)
            JobShown.BLOCKED -> s(R.string.status_details_job_blocked)
            JobShown.ENQUEUED ->
                when (waits) {
                    Known.Unknown -> s(R.string.status_details_job_enqueued) + SEPARATOR + unknown
                    is Known.Value ->
                        when (waits.value.toSet()) {
                            setOf(JobWait.CHARGER) -> s(R.string.status_details_job_charger)
                            setOf(JobWait.NETWORK) -> s(R.string.status_details_job_network)
                            setOf(JobWait.CHARGER, JobWait.NETWORK) ->
                                s(R.string.status_details_job_both)
                            else -> s(R.string.status_details_job_enqueued)
                        }
                }
        }

    fun journal(journal: Known<List<JournalRow>>) =
        DetailGroup(
            s(R.string.status_details_journal),
            when (journal) {
                Known.Unknown -> listOf(DetailLine(s(R.string.status_details_journal), unknown))
                is Known.Value ->
                    if (journal.value.isEmpty()) {
                        listOf(DetailLine(s(R.string.status_details_journal_none), ""))
                    } else {
                        journal.value.map(::row)
                    }
            },
        )

    private fun row(row: JournalRow): DetailLine {
        val kind =
            s(
                if (row.kind == JournalKind.JOB) R.string.status_details_kind_job
                else R.string.status_details_service,
            )
        // The outcome stands on a line of its own, like a heading; the facts follow dotted under it
        // and the one sentence that says why no run was planned closes the row (review fix F19).
        val parts = mutableListOf<String>()
        // A job's run that did nothing and found nothing left says it in its heading, once.
        val nothingToDo = row.kind == JournalKind.JOB && row.nothingToDo
        if (!nothingToDo) stop(row.stop)?.let { parts += s(R.string.status_details_stopped, it) }
        if (row.kind == JournalKind.JOB) parts += s(R.string.status_details_row_done, row.done)
        // Only the songs that really wait for a run, named as the card names them; 0 says nothing.
        row.left.queued?.takeIf { it > 0 }?.let { parts += s(R.string.status_details_row_left, it) }
        when (row.followUp) {
            JournalFollowUp.FOLLOW_UP -> parts += s(R.string.status_details_row_follow_up)
            JournalFollowUp.CHARGING -> parts += s(R.string.status_details_row_charging)
            JournalFollowUp.NETWORK -> parts += s(R.string.status_details_row_lookups)
            JournalFollowUp.NONE -> Unit
        }
        if (row.closed.isNotEmpty()) {
            parts +=
                s(
                    R.string.status_details_row_closed,
                    row.closed.joinToString(", ") { serviceName(it) },
                )
        }
        if (row.manual) parts += s(R.string.status_details_row_manual)
        val noRun = row.whyNot?.takeIf { row.followUp == JournalFollowUp.NONE }?.let(::why)
        return DetailLine(
            s(R.string.status_details_row_title, time(row.ended), kind),
            listOfNotNull(
                    if (nothingToDo) s(R.string.status_details_out_nothing) else outcome(row),
                    parts.takeIf { it.isNotEmpty() }?.joinToString(SEPARATOR),
                    noRun,
                )
                .joinToString("\n"),
        )
    }

    /** A run handed over to the pipeline that did no song and ended because nothing was left. */
    private val JournalRow.nothingToDo: Boolean
        get() = outcome == "HandedOver" && done == 0 && stop == "EMPTY"

    private fun outcome(row: JournalRow) =
        s(
            when (row.outcome) {
                "HandedOver" -> R.string.status_details_out_handed
                "QueuedOnly" -> R.string.status_details_out_queued
                "PermissionMissing" -> R.string.status_details_out_permission
                "cancelled" -> R.string.status_details_out_cancelled
                "failed" -> R.string.status_details_out_failed
                "refused" -> R.string.status_details_out_refused
                else -> R.string.status_details_out_ended
            },
        )

    private fun stop(stop: String?): String? =
        when (stop) {
            "EMPTY" -> R.string.status_details_stop_empty
            "BUDGET" -> R.string.status_details_stop_budget
            "UNPLUGGED" -> R.string.status_details_stop_unplugged
            "SINK_NOT_READY",
            "NOT_READY" -> R.string.status_details_stop_not_ready
            "BATTERY_LOW" -> R.string.status_details_stop_battery
            "CANCELLED" -> R.string.status_details_stop_cancelled
            "MODEL" -> R.string.status_details_stop_model
            "TIME_LIMIT" -> R.string.status_details_stop_time_limit
            else -> null
        }?.let { s(it) }

    private fun why(why: JournalWhyNot) =
        s(
            when (why) {
                JournalWhyNot.PLUGGED -> R.string.status_details_why_plugged
                JournalWhyNot.NOTHING_LEFT -> R.string.status_details_why_nothing
                JournalWhyNot.MANUAL -> R.string.status_details_why_manual
                JournalWhyNot.PERMISSION_MISSING -> R.string.status_details_why_permission
                JournalWhyNot.RUN_FAILED -> R.string.status_details_why_failed
                JournalWhyNot.RETRIES_USED -> R.string.status_details_why_retries_used
            },
        )

    fun left(details: StatusDetails): DetailGroup {
        fun count(read: (JournalCounts) -> Int?) =
            details.left.say { counts -> read(counts)?.toString() ?: unknown }
        return DetailGroup(
            s(R.string.status_details_left),
            listOf(
                DetailLine(
                    s(R.string.status_details_left_total),
                    details.workLeft.say { it.toString() },
                ),
                DetailLine(s(R.string.status_details_left_queued), count { it.queued }),
                DetailLine(s(R.string.status_details_left_align), count { it.toAlign }),
                DetailLine(s(R.string.status_details_left_check), count { it.toCheck }),
                DetailLine(s(R.string.status_details_left_tempo), count { it.tempo }),
                DetailLine(s(R.string.status_details_left_loudness), count { it.loudness }),
                DetailLine(s(R.string.status_details_left_quality), count { it.quality }),
                DetailLine(s(R.string.status_details_left_genre), count { it.genreMood }),
                DetailLine(s(R.string.status_details_left_aside), count { it.setAside }),
            ),
        )
    }

    fun access(details: StatusDetails) =
        DetailGroup(
            s(R.string.status_details_access),
            listOf(
                DetailLine(
                    s(R.string.status_details_waiting_songs),
                    details.waitingForApp.say { it.toString() },
                ),
                DetailLine(
                    s(R.string.status_details_pass),
                    when (val pass = details.pass) {
                        PassState.NoneYet -> s(R.string.status_details_pass_none)
                        PassState.Going -> s(R.string.status_details_pass_going)
                        is PassState.Ended ->
                            if (pass.left <= 0) s(R.string.status_details_pass_ended_none)
                            else
                                resources.getQuantityString(
                                    R.plurals.status_details_pass_ended,
                                    pass.left,
                                    pass.left,
                                )
                    },
                ),
            ),
        )

    fun doors(doors: Known<List<DoorDetail>>) =
        DetailGroup(
            s(R.string.status_details_doors),
            when (doors) {
                Known.Unknown -> listOf(DetailLine(s(R.string.status_details_doors), unknown))
                is Known.Value ->
                    doors.value.map { door ->
                        DetailLine(
                            serviceName(door.service),
                            when (door.shown) {
                                DoorShown.OPEN -> s(R.string.status_details_door_open)
                                DoorShown.PROBING -> s(R.string.status_details_door_probing)
                                DoorShown.CLOSED ->
                                    door.reason
                                        ?.takeIf { it.isNotBlank() }
                                        ?.let {
                                            s(R.string.status_details_door_closed, it)
                                        } ?: s(R.string.status_details_door_closed_plain)
                            },
                        )
                    }
            },
        )

    /**
     * A service as the owner reads it: its own name, which is a name and stays as it is, except the
     * door of MusicBrainz's genre lookups, whose English label is translated. [raw] is a label (the
     * card) or an enum name (a row of the journal); another text stays as it is.
     */
    private fun serviceName(raw: String): String {
        val service = Service.entries.firstOrNull { it.label == raw || it.name == raw }
        return when (service) {
            null -> raw
            Service.MUSICBRAINZ_GENRE -> s(R.string.status_service_musicbrainz_genres)
            else -> service.label
        }
    }

    private companion object {
        const val SEPARATOR = " · "
    }
}
