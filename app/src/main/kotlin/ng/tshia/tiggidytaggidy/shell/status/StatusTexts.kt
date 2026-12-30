package ng.tshia.tiggidytaggidy.shell.status

import android.content.res.Resources
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.pipeline.Service

/** The one button a card may have (SPEC-status 1). */
enum class StatusButton {
    /** "Work on songs now": opens the dialog of the run. */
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
                if (state.total == null) resources.getString(R.string.progress_looking)
                else
                    resources.getQuantityString(
                        R.plurals.status_working_text,
                        state.total,
                        state.done,
                        state.total,
                    ),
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
                        is AsksAgain.InMinutes ->
                            resources.getQuantityString(
                                R.plurals.status_asks_minutes,
                                again.minutes,
                                again.minutes,
                            )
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
        StatusCardState.CannotTell ->
            StatusText(
                resources.getString(R.string.status_unknown_title),
                resources.getString(R.string.status_unknown_text),
                button = null,
            )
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
                        resources.getQuantityString(R.plurals.status_done_next, it, it)
                    },
                )
                .joinToString(" ")
    }
