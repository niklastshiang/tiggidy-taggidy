package ng.tshia.tiggidytaggidy.shell

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.list.MarkSegment
import ng.tshia.tiggidytaggidy.shell.parts.AppButton
import ng.tshia.tiggidytaggidy.shell.parts.ButtonSize
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.TiggidySheet
import ng.tshia.tiggidytaggidy.shell.parts.TiggidySheetSurface

/** The words for a mark's state: what the sheet says next to it and in its legend. */
@get:StringRes
internal val MarkState.words: Int
    get() =
        when (this) {
            MarkState.MET -> R.string.song_mark_met
            MarkState.MISSING_FILLABLE -> R.string.marks_fillable
            MarkState.MISSING_NOT_FILLABLE -> R.string.marks_unfillable
            MarkState.DECLINED -> R.string.marks_declined
            MarkState.LOW_QUALITY -> R.string.marks_low_quality
            MarkState.DAMAGED -> R.string.marks_damaged
            MarkState.NOT_MEASURED -> R.string.marks_not_measured
        }

/**
 * "What the marks mean" (SPEC-app-shell, *What the marks mean*) as a sheet from the bottom edge:
 * half of it at first, all of it after a swipe up, gone after a swipe down, the button, Back or a
 * tap above it. [onClosed] is called once it is gone.
 */
@Composable
fun MarksSheet(songTitle: String, marks: List<Mark>, onClosed: () -> Unit) {
    TiggidySheet(onClosed) { close -> MarksContent(songTitle, marks, close) }
}

/** The sheet at its full height without a window of its own, for the picture and layout tests. */
@Composable
fun MarksPanel(songTitle: String, marks: List<Mark>, onClose: () -> Unit) {
    TiggidySheetSurface { MarksContent(songTitle, marks, onClose) }
}

/**
 * Every chosen item of the bar of the song called [songTitle] by name, with its state and the mark
 * the strip draws for it, and below them the legend of the marks in words; the first line under the
 * title says what "the bar" is. The button stays below what scrolls.
 */
@Composable
private fun ColumnScope.MarksContent(songTitle: String, marks: List<Mark>, onClose: () -> Unit) {
    // The space under the last line is part of what scrolls: at the end of the scroll the line
    // would otherwise touch the button's edge and look cut off (Pixel 6, 2026-12-15).
    Column(
        Modifier.weight(1f, fill = false)
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            stringResource(R.string.marks_title),
            Modifier.padding(bottom = 8.dp).semantics { heading() },
            color = MaterialTheme.colorScheme.primary,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight(800),
        )
        Text(
            stringResource(R.string.marks_bar_sentence),
            Modifier.padding(bottom = 8.dp),
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
        Text(
            songTitle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            maxLines = 2,
        )
        for (mark in marks) {
            MarkLine(mark.state, mark.item.label(), stringResource(mark.state.words))
        }
        Text(
            stringResource(R.string.marks_legend),
            Modifier.padding(top = 16.dp).semantics { heading() },
            color = MaterialTheme.colorScheme.primary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight(650),
        )
        for (state in MarkState.entries) {
            MarkLine(state, null, stringResource(state.words))
        }
    }
    AppButton(
        stringResource(R.string.dialog_close),
        onClose,
        ButtonWeight.LEVEL,
        Modifier.padding(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 24.dp).fillMaxWidth(),
        size = ButtonSize.FOOT,
    )
}

/** One line: the mark, then the item's [name] (null in the legend) over what the state says. */
@Composable
private fun MarkLine(state: MarkState, name: String?, words: String) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        MarkSegment(state, Modifier.width(28.dp), height = 9.dp)
        Column {
            if (name != null) Text(name, fontSize = 16.sp, lineHeight = 22.sp)
            Text(
                words,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = if (name != null) 13.sp else 14.sp,
                lineHeight = 18.sp,
            )
        }
    }
}
