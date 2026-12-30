package ng.tshia.tiggidytaggidy.shell.list

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.pipeline.AligningKind
import ng.tshia.tiggidytaggidy.pipeline.LOW_BATTERY_PERCENT
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep

/** The tag of the room around the dialog, for tests. */
internal const val SYNC_GROUND_TAG = "sync-ground"

/**
 * What "Synchronise now" asks before it starts (SPEC-app-shell, *The list*): what happens, what it
 * costs (how many songs wait, about 12 minutes each, also without the charger), that it stops at 20
 * % battery when the phone is not charging, and Start and Cancel. With no song waiting it says so
 * instead of a count; with the lyrics models missing it says that alignment needs them and only the
 * search and the lookups run; that the quality check, and with BPM or the loudness on the bar
 * those, run only with the charger (SPEC-quality-check, SPEC-tempo 7); [lowWithoutCharger] (the
 * charge is at the floor or under it and the phone is not charging) says that nothing starts
 * instead of where it stops. While an alignment already runs (the progress card is shown) there is
 * nothing to start: it says so and only closes. A tap beside it closes it, too; [onBeside] is told
 * where on the screen it was.
 */
@Composable
internal fun SyncDialog(
    state: ListState,
    lowWithoutCharger: Boolean,
    charging: Boolean = false,
    onStart: () -> Unit,
    onDismiss: () -> Unit,
    onBeside: (Offset) -> Unit = { onDismiss() },
) {
    val running = state.progress != null
    val title = stringResource(R.string.sync_title)
    // Built by hand and not with AlertDialog, which does not say where a tap beside it was.
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        val ground = remember { Ground() }
        Box(
            Modifier.fillMaxSize()
                .testTag(SYNC_GROUND_TAG)
                .onPlaced { ground.coordinates = it }
                .pointerInput(onBeside) {
                    detectTapGestures { at ->
                        ground.coordinates
                            ?.takeIf { it.isAttached }
                            ?.let { onBeside(it.localToScreen(at)) }
                    }
                }
                .padding(24.dp),
            Alignment.Center,
        ) {
            Surface(
                Modifier.widthIn(min = 280.dp, max = 560.dp)
                    .semantics { paneTitle = title }
                    // A tap on the dialog itself is not one beside it.
                    .pointerInput(Unit) { detectTapGestures {} },
                shape = AlertDialogDefaults.shape,
                color = AlertDialogDefaults.containerColor,
                tonalElevation = AlertDialogDefaults.TonalElevation,
            ) {
                Column(Modifier.padding(24.dp), Arrangement.spacedBy(16.dp)) {
                    Text(
                        title,
                        color = AlertDialogDefaults.titleContentColor,
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        Arrangement.spacedBy(10.dp),
                    ) {
                        for (line in syncLines(state, lowWithoutCharger, charging)) {
                            SyncLineText(line)
                        }
                    }
                    Row(
                        Modifier.align(Alignment.End),
                        Arrangement.spacedBy(8.dp),
                    ) {
                        if (running) {
                            TextButton(onDismiss) { Text(stringResource(R.string.dialog_close)) }
                        } else {
                            TextButton(onDismiss) { Text(stringResource(R.string.list_cancel)) }
                            TextButton(onStart) { Text(stringResource(R.string.sync_start)) }
                        }
                    }
                }
            }
        }
    }
}

/** Where the dialog's window lies; not a state, since only a tap asks for it. */
private class Ground {
    var coordinates: LayoutCoordinates? = null
}

@Composable
private fun SyncLineText(line: SyncLine) {
    when (line) {
        is SyncLine.Str ->
            Line(
                if (line.argument == null) stringResource(line.text)
                else stringResource(line.text, line.argument),
            )
        is SyncLine.Count -> Line(pluralStringResource(line.text, line.count, line.count))
    }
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

/**
 * Whether pulling the list down opens the dialog instead of starting at once (SPEC-pull-to-start
 * 3): something works already ([working] is the job, the progress card the service), nothing would
 * start for lack of charge, or songs that wait for timing would cost battery.
 */
internal fun pullAsksFirst(
    state: ListState,
    working: Boolean,
    lowWithoutCharger: Boolean,
    charging: Boolean,
): Boolean =
    working ||
        state.progress != null ||
        lowWithoutCharger ||
        (!charging && state.waitingForAlignment > 0)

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
            // About 5 minutes a song is a cost of the songs that wait for timing: no such song,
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
