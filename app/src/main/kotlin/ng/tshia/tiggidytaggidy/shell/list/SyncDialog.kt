package ng.tshia.tiggidytaggidy.shell.list

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import ng.tshia.tiggidytaggidy.pipeline.RequestReach
import ng.tshia.tiggidytaggidy.shell.parts.AppButton
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.ButtonsAtEnd
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep

/** The tag of the room around the dialog, for tests. */
internal const val SYNC_GROUND_TAG = "sync-ground"

/**
 * What "Start now" asks before it starts (SPEC-start-now): what happens, how many songs wait for
 * timing and how long one takes, and only what holds at this moment: the battery line while the
 * phone is not charging ([charging]), the network line while there is no network without a data
 * limit ([reach]), the setup steps that are missing; and Start and Cancel. With [lowWithoutCharger]
 * (the charge is at the floor or under it and the phone is not charging) it says the one thing a
 * run would do. While an alignment already runs (the progress card is shown) there is nothing to
 * start: it says so and only closes. A tap beside it closes it, too; [onBeside] is told where on
 * the screen it was.
 */
@Composable
internal fun SyncDialog(
    state: ListState,
    lowWithoutCharger: Boolean,
    charging: Boolean = false,
    reach: RequestReach = RequestReach.UNMETERED,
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
                        for (line in syncLines(state, lowWithoutCharger, charging, reach)) {
                            SyncLineText(line)
                        }
                    }
                    if (running) {
                        ButtonsAtEnd(
                            main = {
                                AppButton(
                                    stringResource(R.string.dialog_close),
                                    onDismiss,
                                    ButtonWeight.LEVEL,
                                )
                            },
                        )
                    } else {
                        ButtonsAtEnd(
                            main = {
                                AppButton(
                                    stringResource(R.string.sync_start),
                                    onStart,
                                    ButtonWeight.PREFERRED,
                                )
                            },
                            other = {
                                AppButton(
                                    stringResource(R.string.list_cancel),
                                    onDismiss,
                                    ButtonWeight.QUIET,
                                )
                            },
                        )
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
 * works, only what it does; at or under the floor without the charger, only that the app looks for
 * new songs; else what the run does, how many songs wait for timing, what a run without the charger
 * costs and leaves out, what the lookups do on the network there is, and the setup steps that are
 * not met. [charging] and [reach] are read when the dialog opens.
 */
internal fun syncLines(
    state: ListState,
    lowWithoutCharger: Boolean,
    charging: Boolean,
    reach: RequestReach,
): List<SyncLine> =
    if (state.progress != null) {
        listOf(
            SyncLine.Str(
                if (state.progress.kind == AligningKind.HEARING) R.string.sync_running_hearing
                else R.string.sync_running,
            ),
        )
    } else if (lowWithoutCharger) {
        // Nothing else starts (LibraryRun, the alignment loop), so nothing else is said.
        listOf(SyncLine.Str(R.string.sync_low_battery, LOW_BATTERY_PERCENT))
    } else {
        buildList {
            add(
                SyncLine.Str(
                    if (state.lyricsWanted) R.string.sync_what else R.string.sync_no_lyrics,
                ),
            )
            val waiting = state.waitingForAlignment
            if (waiting > 0) add(SyncLine.Count(R.plurals.sync_waiting, waiting))
            if (!charging) add(SyncLine.Str(withoutCharger(state), LOW_BATTERY_PERCENT))
            lookupsLine(state.manualMetered, reach)?.let { add(SyncLine.Str(it)) }
            // The same facts as the notices and `AfterRun`: the unmet steps.
            if (state.notices.any { it.step == SetupStep.BATTERY }) {
                add(SyncLine.Str(R.string.sync_no_battery))
            }
            if (state.notices.any { it.step == SetupStep.MODELS }) {
                add(SyncLine.Str(R.string.sync_no_models))
            }
        }
    }

/**
 * The battery line, with what is left out without the charger. The quality check has no switch in
 * the bar, so it is always named.
 */
@StringRes
private fun withoutCharger(state: ListState): Int =
    when {
        state.bpmWanted && state.loudnessWanted -> R.string.sync_bpm_loudness
        state.bpmWanted -> R.string.sync_bpm
        state.loudnessWanted -> R.string.sync_loudness
        else -> R.string.sync_quality
    }

/**
 * What the run's lookups do on the network there is ([allowed]: the owner lets them use one with a
 * data limit, SPEC-status F6); null on a network without a limit, where nothing waits.
 */
@StringRes
private fun lookupsLine(allowed: Boolean, reach: RequestReach): Int? =
    when {
        reach == RequestReach.UNMETERED -> null
        !allowed -> R.string.sync_metered_off
        reach == RequestReach.METERED -> R.string.sync_metered_on
        else -> R.string.sync_offline
    }
