package ng.tshia.tiggidytaggidy.shell.list

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.pipeline.AligningKind
import ng.tshia.tiggidytaggidy.pipeline.LOW_BATTERY_PERCENT
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep

/**
 * What "Synchronise now" asks before it starts (SPEC-app-shell, *The list*): what happens, what it
 * costs (how many songs wait, about 12 minutes each, also without the charger), that it stops at 20
 * % battery when the phone is not charging, and Start and Cancel. With no song waiting it says so
 * instead of a count; with the lyrics models missing it says that alignment needs them and only the
 * search and the lookups run; that the quality check, and with BPM or the loudness on the bar
 * those, run only with the charger (SPEC-quality-check, SPEC-tempo 7); [lowWithoutCharger] (the
 * charge is at the floor or under it and the phone is not charging) says that nothing starts
 * instead of where it stops. While an alignment already runs (the progress card is shown) there is
 * nothing to start: it says so and only closes.
 */
@Composable
internal fun SyncDialog(
    state: ListState,
    lowWithoutCharger: Boolean,
    charging: Boolean = false,
    onStart: () -> Unit,
    onDismiss: () -> Unit,
) {
    val running = state.progress != null
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            if (running) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_close)) }
            } else {
                TextButton(onClick = onStart) { Text(stringResource(R.string.sync_start)) }
            }
        },
        dismissButton =
            if (running) {
                null
            } else {
                { TextButton(onClick = onDismiss) { Text(stringResource(R.string.list_cancel)) } }
            },
        title = { Text(stringResource(R.string.sync_title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (line in syncLines(state, lowWithoutCharger, charging)) {
                    when (line) {
                        is SyncLine.Str ->
                            Line(
                                if (line.argument == null) stringResource(line.text)
                                else stringResource(line.text, line.argument),
                            )
                        is SyncLine.Count ->
                            Line(pluralStringResource(line.text, line.count, line.count))
                    }
                }
            }
        },
    )
}

@Composable
private fun Line(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
}

/** One line of the dialog: a string (with the number it names, if any) or a plural. */
internal sealed interface SyncLine {
    data class Str(@StringRes val text: Int, val argument: Int? = null) : SyncLine

    data class Count(@PluralsRes val text: Int, val count: Int) : SyncLine
}

/**
 * The lines of the dialog, by what is true now (the table `SyncDialogLinesTest` runs): while a run
 * works, only what it does; else what the run does, how many songs wait for timing, and the cost of
 * timing only when some do; where it stops (or that nothing starts, at or under the floor without
 * the charger); the network rule; the setup steps that are not met and the bar's lyrics; and,
 * **only while the phone is not charging**, that BPM, the loudness and the quality are left out
 * until it is ([charging] is read when the dialog opens).
 */
internal fun syncLines(
    state: ListState,
    lowWithoutCharger: Boolean,
    charging: Boolean,
): List<SyncLine> =
    if (state.progress != null) {
        listOf(
            SyncLine.Str(
                if (state.progress.kind == AligningKind.HEARING) R.string.sync_running_hearing
                else R.string.sync_running,
            ),
        )
    } else {
        buildList {
            add(SyncLine.Str(R.string.sync_what))
            val waiting = state.waitingForAlignment
            add(
                if (waiting == 0) SyncLine.Str(R.string.sync_none)
                else SyncLine.Count(R.plurals.sync_waiting, waiting),
            )
            // About 10 minutes a song is a cost of the songs that wait for timing: no such song,
            // no such cost.
            if (waiting > 0) add(SyncLine.Str(R.string.sync_cost))
            // At or under the floor and not charging, nothing starts at all (LibraryRun, the
            // alignment loop): the line about where the run stops would not be true.
            add(
                if (lowWithoutCharger) SyncLine.Str(R.string.sync_low_battery, LOW_BATTERY_PERCENT)
                else SyncLine.Str(R.string.sync_stop, LOW_BATTERY_PERCENT),
            )
            // What the run does about a network with a data limit (SPEC-status F6).
            add(
                SyncLine.Str(
                    if (state.manualMetered) R.string.sync_metered_on
                    else R.string.sync_metered_off,
                ),
            )
            // The same facts as the notices and `AfterRun`: the unmet steps, the bar.
            if (state.notices.any { it.step == SetupStep.BATTERY }) {
                add(SyncLine.Str(R.string.sync_no_battery))
            }
            if (state.notices.any { it.step == SetupStep.MODELS }) {
                add(SyncLine.Str(R.string.sync_no_models))
            }
            if (!state.lyricsWanted) add(SyncLine.Str(R.string.sync_no_lyrics))
            // The quality check has no switch in the bar: it runs only while charging, and a
            // phone that charges now runs it now.
            if (!charging) {
                add(
                    SyncLine.Str(
                        when {
                            state.bpmWanted && state.loudnessWanted -> R.string.sync_bpm_loudness
                            state.bpmWanted -> R.string.sync_bpm
                            state.loudnessWanted -> R.string.sync_loudness
                            else -> R.string.sync_quality
                        },
                    ),
                )
            }
        }
    }
