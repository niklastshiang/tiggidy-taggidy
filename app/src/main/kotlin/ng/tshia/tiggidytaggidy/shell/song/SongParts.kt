package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.library.TakeBackResult
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.label
import ng.tshia.tiggidytaggidy.shell.list.dashedOutline
import ng.tshia.tiggidytaggidy.shell.theme.LocalTiggidyColors

/** The lyric lines shown before the part is unfolded. */
private const val FOLDED_LINES = 3

private fun SongState.mark(item: BarItem): MarkState? = marks.firstOrNull { it.item == item }?.state

/**
 * One cell of the tags card: a label, a value and the mark of its bar item (none: not on the bar).
 */
private class TagCell(
    val label: String,
    val value: String?,
    val mark: MarkState?,
    val wide: Boolean,
)

@Composable
private fun tagCells(state: SongState): List<TagCell> {
    val tags = state.tags
    val cover =
        when {
            !state.hasCover -> null
            state.coverSize != null ->
                stringResource(
                    R.string.song_cover_size,
                    state.coverSize.width,
                    state.coverSize.height,
                )
            else -> stringResource(R.string.song_cover_size_unknown)
        }
    return listOf(
        TagCell(
            BarItem.TITLE.label(),
            tags.title?.takeIf { it.isNotBlank() },
            state.mark(BarItem.TITLE),
            true,
        ),
        TagCell(
            BarItem.ARTIST.label(),
            tags.artist?.takeIf { it.isNotBlank() },
            state.mark(BarItem.ARTIST),
            true,
        ),
        TagCell(
            BarItem.ALBUM.label(),
            tags.album?.takeIf { it.isNotBlank() },
            state.mark(BarItem.ALBUM),
            true,
        ),
        TagCell(
            stringResource(R.string.song_tag_album_artist),
            tags.albumArtist?.takeIf { it.isNotBlank() },
            null,
            true,
        ),
        TagCell(BarItem.YEAR.label(), tags.year?.toString(), state.mark(BarItem.YEAR), false),
        TagCell(
            BarItem.TRACK_NUMBER.label(),
            tags.trackNumber?.toString(),
            state.mark(BarItem.TRACK_NUMBER),
            false,
        ),
        TagCell(
            stringResource(R.string.song_tag_genre),
            tags.genre?.takeIf { it.isNotBlank() },
            state.mark(BarItem.SUBGENRE),
            true,
        ),
        TagCell(
            BarItem.MOOD.label(),
            tags.mood?.takeIf { it.isNotBlank() },
            state.mark(BarItem.MOOD),
            false,
        ),
        TagCell(BarItem.BPM.label(), tags.bpm?.toString(), state.mark(BarItem.BPM), false),
        TagCell(BarItem.COVER.label(), cover, state.mark(BarItem.COVER), true),
    )
}

/** The tags in two columns, a mark per item of the bar. */
@Composable
internal fun TagsCard(state: SongState) {
    val cells = tagCells(state)
    Column(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 16.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(24.dp))
            .padding(vertical = 6.dp),
    ) {
        var i = 0
        while (i < cells.size) {
            val cell = cells[i]
            if (cell.wide || i + 1 == cells.size || cells[i + 1].wide) {
                TagCellView(cell, Modifier.fillMaxWidth())
                i += 1
            } else {
                Row(Modifier.fillMaxWidth()) {
                    TagCellView(cell, Modifier.weight(1f))
                    TagCellView(cells[i + 1], Modifier.weight(1f))
                }
                i += 2
            }
        }
    }
}

@Composable
private fun TagCellView(cell: TagCell, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val missing = cell.value == null
    Row(
        modifier
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                cell.label,
                color = colors.onSurfaceVariant,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight(550),
            )
            Text(
                cell.value ?: stringResource(R.string.song_missing_value),
                color =
                    when {
                        !missing -> colors.onSurface
                        cell.mark == MarkState.MISSING_FILLABLE -> colors.error
                        else -> colors.onSurfaceVariant
                    },
                fontSize = 16.sp,
                lineHeight = 22.sp,
            )
        }
        MarkDot(cell.mark)
    }
}

