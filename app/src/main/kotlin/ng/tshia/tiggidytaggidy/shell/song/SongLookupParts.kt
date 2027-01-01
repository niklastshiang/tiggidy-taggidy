package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.pipeline.LookedUp
import ng.tshia.tiggidytaggidy.shell.parts.AppButton
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.status.serviceName

/** The test tags of the menu button, its entry and the note under the bar. */
const val SONG_MORE = "song-more"
const val SONG_LOOK = "song-look"
const val SONG_LOOK_NOTE = "song-look-note"

/** The test tag of the menu's "Leave out this song". */
const val SONG_LEAVE_OUT = "song-leave-out"

/** The test tags of the menu's "Start over", its dialog's two buttons and the note after it. */
const val SONG_START_OVER = "song-start-over"
const val SONG_START_OVER_CONFIRM = "song-start-over-confirm"
const val SONG_START_OVER_CANCEL = "song-start-over-cancel"
const val SONG_START_OVER_NOTE = "song-start-over-note"

/** Where "Look for suggestions" (SPEC-suggestions 17) is: nothing, running, or what it came to. */
sealed interface LookState {
    data object Idle : LookState

    data object Running : LookState

    data class Done(val result: LookedUp) : LookState
}

/**
 * The song view's menu: a button with three dots on the cover (opposite the back button) and up to
 * four entries: "Look for suggestions" ([onLook]; greyed, saying "Looking…", while a lookup runs)
 * and "Start over" ([onStartOver], only where the app remembers a miss, SPEC-standings 22; greyed
 * while one is on its way, [startingOver]) and "Leave out this song" ([onLeaveOut], SPEC-leave-out
 * 12). Each is null where it is not offered.
 */
@Composable
internal fun SongMenu(
    look: LookState,
    onLook: (() -> Unit)?,
    onStartOver: (() -> Unit)?,
    startingOver: Boolean,
    modifier: Modifier = Modifier,
    onLeaveOut: (() -> Unit)? = null,
    /** "Replace lyrics" (SPEC-own-lyrics 1), for a song that has some. */
    onOwnText: (() -> Unit)? = null,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box(modifier) {
        IconButton(
            onClick = { open = true },
            Modifier.size(56.dp).testTag(SONG_MORE),
            colors = IconButtonDefaults.iconButtonColors(containerColor = colors.background),
        ) {
            Icon(
                painterResource(R.drawable.ic_more),
                contentDescription = stringResource(R.string.song_more),
                tint = colors.onBackground,
            )
        }
        DropdownMenu(open, { open = false }) {
            val running = look == LookState.Running
            if (onLook != null) {
                DropdownMenuItem(
                    text = {
                        EntryText(
                            stringResource(
                                if (running) R.string.song_look_running else R.string.song_look,
                            ),
                            stringResource(R.string.song_look_hint),
                        )
                    },
                    onClick = {
                        open = false
                        onLook()
                    },
                    Modifier.heightIn(min = 48.dp).testTag(SONG_LOOK),
                    enabled = !running,
                )
            }
            if (onStartOver != null) {
                DropdownMenuItem(
                    text = {
                        EntryText(
                            stringResource(R.string.song_retry),
                            stringResource(R.string.song_retry_hint),
                        )
                    },
                    onClick = {
                        open = false
                        onStartOver()
                    },
                    Modifier.heightIn(min = 48.dp).testTag(SONG_START_OVER),
                    enabled = !startingOver,
                )
            }
            if (onOwnText != null) {
                DropdownMenuItem(
                    text = {
                        EntryText(
                            stringResource(R.string.own_text_replace),
                            stringResource(R.string.own_text_replace_hint),
                        )
                    },
                    onClick = {
                        open = false
                        onOwnText()
                    },
                    Modifier.heightIn(min = 48.dp).testTag(SONG_OWN_TEXT),
                )
            }
            if (onLeaveOut != null) {
                DropdownMenuItem(
                    text = {
                        EntryText(
                            stringResource(R.string.song_leave_out),
                            stringResource(R.string.song_leave_out_hint),
                        )
                    },
                    onClick = {
                        open = false
                        onLeaveOut()
                    },
                    Modifier.heightIn(min = 48.dp).testTag(SONG_LEAVE_OUT),
                )
            }
        }
    }
}

