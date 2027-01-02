package ng.tshia.tiggidytaggidy.shell.status

import android.content.res.Resources
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.reasonsText
import ng.tshia.tiggidytaggidy.pipeline.Service

/** The one button a card may have (SPEC-status 1). */
enum class StatusButton {
    /** "Start now": opens the dialog of the run. */
    WORK_NOW,

    /** "Look through": the suggestions. */
    LOOK_THROUGH,

    /** "Try again": one pass for write grants. */
    TRY_AGAIN,
}

/** The words of a card: a title, a sentence and its button, if it has one. */
data class StatusText(val title: String, val sentence: String, val button: StatusButton?)

/**
 * The words of [state] (SPEC-status 15). [time] writes a time of day for "Last looked at". Null for
 * the timing state, which the list's progress card says with its own words and its Cancel button.
 */
fun statusText(resources: Resources, state: StatusCardState, time: (Long) -> String): StatusText? =
    when (state) {
        StatusCardState.Paused ->
            StatusText(
                resources.getString(R.string.status_paused_title),
                resources.getString(R.string.status_paused_text),
                button = null,
            )
        is StatusCardState.Working ->
            StatusText(
                resources.getString(R.string.status_working_title),
                workingSentence(resources, state),
                button = null,
            )
        StatusCardState.Timing,
        StatusCardState.Listening -> null
        is StatusCardState.StoppedAtLowBattery ->
            StatusText(
                resources.getString(R.string.status_stopped_title, state.percent),
                resources.getQuantityString(
                    R.plurals.status_stopped_text,
                    state.songs,
                    state.songs,
                ),
                StatusButton.WORK_NOW,
            )
        is StatusCardState.ServiceSilent ->
            StatusText(
                resources.getString(
                    R.string.status_silent_title,
                    serviceName(resources, state.service),
                ),
                resources.getQuantityString(
                    R.plurals.status_silent_text,
                    state.songs,
                    state.songs,
                    when (val again = state.again) {
                        is AsksAgain.InMinutes -> waitText(resources, again.minutes)
                        AsksAgain.WhenCharging -> resources.getString(R.string.status_asks_charging)
                        AsksAgain.NewSongOrTap -> resources.getString(R.string.status_asks_other)
                    },
                ),
                StatusButton.WORK_NOW,
            )
        is StatusCardState.GettingWriteAccess ->
            StatusText(
                resources.getString(R.string.status_access_title),
                resources.getQuantityString(R.plurals.status_access_text, state.songs, state.songs),
                null,
            )
        is StatusCardState.SongsCannotBeWritten ->
            StatusText(
                resources.getQuantityString(
                    R.plurals.list_grants_left_title,
                    state.songs,
                    state.songs,
                ),
                resources.getString(R.string.list_grants_left_text),
                StatusButton.TRY_AGAIN,
            )
        is StatusCardState.WaitingForOwner ->
            StatusText(
                resources.getString(R.string.status_owner_title),
                resources.getQuantityString(R.plurals.status_owner_text, state.songs, state.songs),
                StatusButton.LOOK_THROUGH,
            )
        is StatusCardState.WaitingForCharger ->
            StatusText(
                resources.getString(
                    if (state.alsoNetwork) R.string.status_both_title
                    else R.string.status_charger_title,
                ),
                resources.getQuantityString(
                    if (state.lookupsGoOn) R.plurals.status_charger_only_text
                    else R.plurals.status_charger_text,
                    state.songs,
                    state.songs,
                ),
                button = StatusButton.WORK_NOW,
            )
        is StatusCardState.WaitingForNetwork ->
            StatusText(
                resources.getString(
                    if (state.offline) R.string.status_offline_title
                    else R.string.status_network_title,
                ),
                resources.getQuantityString(
                    if (state.offline) R.plurals.status_offline_text
                    else R.plurals.status_network_text,
                    state.songs,
                    state.songs,
                ),
                button = StatusButton.WORK_NOW.takeIf { state.tapHelps },
            )
        is StatusCardState.Done ->
            StatusText(
                resources.getString(R.string.status_done_title),
                doneSentence(resources, state, time),
                button = null,
            )
        is StatusCardState.ShortBreak ->
            StatusText(
                resources.getString(R.string.status_break_title),
                breakSentence(resources, state),
                StatusButton.WORK_NOW,
            )
        is StatusCardState.ModelsMissing ->
            StatusText(
                resources.getString(R.string.notice_models_title),
                resources.getQuantityString(
                    R.plurals.status_break_songs,
                    state.songs,
                    state.songs,
                ) + " " + resources.getString(R.string.own_text_waiting_hint),
                button = null,
            )
        StatusCardState.CannotTell ->
            StatusText(
                resources.getString(R.string.status_unknown_title),
                resources.getString(R.string.status_unknown_text),
                button = null,
            )
    }

