package ng.tshia.tiggidytaggidy.shell.song

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.genremood.GenreSource
import ng.tshia.tiggidytaggidy.library.TakeBackResult
import ng.tshia.tiggidytaggidy.loudness.gainText
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.cleanup.SongToClean
import ng.tshia.tiggidytaggidy.shell.label
import ng.tshia.tiggidytaggidy.shell.list.dashedOutline
import ng.tshia.tiggidytaggidy.shell.parts.AppButton
import ng.tshia.tiggidytaggidy.shell.parts.ButtonSize
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.MeasuringMark
import ng.tshia.tiggidytaggidy.shell.parts.TiggidyLoading
import ng.tshia.tiggidytaggidy.shell.parts.UndoCardState
import ng.tshia.tiggidytaggidy.shell.parts.segmentedCorners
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
    /** The mood's words, drawn as chips in place of the [value]. */
    val chips: List<String> = emptyList(),
    /** The line below the value: where a genre came from, or why there is none. */
    val note: CellNote? = null,
    /** The [value] says why there is none: it is not a value of the file. */
    val reason: Boolean = false,
    /**
     * The reason is settled: this version cannot fill the gap, and the pill is the outlined one.
     */
    val settled: Boolean = false,
)

/** A line with a small [icon] below the value of a cell (docs/drawings/release5/Main.dc.html). */
private class CellNote(@DrawableRes val icon: Int, val text: String)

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
    val genreMood = state.genreMood
    val genreNone = genreMood.genreWhy
    val moodNone = genreMood.moodWhy
    val moods = moodsShown(tags.mood) { stringResource(it) }
    return listOfNotNull(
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
            BarItem.ALBUM_ARTIST.label(),
            tags.albumArtist?.takeIf { it.isNotBlank() },
            state.mark(BarItem.ALBUM_ARTIST),
            true,
        ),
        TagCell(BarItem.YEAR.label(), tags.year?.toString(), state.mark(BarItem.YEAR), false),
        TagCell(
            BarItem.TRACK_NUMBER.label(),
            tags.trackNumber?.toString(),
            state.mark(BarItem.TRACK_NUMBER),
            false,
        ),
        // The disc and the loudness only where they say something (SPEC-more-tags 12).
        TagCell(
                BarItem.DISC_NUMBER.label(),
                tags.discNumber?.toString(),
                state.mark(BarItem.DISC_NUMBER),
                false,
            )
            .takeIf { it.value != null || it.mark != null },
        TagCell(
                BarItem.LOUDNESS.label(),
                tags.trackGain?.let { gainText(it) },
                state.mark(BarItem.LOUDNESS),
                false,
                settled = state.mark(BarItem.LOUDNESS) == MarkState.MISSING_NOT_FILLABLE,
            )
            .takeIf { it.value != null || it.mark != null },
        TagCell(
            stringResource(R.string.song_tag_genre),
            tags.genre?.takeIf { it.isNotBlank() }
                ?: genreNone?.let { stringResource(R.string.song_genre_none) },
            state.mark(BarItem.SUBGENRE),
            true,
            note =
                when {
                    genreNone == NoneBecause.CANNOT_BE_HEARD ->
                        CellNote(
                            R.drawable.ic_genre_unheard,
                            stringResource(R.string.song_genre_cannot_be_heard),
                        )
                    genreNone != null ->
                        CellNote(
                            R.drawable.ic_genre_unheard,
                            stringResource(R.string.song_genre_nothing_heard),
                        )
                    genreMood.genreSource == GenreSource.MUSICBRAINZ ->
                        CellNote(
                            R.drawable.ic_genre_musicbrainz,
                            stringResource(R.string.song_genre_from_musicbrainz),
                        )
                    genreMood.genreSource == GenreSource.HEARD ->
                        CellNote(
                            R.drawable.ic_genre_heard,
                            stringResource(R.string.song_genre_heard),
                        )
                    else -> null
                },
            reason = genreNone != null && tags.genre.isNullOrBlank(),
            settled = genreNone != null,
        ),
        TagCell(
            BarItem.MOOD.label(),
            when (moodNone) {
                null -> null
                NoneBecause.NEEDS_MODELS -> stringResource(R.string.song_mood_not_yet)
                else -> stringResource(R.string.song_mood_none)
            },
            state.mark(BarItem.MOOD),
            true,
            chips = moods,
            note =
                moodNone?.let {
                    CellNote(
                        R.drawable.ic_genre_unheard,
                        stringResource(
                            when (it) {
                                NoneBecause.CANNOT_BE_HEARD -> R.string.song_mood_cannot_be_heard
                                NoneBecause.NOTHING_HEARD -> R.string.song_mood_nothing_heard
                                NoneBecause.NEEDS_MODELS -> R.string.song_mood_needs_models
                            },
                        ),
                    )
                },
            reason = moodNone != null,
            settled = moodNone != null && moodNone != NoneBecause.NEEDS_MODELS,
        ),
        TagCell(BarItem.COVER.label(), cover, state.mark(BarItem.COVER), true),
    )
}