/** The round mark of a bar item: filled check, red ring, or dashed ring; nothing when null. */
@Composable
internal fun MarkDot(state: MarkState?) {
    val colors = MaterialTheme.colorScheme
    val dot = Modifier.size(22.dp)
    when (state) {
        null -> Unit
        MarkState.MET ->
            Box(dot.background(colors.primary, CircleShape), Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    contentDescription = stringResource(R.string.song_mark_met),
                    Modifier.size(14.dp),
                    tint = colors.onPrimary,
                )
            }
        MarkState.MISSING_FILLABLE -> {
            val said = stringResource(R.string.song_mark_missing)
            Box(
                dot.border(2.dp, colors.error, CircleShape).clearAndSetSemantics {
                    contentDescription = said
                },
            )
        }
        MarkState.MISSING_NOT_FILLABLE -> {
            val said = stringResource(R.string.song_mark_missing_unfillable)
            Box(
                dot.dashedOutline(colors.outline, 1.5.dp, 11.dp).clearAndSetSemantics {
                    contentDescription = said
                },
            )
        }
    }
}

/** The lyrics: their state, the lines in a part that unfolds, and Retry where it applies. */
@Composable
internal fun LyricsCard(state: SongState, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val lyrics = state.lyrics
    val lines = lyricLines(lyrics.synced, lyrics.plain)
    var open by rememberSaveable { mutableStateOf(false) }
    val mark = state.mark(BarItem.SYNCED_LYRICS)
    Column(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)
            .fillMaxWidth()
            .background(colors.surfaceContainer, RoundedCornerShape(24.dp))
            .padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    BarItem.SYNCED_LYRICS.label(),
                    color = colors.onSurfaceVariant,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight(550),
                )
                // An error only where something went wrong: taking back was the owner's choice.
                val wrong = state.canRetry && lyrics.line != LyricsLine.TakenBack
                Text(
                    lyrics.text(),
                    color = if (wrong) colors.error else colors.onSurface,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    fontWeight = if (wrong) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
            MarkDot(mark)
        }
        if (lines.isNotEmpty()) {
            val shown = if (open) lines else lines.take(FOLDED_LINES)
            Column(
                Modifier.fillMaxWidth()
                    .background(colors.background, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (line in shown) LyricLineView(line)
                if (lines.size > FOLDED_LINES) {
                    TextButton(
                        onClick = { open = !open },
                        Modifier.align(Alignment.Start).heightIn(min = 44.dp),
                    ) {
                        Text(
                            if (open) stringResource(R.string.song_lyrics_show_fewer)
                            else
                                pluralStringResource(
                                    R.plurals.song_lyrics_show_all,
                                    lines.size,
                                    lines.size,
                                ),
                            color = colors.primary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
        if (state.canRetry) {
            Button(
                onClick = onRetry,
                Modifier.align(Alignment.Start).heightIn(min = 48.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                    ),
            ) {
                Icon(
                    painterResource(R.drawable.ic_retry),
                    contentDescription = null,
                    Modifier.size(20.dp),
                )
                Text(
                    stringResource(R.string.song_retry),
                    Modifier.padding(start = 8.dp),
                    fontSize = 15.sp,
                    fontWeight = FontWeight(650),
                )
            }
        }
    }
}

@Composable
private fun LyricLineView(line: LyricLine) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            line.startMs?.let { formatLineTime(it) } ?: stringResource(R.string.song_fact_unknown),
            color = colors.onSurfaceVariant,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontFamily = FontFamily.Monospace,
        )
        Text(
            line.text,
            color = if (line.startMs == null) colors.onSurfaceVariant else colors.onSurface,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
}

/** The quality card tinted by the light, with the word and one line, unfolding to the details. */
@Composable
internal fun QualityCard(quality: QualityView) {
    val colors = MaterialTheme.colorScheme
    val tint = LocalTiggidyColors.current
    val (container, strong) =
        when (quality.light) {
            Light.GREEN -> tint.goodContainer to tint.onGoodContainer
            Light.YELLOW -> tint.okContainer to tint.onOkContainer
            Light.RED -> tint.lowContainer to tint.onLowContainer
        }
    var open by rememberSaveable { mutableStateOf(false) }
    val toggle =
        stringResource(if (open) R.string.song_quality_hide else R.string.song_quality_show)
    Column(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)
            .fillMaxWidth()
            .background(container, RoundedCornerShape(24.dp))
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    BarItem.QUALITY.label(),
                    color = colors.onSurfaceVariant,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight(550),
                )
                Row {
                    Text(
                        quality.light.word(),
                        color = strong,
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight(650),
                    )
                    Text(
                        " · " + quality.line.text(),
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight(650),
                    )
                }
            }
            IconButton(
                onClick = { open = !open },
                Modifier.size(44.dp),
                colors = IconButtonDefaults.iconButtonColors(containerColor = colors.background),
            ) {
                Icon(
                    painterResource(R.drawable.ic_chevron_down),
                    contentDescription = toggle,
                    Modifier.rotate(if (open) 180f else 0f),
                    tint = colors.onSurfaceVariant,
                )
            }
        }
        if (open) {
            Column(
                Modifier.fillMaxWidth()
                    .background(colors.background, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                for ((label, value) in quality.details.facts()) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            label,
                            color = colors.onSurfaceVariant,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        )
                        Text(
                            value,
                            Modifier.weight(1f),
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            textAlign = TextAlign.End,
                        )
                    }
                }
            }
        }
        Text(
            stringResource(R.string.song_deep_check),
            color = colors.onSurfaceVariant,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
    }
}

