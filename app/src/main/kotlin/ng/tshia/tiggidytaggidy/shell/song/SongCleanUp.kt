package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.LineChange
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.shell.cleanup.SongToClean
import ng.tshia.tiggidytaggidy.shell.cleanup.why
import ng.tshia.tiggidytaggidy.shell.parts.MainButton
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape

/**
 * The lyrics card's part for credits and adverts (SPEC-lyrics-cleanup 11; drawing
 * `release4/Song.dc.html`): how many lines [toClean] has with "Clean up lyrics", which opens the
 * sheet, and what became of the last time ([cleanedUp]). Nothing is drawn when there is neither.
 */
@Composable
internal fun LyricsToClean(
    toClean: SongToClean?,
    cleanedUp: CleanedUp?,
    onCleanUp: (SongToClean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var open by rememberSaveable { mutableStateOf(false) }
    // Taken back, the lyrics have these lines again: "cleaned up" would be wrong.
    if (cleanedUp != null && (toClean == null || cleanedUp.result != WriteResult.WRITTEN)) {
        Text(
            cleanedUp.text(),
            color =
                if (cleanedUp.result == WriteResult.WRITTEN) colors.onPrimaryContainer
                else colors.error,
            fontSize = 16.sp,
            lineHeight = 22.sp,
        )
    }
    if (toClean == null) return
    val count = toClean.changes.size
    Row(
        Modifier.fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(24.dp))
            .padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            pluralStringResource(R.plurals.clean_up_found, count, count),
            Modifier.weight(1f),
            color = colors.onSurface,
            fontSize = 14.sp,
            lineHeight = 19.sp,
        )
        Button(
            onClick = { open = true },
            // As wide as its text, but with a large font the sentence beside it keeps its room.
            Modifier.widthIn(max = 204.dp).heightIn(min = 48.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
        ) {
            Text(
                stringResource(R.string.clean_up_song),
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight(650),
            )
        }
    }
    if (open) {
        CleanUpSheet(toClean.changes, onDismiss = { open = false }) {
            open = false
            onCleanUp(toClean)
        }
    }
}

@Composable
private fun CleanedUp.text(): String =
    when (result) {
        null -> stringResource(R.string.song_undo_busy)
        WriteResult.WRITTEN -> stringResource(R.string.clean_up_song_done)
        else -> stringResource(R.string.clean_up_song_not, stringResource(result.why))
    }

/**
 * Every line that goes and every line that changes, before anything is written (drawing
 * `release4/CleanSheet.dc.html`). A `Dialog` at the bottom of the screen, because material3's
 * `ModalBottomSheet` is experimental (as in `MarksDialog`); a tap above it or back closes it.
 */
@Composable
private fun CleanUpSheet(
    changes: List<LineChange>,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val title = stringResource(R.string.clean_up_song)
    Dialog(
        onDismiss,
        DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDismiss() } },
            Alignment.BottomCenter,
        ) {
            Column(
                Modifier.widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .padding(top = 64.dp)
                    .semantics { paneTitle = title }
                    .background(
                        colors.background,
                        RoundedCornerShape(topStart = 40.dp, topEnd = 40.dp),
                    )
                    // A tap on the sheet itself is not one above it.
                    .pointerInput(Unit) { detectTapGestures {} }
                    .safeDrawingPadding()
                    .padding(start = 12.dp, end = 12.dp, top = 28.dp, bottom = 12.dp),
            ) {
                Text(
                    title,
                    Modifier.padding(horizontal = 12.dp).semantics { heading() },
                    color = colors.primary,
                    fontSize = 34.sp,
                    lineHeight = 40.sp,
                    fontWeight = FontWeight(800),
                    letterSpacing = (-0.6).sp,
                )
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    ChangedLines(changes)
                    Text(
                        stringResource(R.string.clean_up_undo_hint),
                        Modifier.padding(start = 12.dp, end = 12.dp, top = 14.dp),
                        color = colors.onSurfaceVariant,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                }
                Row(
                    Modifier.padding(top = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(onDismiss, Modifier.heightIn(min = 56.dp)) {
                        Text(
                            stringResource(R.string.list_cancel),
                            fontSize = 16.sp,
                            fontWeight = FontWeight(650),
                        )
                    }
                    MainButton(
                        stringResource(R.string.clean_up_confirm),
                        onConfirm,
                        Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** The lines that go, then those that change with their text before and after. */
@Composable
private fun ChangedLines(changes: List<LineChange>) {
    val goes = changes.filter { it.after == null }
    val stays = changes.filter { it.after != null }
    if (goes.isNotEmpty()) {
        Count(pluralStringResource(R.plurals.clean_up_goes, goes.size, goes.size))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            goes.forEachIndexed { index, change ->
                LineThatGoes(change.before, segmentedShape(index, goes.size, outer = 20.dp))
            }
        }
    }
    if (stays.isNotEmpty()) {
        Count(pluralStringResource(R.plurals.clean_up_changes, stays.size, stays.size))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            stays.forEachIndexed { index, change ->
                Column(
                    Modifier.fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceContainer,
                            segmentedShape(index, stays.size, outer = 20.dp),
                        )
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Side(stringResource(R.string.clean_up_before), change.before)
                    Side(stringResource(R.string.clean_up_after), change.after.orEmpty())
                }
            }
        }
    }
}

@Composable
private fun Count(text: String) =
    Text(
        text,
        Modifier.padding(start = 12.dp, end = 12.dp, top = 18.dp, bottom = 8.dp).semantics {
            heading()
        },
        color = MaterialTheme.colorScheme.onBackground,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight(700),
    )

@Composable
private fun LineThatGoes(text: String, shape: Shape) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .background(colors.surfaceContainer, shape)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_line_goes),
            contentDescription = null,
            Modifier.size(20.dp),
            tint = colors.error,
        )
        LineText(text)
    }
}

/** One side of a line that changes: [label] over its [text]. */
@Composable
private fun Side(label: String, text: String) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight(600),
        )
        LineText(text)
    }
}

@Composable
private fun LineText(text: String) =
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = 17.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight(550),
    )