/** A menu entry's name with the line under it that says what it does (SPEC-standings 24). */
@Composable
private fun EntryText(name: String, hint: String) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(name)
        Text(
            hint,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
    }
}

/**
 * The line under the bar: that the app looks, and what the lookup came to; read out when it shows.
 */
@Composable
internal fun LookNote(look: LookState) {
    if (look == LookState.Idle) return
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)
            .testTag(SONG_LOOK_NOTE)
            .fillMaxWidth()
            .background(colors.surfaceContainer, RoundedCornerShape(24.dp))
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(
            when (look) {
                LookState.Idle -> ""
                LookState.Running -> stringResource(R.string.song_look_note_running)
                is LookState.Done -> look.result.text()
            },
            color = colors.onSurface,
            fontSize = 15.sp,
            lineHeight = 21.sp,
        )
    }
}

/**
 * The question before "Start over" (SPEC-standings 25): it says what is forgotten and that the noes
 * stay, because it is the one control that forgets.
 */
@Composable
internal fun StartOverDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            AppButton(
                stringResource(R.string.song_retry_confirm),
                onConfirm,
                ButtonWeight.FINAL,
                Modifier.testTag(SONG_START_OVER_CONFIRM),
            )
        },
        dismissButton = {
            AppButton(
                stringResource(R.string.song_undo_cancel),
                onDismiss,
                ButtonWeight.QUIET,
                Modifier.testTag(SONG_START_OVER_CANCEL),
            )
        },
        title = { Text(stringResource(R.string.song_retry_title)) },
        text = { Text(stringResource(R.string.song_retry_text)) },
    )
}

/** What became of the tap on "Start over", read out when it shows. */
@Composable
internal fun StartOverNote(note: StartedOver?) {
    if (note == null) return
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)
            .testTag(SONG_START_OVER_NOTE)
            .fillMaxWidth()
            .background(colors.surfaceContainer, RoundedCornerShape(24.dp))
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(
            when (note) {
                is StartedOver.Done ->
                    stringResource(
                        if (note.waitsForCharger) R.string.song_retry_done_charger
                        else R.string.song_retry_done,
                    )
                StartedOver.Changed -> stringResource(R.string.song_declined_changed)
                StartedOver.Gone -> stringResource(R.string.song_sugg_gone)
                StartedOver.Busy -> stringResource(R.string.song_declined_busy)
                StartedOver.NoRoom -> stringResource(R.string.song_sugg_no_room)
                StartedOver.Failed -> stringResource(R.string.song_declined_failed)
            },
            color = if (note is StartedOver.Done) colors.onSurface else colors.error,
            fontSize = 15.sp,
            lineHeight = 21.sp,
        )
    }
}

/** The sentences for what a lookup came to. */
@Composable
internal fun LookedUp.text(): String =
    when (this) {
        is LookedUp.Found ->
            listOfNotNull(
                    pluralStringResource(R.plurals.song_look_found, suggested, suggested).takeIf {
                        suggested > 0
                    },
                    stringResource(R.string.song_look_written).takeIf { written },
                    unanswered?.let {
                        stringResource(
                            R.string.song_look_unanswered,
                            serviceName(LocalResources.current, it),
                        )
                    },
                )
                .joinToString(" ")
        LookedUp.NothingToSuggest -> stringResource(R.string.song_look_nothing)
        is LookedUp.CouldNotAsk ->
            if (noNetwork) stringResource(R.string.song_look_no_network)
            else
                stringResource(
                    R.string.song_look_no_answer,
                    serviceName(LocalResources.current, service),
                )
        LookedUp.Busy -> stringResource(R.string.song_look_busy)
        LookedUp.LeftAlone -> stringResource(R.string.song_look_left_alone)
        LookedUp.NotAllowed -> stringResource(R.string.song_look_not_allowed)
        LookedUp.Gone -> stringResource(R.string.song_look_gone)
        LookedUp.Failed -> stringResource(R.string.song_look_failed)
    }