/**
 * Undo (SPEC-undo, 10): when the app last changed the file ([writtenAt], null: nothing to take
 * back) with "Take back change", which asks once before [onTakeBack]; and what became of the last
 * time ([result]). Nothing is drawn when there is neither.
 */
@Composable
internal fun UndoCard(writtenAt: Long?, result: TakeBackResult?, onTakeBack: () -> Unit) {
    if (writtenAt == null && result == null) return
    val colors = MaterialTheme.colorScheme
    val date = writtenAt?.let { undoDate(it) }
    var asking by remember { mutableStateOf(false) }
    if (asking && date != null) {
        AlertDialog(
            onDismissRequest = { asking = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        asking = false
                        onTakeBack()
                    },
                ) {
                    Text(stringResource(R.string.song_undo_confirm), color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { asking = false }) {
                    Text(stringResource(R.string.song_undo_cancel))
                }
            },
            title = { Text(stringResource(R.string.song_undo_title)) },
            text = { Text(stringResource(R.string.song_undo_text, date)) },
        )
    }
    Column(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)
            .fillMaxWidth()
            .background(colors.surfaceContainer, RoundedCornerShape(24.dp))
            .padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            stringResource(R.string.song_undo_label),
            color = colors.onSurfaceVariant,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight(550),
        )
        if (result != null) {
            Text(
                result.text(),
                color = if (result == TakeBackResult.TAKEN_BACK) colors.onSurface else colors.error,
                fontSize = 16.sp,
                lineHeight = 22.sp,
            )
        }
        if (date != null) {
            Text(
                stringResource(R.string.song_undo_written, date),
                color = colors.onSurface,
                fontSize = 16.sp,
                lineHeight = 22.sp,
            )
            Button(
                onClick = { asking = true },
                Modifier.align(Alignment.Start).heightIn(min = 48.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                    ),
            ) {
                Text(
                    stringResource(R.string.song_undo_action),
                    fontSize = 15.sp,
                    fontWeight = FontWeight(650),
                )
            }
        }
    }
}