/**
 * The tags as segmented rows (SPEC-expressive-look, 19): two short ones share a row. A missing item
 * of the bar is tinted and carries the pill "Gap".
 */
@Composable
internal fun TagsCard(
    state: SongState,
    explicitChoice: Boolean? = null,
    onExplicit: (Boolean) -> Unit = {},
    tempoChoice: TempoChoice? = null,
    onTempo: (TempoChoice) -> Unit = {},
) {
    val cells = tagCells(state)
    val rows = mutableListOf<List<TagCell>>()
    var i = 0
    while (i < cells.size) {
        val alone = cells[i].wide || i + 1 == cells.size || cells[i + 1].wide
        rows += if (alone) listOf(cells[i]) else listOf(cells[i], cells[i + 1])
        i += if (alone) 1 else 2
    }
    // The BPM and the mark stand before the cover, the last row
    // (docs/drawings/release4/Song.dc.html).
    val beforeCover = rows.lastIndex
    val count = rows.size + if (state.writable) 2 else 1
    Column(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 16.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        rows.forEachIndexed { index, row ->
            if (index == beforeCover) {
                val inner = RoundedCornerShape(INNER)
                TempoRow(state, tempoChoice, onTempo, inner)
                if (state.writable) {
                    ExplicitRow(
                        state.explicit,
                        explicitChoice ?: state.explicit,
                        onExplicit,
                        inner,
                    )
                }
            }
            val (top, bottom) =
                segmentedCorners(if (index == beforeCover) count - 1 else index, count)
            if (row.size == 1) {
                TagCellView(
                    row[0],
                    Modifier.fillMaxWidth(),
                    RoundedCornerShape(top, top, bottom, bottom),
                )
            } else {
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    TagCellView(
                        row[0],
                        Modifier.weight(1f).fillMaxHeight(),
                        RoundedCornerShape(top, INNER, INNER, bottom),
                    )
                    TagCellView(
                        row[1],
                        Modifier.weight(1f).fillMaxHeight(),
                        RoundedCornerShape(INNER, top, bottom, INNER),
                    )
                }
            }
        }
    }
}

private val INNER = 6.dp

/**
 * The row "Explicit" (SPEC-explicit 4 and 5): one switch that shows what the file says ([inFile]),
 * or where the owner put it ([on]), with the line that it is used on leaving when the two differ.
 */
@Composable
private fun ExplicitRow(inFile: Boolean, on: Boolean, onChange: (Boolean) -> Unit, shape: Shape) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(shape)
            .background(colors.surfaceContainer)
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.song_explicit),
                color = colors.onSurface,
                fontSize = 17.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight(550),
            )
            if (on != inFile) {
                Text(
                    stringResource(R.string.song_used_on_leaving),
                    color = colors.primary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight(650),
                )
            }
        }
        Switch(checked = on, onCheckedChange = null)
    }
}

