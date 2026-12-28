package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.CardBody

/**
 * What "Undo the last run" asks before it starts (SPEC-undo, 11; SPEC-changes-shown 15): how many
 * [songs] go back and that the app leaves them alone afterwards, and under it the list of the run's
 * songs, one row each, in an area that scrolls (a lazy column, so a run of several hundred costs
 * what the rows on the screen cost). The sentence and the buttons do not scroll. [rows] null: the
 * songs are still being read, the dialog says so and cannot be confirmed yet; a confirmation is for
 * the run the question was asked about, whatever list is shown. The confirming button is in the
 * error colour.
 */
@Composable
internal fun LastRunDialog(
    songs: Int,
    rows: List<RunRow>?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = rows != null) {
                Text(
                    stringResource(R.string.last_run_confirm),
                    color =
                        if (rows != null) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.list_cancel)) }
        },
        title = { Text(stringResource(R.string.last_run_title)) },
        text = {
            Column {
                Text(pluralStringResource(R.plurals.last_run_text, songs, songs))
                when {
                    rows == null ->
                        Text(
                            stringResource(R.string.last_run_loading),
                            Modifier.padding(top = 12.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    rows.isNotEmpty() -> RunList(rows)
                }
            }
        },
    )
}

/** The rows, at most 60 % of the window high, with a fade at the bottom while more is below. */
@Composable
private fun ColumnScope.RunList(rows: List<RunRow>) {
    val state = rememberLazyListState()
    val most =
        with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height * 0.6f).toDp() }
    LazyColumn(
        Modifier.padding(top = 12.dp)
            .weight(1f, fill = false)
            .heightIn(max = most)
            .testTag("run_list")
            .fadeAtTheBottom(state),
        state,
    ) {
        items(rows, key = { it.uri.toString() }) { RunRowView(it) }
    }
}

/** A fade over the last stretch of a list that goes on below; none at its end. */
private fun Modifier.fadeAtTheBottom(state: LazyListState): Modifier = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
}
    .drawWithContent {
        drawContent()
        if (state.canScrollForward) {
            val fade = 24.dp.toPx()
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.Black, Color.Transparent),
                    startY = size.height - fade,
                    endY = size.height,
                ),
                topLeft = Offset(0f, size.height - fade),
                size = Size(size.width, fade),
                blendMode = BlendMode.DstIn,
            )
        }
    }

@Composable
private fun RunRowView(row: RunRow) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("run_row")) {
        if (row.gone) {
            Text(
                stringResource(R.string.last_run_row_gone),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            return@Column
        }
        Text(row.title.orEmpty(), style = MaterialTheme.typography.bodyLarge)
        row.artist?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Text(
            changedWords(row.body),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** What a row says about what the run changed. */
@Composable
private fun changedWords(body: CardBody): String =
    when (body) {
        is CardBody.Items -> {
            val english = LocalConfiguration.current.locales[0].language == "en"
            val names = body.items.map { sentenceCase(stringResource(it.name), english) }
            stringResource(R.string.last_run_row_changed, names.joinToString(", "))
        }
        CardBody.NoDetails -> stringResource(R.string.last_run_row_no_details)
        CardBody.NothingVisible -> stringResource(R.string.song_undo_nothing_visible)
    }

/**
 * The name of an item inside a sentence: English names start in lower case ("lyrics, cover"), but
 * not an abbreviation ("BPM"); German nouns keep their capital.
 */
private fun sentenceCase(name: String, english: Boolean): String =
    if (english && name.length > 1 && name[1].isLowerCase())
        name.replaceFirstChar { it.lowercase() }
    else name

/** One line under the notices: what became of the last run's undo. */
@Composable
internal fun LastRunLine(result: LastRunResult) {
    val done = pluralStringResource(R.plurals.last_run_done, result.takenBack, result.takenBack)
    Text(
        if (result.not == 0) {
            done
        } else {
            pluralStringResource(R.plurals.last_run_done_not, result.not, done, result.not)
        },
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp),
        color =
            if (result.not == 0) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.error
            },
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
}