/** "3 of 40 songs done." and, on a line of its own, why they are in the run (SPEC-why-again 4). */
private fun workingSentence(resources: Resources, state: StatusCardState.Working): String {
    val total = state.total ?: return resources.getString(R.string.progress_looking)
    val count = resources.getQuantityString(R.plurals.status_working_text, total, state.done, total)
    return listOfNotNull(count, reasonsText(resources, state.reasons)).joinToString("\n")
}

/**
 * A service as the owner reads it: its own name, which is a name and stays as it is, except the
 * door of MusicBrainz's genre lookups, whose English label is translated. [raw] is a label or an
 * enum name (a row of the journal); another text stays as it is.
 */
internal fun serviceName(resources: Resources, raw: String): String {
    val service = Service.entries.firstOrNull { it.label == raw || it.name == raw }
    return when (service) {
        null -> raw
        Service.MUSICBRAINZ_GENRE -> resources.getString(R.string.status_service_musicbrainz_genres)
        else -> service.label
    }
}

/**
 * A wait of [minutes] in the unit it is easily read in (SPEC-status 8): minutes under an hour, then
 * whole hours, and whole days once it rounds to 24 hours.
 */
internal fun waitText(resources: Resources, minutes: Int): String {
    val hours = (minutes + HALF_AN_HOUR) / MINUTES_PER_HOUR
    val (words, n) =
        when {
            minutes < MINUTES_PER_HOUR -> R.plurals.status_in_minutes to minutes
            hours < HOURS_PER_DAY -> R.plurals.status_in_hours to hours
            else -> R.plurals.status_in_days to (minutes + HALF_A_DAY) / MINUTES_PER_DAY
        }
    return resources.getQuantityString(words, n, n)
}

private const val MINUTES_PER_HOUR = 60
private const val HALF_AN_HOUR = 30
private const val HOURS_PER_DAY = 24
private const val MINUTES_PER_DAY = 1_440
private const val HALF_A_DAY = 720

/** "12 songs still wait. The app goes on in about 4 hours."; without a time, with a new song. */
private fun breakSentence(resources: Resources, state: StatusCardState.ShortBreak): String {
    val songs = resources.getQuantityString(R.plurals.status_break_songs, state.songs, state.songs)
    val next =
        when (val minutes = state.nextInMinutes) {
            null -> resources.getString(R.string.status_break_new_song)
            else -> resources.getString(R.string.status_break_next, waitText(resources, minutes))
        }
    return "$songs $next"
}

/** "Last looked at 14:05. Next look in about 11 minutes."; without a time, "has not looked yet". */
private fun doneSentence(
    resources: Resources,
    state: StatusCardState.Done,
    time: (Long) -> String,
) =
    when (val last = state.lastLooked) {
        null -> resources.getString(R.string.status_done_never)
        else ->
            listOfNotNull(
                    resources.getString(R.string.status_done_last, time(last)),
                    state.nextInMinutes?.let {
                        resources.getString(R.string.status_done_next, waitText(resources, it))
                    },
                )
                .joinToString(" ")
    }