@Composable
private fun TagCellView(cell: TagCell, modifier: Modifier, shape: Shape) {
    val colors = MaterialTheme.colorScheme
    val own = LocalTiggidyColors.current
    val gap = cell.mark != null && cell.mark != MarkState.MET && cell.mark != MarkState.DECLINED
    val text = if (gap) own.onGapContainer else colors.onSurface
    val soft = if (gap) own.onGapContainer else colors.onSurfaceVariant
    Row(
        modifier
            .heightIn(min = 64.dp)
            .background(if (gap) own.gapContainer else colors.surfaceContainer, shape)
            .padding(start = 18.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                cell.label,
                color = soft,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight(600),
            )
            if (cell.chips.isNotEmpty()) {
                FlowRow(
                    Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    cell.chips.forEach { MoodChip(it) }
                }
            } else {
                Text(
                    cell.value ?: stringResource(R.string.song_missing_value),
                    color = if (cell.value == null || cell.reason) soft else text,
                    fontSize = 17.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight(550),
                )
            }
            cell.note?.let { note ->
                Row(
                    Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        painterResource(note.icon),
                        contentDescription = null,
                        Modifier.size(16.dp),
                        tint = soft,
                    )
                    Text(
                        note.text,
                        Modifier.weight(1f),
                        color = soft,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                }
            }
        }
        if (gap)
            GapPill(
                cell.mark == MarkState.MISSING_FILLABLE && !cell.settled,
                cannotAdd = cell.mark == MarkState.MISSING_NOT_FILLABLE,
            )
        else MarkDot(cell.mark)
    }
}

/** One mood of the song as a chip (docs/drawings/release5/Main.dc.html). */
@Composable
private fun MoodChip(mood: String) {
    val colors = MaterialTheme.colorScheme
    Text(
        mood,
        Modifier.heightIn(min = 32.dp)
            .background(colors.secondaryContainer, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        color = colors.onSecondaryContainer,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight(600),
    )
}

/**
 * The pill of a missing item: filled when the app can still fill it ([fillable]), outlined when it
 * cannot. When the app tried for this file and cannot add the item ([cannotAdd], the mark
 * [MarkState.MISSING_NOT_FILLABLE]) the pill says so, as the card, the strip and the legend do
 * (SPEC-standings F17). A screen reader hears what the mark said before.
 */
@Composable
internal fun GapPill(
    fillable: Boolean,
    modifier: Modifier = Modifier,
    cannotAdd: Boolean = false,
) {
    val own = LocalTiggidyColors.current
    val said =
        stringResource(
            if (cannotAdd) R.string.song_mark_missing_unfillable else R.string.song_mark_missing,
        )
    val shape = RoundedCornerShape(12.dp)
    Text(
        stringResource(if (cannotAdd) R.string.song_gap_unfillable else R.string.song_gap),
        (if (fillable) modifier.background(own.onGapContainer, shape)
            else modifier.border(1.5.dp, own.onGapContainer, shape))
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .semantics { contentDescription = said },
        color = if (fillable) own.gapContainer else own.onGapContainer,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight(700),
    )
}

/**
 * The round mark of a bar item: filled check, red ring, dashed ring, or a minus in a grey disc (a
 * no); nothing when null.
 */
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
        MarkState.NOT_MEASURED ->
            Box(dot.border(1.5.dp, colors.outline, CircleShape), Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_hourglass),
                    contentDescription = stringResource(state.spoken),
                    Modifier.size(12.dp),
                    tint = colors.outline,
                )
            }
        MarkState.DECLINED ->
            Box(dot.background(colors.outline, CircleShape), Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_declined),
                    contentDescription = stringResource(R.string.song_mark_declined),
                    Modifier.size(14.dp),
                    tint = colors.surface,
                )
            }
        MarkState.MISSING_NOT_FILLABLE,
        MarkState.LOW_QUALITY,
        MarkState.DAMAGED -> {
            val said = stringResource(state.spoken)
            Box(
                dot.dashedOutline(colors.outline, 1.5.dp, 11.dp).clearAndSetSemantics {
                    contentDescription = said
                },
            )
        }
    }
}

