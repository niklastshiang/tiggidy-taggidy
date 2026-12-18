package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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

/** The test tags of the menu button, its entry and the note under the bar. */
const val SONG_MORE = "song-more"
const val SONG_LOOK = "song-look"
const val SONG_LOOK_NOTE = "song-look-note"

/** Where "Look for suggestions" (SPEC-suggestions 17) is: nothing, running, or what it came to. */
sealed interface LookState {
    data object Idle : LookState

    data object Running : LookState

    data class Done(val result: LookedUp) : LookState
}

/**
 * The song view's menu: a button with three dots on the cover (opposite the back button) and one
 * entry, "Look for suggestions", which is greyed and says "Looking…" while a lookup runs.
 */
@Composable
internal fun SongMenu(look: LookState, onLook: () -> Unit, modifier: Modifier = Modifier) {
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
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (running) R.string.song_look_running else R.string.song_look,
                        ),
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
                    unanswered?.let { stringResource(R.string.song_look_unanswered, it) },
                )
                .joinToString(" ")
        LookedUp.NothingToSuggest -> stringResource(R.string.song_look_nothing)
        is LookedUp.CouldNotAsk ->
            if (noNetwork) stringResource(R.string.song_look_no_network)
            else stringResource(R.string.song_look_no_answer, service)
        LookedUp.Busy -> stringResource(R.string.song_look_busy)
        LookedUp.LeftAlone -> stringResource(R.string.song_look_left_alone)
        LookedUp.NotAllowed -> stringResource(R.string.song_look_not_allowed)
        LookedUp.Gone -> stringResource(R.string.song_look_gone)
        LookedUp.Failed -> stringResource(R.string.song_look_failed)
    }