/** The dot's spoken text for the states that are drawn dashed or not measured yet. */
@get:StringRes
internal val MarkState.spoken: Int
    get() =
        when (this) {
            MarkState.LOW_QUALITY -> R.string.song_mark_low_quality
            MarkState.DAMAGED -> R.string.song_mark_damaged
            MarkState.NOT_MEASURED -> R.string.row_not_measured
            else -> R.string.song_mark_missing_unfillable
        }

/**
 * The lyrics, the view's second act (SPEC-expressive-look, 18): their state, the lines in a part
 * that unfolds ("Start over" is in the menu, SPEC-standings 22).
 */
@Composable
internal fun LyricsCard(
    state: SongState,
    beingAligned: Boolean = false,
    cleanedUp: CleanedUp? = null,
    onCleanUp: (SongToClean) -> Unit = {},
    ownText: OwnTextOffer? = null,
) {
    val colors = MaterialTheme.colorScheme
    val lyrics = state.lyrics
    val lines = lyricLines(lyrics.synced, lyrics.plain)
    var open by rememberSaveable { mutableStateOf(false) }
    val mark = state.mark(BarItem.SYNCED_LYRICS)
    Column(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 18.dp)
            .fillMaxWidth()
            .background(colors.primaryContainer, RoundedCornerShape(36.dp))
            .padding(start = 20.dp, end = 18.dp, top = 20.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    BarItem.SYNCED_LYRICS.label(),
                    color = colors.onPrimaryContainer,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight(700),
                    letterSpacing = 0.3.sp,
                )
                // An error only where the lyrics went wrong: taking back was the owner's choice,
                // and
                // Retry is also there for a song that was not recognised.
                val wrong =
                    lyrics.line is LyricsLine.Failed ||
                        lyrics.line is LyricsLine.NothingFound ||
                        lyrics.line is LyricsLine.OwnMisfit ||
                        lyrics.line is LyricsLine.OwnCannot
                Text(
                    if (beingAligned && lyrics.line is LyricsLine.OwnWaiting) {
                        stringResource(R.string.own_text_timing)
                    } else {
                        lyrics.text()
                    },
                    color = if (wrong) colors.error else colors.onPrimaryContainer,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    fontWeight = if (wrong) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
            if (beingAligned) {
                // Work of unknown length (SPEC-expressive-look, 6).
                TiggidyLoading(
                    stringResource(R.string.song_lyrics_aligning),
                    size = 32.dp,
                    color = colors.onPrimaryContainer,
                )
            }
            MarkDot(mark)
        }
        if (ownText != null) OwnTextPart(state, ownText, beingAligned)
        if (lines.isNotEmpty()) {
            val shown = if (open) lines else lines.take(FOLDED_LINES)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                shown.forEachIndexed { index, line -> LyricLineView(line, index) }
            }
        }
        LyricsToClean(state.toClean, cleanedUp, onCleanUp)
        if (lines.size > FOLDED_LINES) {
            AppButton(
                if (open) stringResource(R.string.song_lyrics_show_fewer)
                else
                    pluralStringResource(
                        R.plurals.song_lyrics_show_all,
                        lines.size,
                        lines.size,
                    ),
                { open = !open },
                ButtonWeight.PREFERRED,
                size = ButtonSize.FOOT,
            )
        }
    }
}

/** A line with its time as a pill; the first is the largest, the next two large. */
@Composable
private fun LyricLineView(line: LyricLine, index: Int) {
    val colors = MaterialTheme.colorScheme
    val (size, height, weight) =
        when {
            index == 0 -> Triple(26.sp, 32.sp, 750)
            index < FOLDED_LINES -> Triple(22.sp, 28.sp, 600)
            else -> Triple(18.sp, 24.sp, 500)
        }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            line.startMs?.let { formatLineTime(it) } ?: stringResource(R.string.song_fact_unknown),
            Modifier.alignByBaseline()
                .background(colors.surface, RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 3.dp),
            color = colors.onSurface,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight(650),
        )
        Text(
            line.text,
            Modifier.alignByBaseline(),
            color = colors.onPrimaryContainer,
            fontSize = size,
            lineHeight = height,
            fontWeight = FontWeight(weight),
            letterSpacing = (-0.2).sp,
        )
    }
}

/**
 * The quality card tinted by the light, with the word and one line, unfolding to the details. Until
 * the file is measured it is grey, with the hourglass and no light's word (SPEC-song-status 7).
 */
@Composable
internal fun QualityCard(quality: QualityView) {
    val colors = MaterialTheme.colorScheme
    val tint = LocalTiggidyColors.current
    val (container, strong) =
        if (quality.awaitsMeasuring) colors.surfaceContainerHigh to colors.onSurfaceVariant
        else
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
            .background(container, RoundedCornerShape(28.dp))
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (quality.awaitsMeasuring) MeasuringMark()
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
                        quality.word(),
                        color = strong,
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight(650),
                    )
                    if (!quality.awaitsMeasuring) {
                        Text(
                            " · " + quality.line.text(),
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight(650),
                        )
                    }
                }
                if (quality.awaitsMeasuring) {
                    Text(quality.line.text(), fontSize = 14.sp, lineHeight = 20.sp)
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
        for (finding in quality.checkFindings()) {
            Text(
                finding.text(),
                color = colors.onSurfaceVariant,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
        quality.cannotChange()?.let {
            Text(
                stringResource(it),
                color = colors.onSurfaceVariant,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
    }
}

/** The test tag of the undo card. */
internal const val UNDO_CARD = "undo-card"

/**
 * Undo (SPEC-undo, 10): when the app last changed the file ([writtenAt], null: nothing to take
 * back) with "Take back change", which asks once before [onTakeBack]; and what became of the last
 * time ([result]). Nothing is drawn when there is neither.
 */
@Composable
internal fun UndoCard(
    writtenAt: Long?,
    card: UndoCardState?,
    result: TakeBackResult?,
    undoneStepAt: Long?,
    onTakeBack: () -> Unit,
) {
    if (writtenAt == null && result == null) return
    val colors = MaterialTheme.colorScheme
    val date = writtenAt?.let { undoDate(it) }
    var asking by remember { mutableStateOf(false) }
    if (asking && date != null) {
        AlertDialog(
            onDismissRequest = { asking = false },
            confirmButton = {
                AppButton(
                    stringResource(R.string.song_undo_confirm),
                    {
                        asking = false
                        onTakeBack()
                    },
                    ButtonWeight.FINAL,
                )
            },
            dismissButton = {
                AppButton(
                    stringResource(R.string.song_undo_cancel),
                    { asking = false },
                    ButtonWeight.QUIET,
                )
            },
            title = { Text(stringResource(R.string.song_undo_title)) },
            text = { Text(stringResource(R.string.song_undo_text, date)) },
        )
    }
    Column(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)
            .fillMaxWidth()
            .testTag(UNDO_CARD)
            .background(colors.surfaceContainer, RoundedCornerShape(28.dp))
            .padding(start = 20.dp, end = 18.dp, top = 18.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.song_undo_label),
            color = colors.onSurfaceVariant,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight(550),
        )
        val resultText = result?.text(undoneStepAt)
        if (result != null && resultText != null) {
            Text(
                resultText,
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
            card?.let { UndoCardBody(it) }
            AppButton(
                stringResource(R.string.song_undo_action),
                { asking = true },
                ButtonWeight.LEVEL,
                size = ButtonSize.FOOT,
            )
        }
    }
}
