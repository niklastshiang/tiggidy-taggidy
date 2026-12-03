package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.Mark
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.nameRes
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.setup.progressText
import ng.tshia.tiggidytaggidy.shell.theme.LocalTiggidyColors

/** Loads a row's small cover from the app's cache; null when the file cannot be read. */
fun interface ThumbnailLoader {
    /** Decodes the thumbnail file [name], off the main thread. */
    suspend fun load(name: String): ImageBitmap?
}

/** A missing requirement (or the models) as an amber card with the button that fixes it. */
@Composable
internal fun Notice(status: StepStatus, waiting: Int, onFix: (StepStatus) -> Unit) {
    val colors = LocalTiggidyColors.current
    val fix = status.fix
    val size =
        (fix as? Fix.DownloadModels)
            ?.let { Formatter.formatShortFileSize(LocalContext.current, it.totalBytes) }
            .orEmpty()
    val text = status.step.noticeText(waiting, size)
    val waitingForWifi = fix is Fix.DownloadModels && fix.consented
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
            .fillMaxWidth()
            .background(colors.noticeContainer, RoundedCornerShape(20.dp))
            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text.title,
                color = colors.onNoticeContainer,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight(650),
            )
            Text(
                if (fix is Fix.DownloadModels && waitingForWifi) fix.progressText() else text.text,
                color = colors.onNoticeContainer,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
        if (!waitingForWifi) {
            Button(
                onClick = { onFix(status) },
                Modifier.height(44.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.onNoticeContainer,
                        contentColor = colors.noticeContainer,
                    ),
                contentPadding = PaddingValues(horizontal = 18.dp),
            ) {
                Text(
                    stringResource(
                        if (status.step == SetupStep.MODELS) R.string.list_download
                        else R.string.list_fix,
                    ),
                    fontSize = 14.sp,
                    fontWeight = FontWeight(650),
                )
            }
        }
    }
}

/** The amber card for a write refused for lack of room: a sentence, no button to press. */
@Composable
internal fun StorageShortNotice() {
    val colors = LocalTiggidyColors.current
    Text(
        stringResource(R.string.notice_storage_short),
        Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
            .fillMaxWidth()
            .background(colors.noticeContainer, RoundedCornerShape(20.dp))
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        color = colors.onNoticeContainer,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight(650),
    )
}

/** The progress card while the alignment service runs, with Cancel. */
@Composable
internal fun ProgressCard(card: ProgressCard, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val percent = if (card.total > 0) card.done * 100 / card.total else 0
    val description = stringResource(R.string.list_progress_description, percent)
    Column(
        Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
            .fillMaxWidth()
            .background(colors.primaryContainer, RoundedCornerShape(24.dp))
            .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.list_progress_title, card.n, card.m),
                    color = colors.onPrimaryContainer,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.4.sp,
                )
                Text(
                    card.title,
                    color = colors.onPrimaryContainer,
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onCancel, Modifier.height(44.dp)) {
                Text(
                    stringResource(R.string.list_cancel),
                    color = colors.onPrimaryContainer,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        val bar =
            Modifier.fillMaxWidth().padding(end = 8.dp).semantics {
                contentDescription = description
            }
        if (card.total > 0) {
            LinearWavyProgressIndicator(
                progress = { card.done.toFloat() / card.total },
                modifier = bar,
                color = colors.primary,
                trackColor = LocalTiggidyColors.current.cardTrack,
            )
        } else {
            LinearWavyProgressIndicator(
                modifier = bar,
                color = colors.primary,
                trackColor = LocalTiggidyColors.current.cardTrack,
            )
        }
    }
}

/** A group's label on the left, its count on the right. */
@Composable
internal fun GroupHeader(group: SongGroup, start: Dp, end: Dp) {
    Row(
        Modifier.fillMaxWidth().padding(start = start, end = end, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            group.label.text(),
            Modifier.weight(1f),
            color = MaterialTheme.colorScheme.primary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight(650),
        )
        Text(
            group.countText(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
    }
}

/**
 * One song: thumbnail, title, artist, the strip of marks and the line below. A tap on the strip and
 * its line calls [onMarks] ("What the marks mean"), a tap anywhere else [onOpen].
 */
@Composable
internal fun SongRowView(
    row: SongRow,
    thumbnails: ThumbnailLoader,
    onOpen: (Uri) -> Unit,
    onMarks: (SongRow) -> Unit,
    start: Dp,
    end: Dp,
) {
    val colors = MaterialTheme.colorScheme
    val marksLabel = stringResource(R.string.marks_title)
    Row(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button) { onOpen(row.uri) }
            .padding(start = start, end = end, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Thumbnail(row.thumbnail, thumbnails)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                row.title,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight(550),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                row.artist ?: stringResource(R.string.row_unknown_artist),
                color = colors.onSurfaceVariant,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // The strip and its line are a tap target of their own, at least 48 dp high.
            Column(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(
                    onClickLabel = marksLabel,
                    role = Role.Button,
                ) {
                    onMarks(row)
                },
                verticalArrangement = Arrangement.Center,
            ) {
                Strip(row.marks)
                RowNote(row, Modifier.padding(top = 3.dp))
            }
        }
    }
}

/** The line below the strip: the lyrics line, else "Meets the bar", else what is missing. */
@Composable
private fun RowNote(row: SongRow, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val lyrics = row.lyrics
    val gaps = row.gaps.map { stringResource(it.nameRes) }
    val (text, color, weight) =
        when {
            lyrics != null ->
                Triple(
                    lyrics.rowText(),
                    if (lyrics is LyricsLine.NothingFound || lyrics is LyricsLine.Failed)
                        colors.error
                    else colors.onSurfaceVariant,
                    if (lyrics is LyricsLine.NothingFound || lyrics is LyricsLine.Failed) 600
                    else 400,
                )
            row.meetsBar ->
                Triple(stringResource(R.string.row_meets), LocalTiggidyColors.current.good, 600)
            else ->
                Triple(
                    stringResource(
                        R.string.row_missing,
                        gaps.joinToString(", "),
                    ),
                    colors.onSurfaceVariant,
                    400,
                )
        }
    Text(
        text,
        modifier,
        color = color,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight(weight),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * One segment per chosen item of the bar: filled when met, a red outline when missing and fillable,
 * a dashed grey outline when missing and not fillable in this version. [description] is what a
 * screen reader says; by default "n of m items of the bar met".
 */
@Composable
internal fun Strip(
    marks: List<Mark>,
    modifier: Modifier = Modifier,
    height: Dp = 7.dp,
    gap: Dp = 3.dp,
    description: String? = null,
) {
    val met = marks.count { it.state == MarkState.MET }
    val said =
        description
            ?: pluralStringResource(R.plurals.row_bar_description, marks.size, met, marks.size)
    Row(
        modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = said },
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        for (mark in marks) MarkSegment(mark.state, Modifier.weight(1f), height)
    }
}

/**
 * One mark of the bar as the strip draws it: a filled pill when met, a red outline when missing and
 * fillable, a dashed grey outline when missing and not fillable in this version. The sheet "What
 * the marks mean" draws the same.
 */
@Composable
internal fun MarkSegment(state: MarkState, modifier: Modifier, height: Dp = 7.dp) {
    val colors = MaterialTheme.colorScheme
    val segment = modifier.height(height)
    val corner = height / 2 + 0.5.dp
    when (state) {
        MarkState.MET -> Box(segment.background(colors.primary, RoundedCornerShape(corner)))
        MarkState.MISSING_FILLABLE ->
            Box(segment.border(2.dp, colors.error, RoundedCornerShape(corner)))
        MarkState.MISSING_NOT_FILLABLE -> Box(segment.dashedOutline(colors.outline, 1.5.dp, corner))
    }
}

/** A dashed outline of [width] around a rounded rectangle with corners of [radius]. */
internal fun Modifier.dashedOutline(color: Color, width: Dp, radius: Dp): Modifier = drawBehind {
    val stroke = width.toPx()
    drawRoundRect(
        color,
        topLeft = Offset(stroke / 2, stroke / 2),
        size = Size(size.width - stroke, size.height - stroke),
        cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))),
    )
}

/**
 * The 64 dp thumbnail: the cache file [name] once decoded, a tile with a note while it loads or
 * when it cannot be read, a dashed empty tile when the song has no cover.
 */
@Composable
private fun Thumbnail(name: String?, loader: ThumbnailLoader) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    if (name == null) {
        Box(Modifier.size(64.dp).dashedOutline(colors.outline, 1.5.dp, 16.dp), Alignment.Center) {
            NoteIcon(colors.onSurfaceVariant)
        }
        return
    }
    val image by produceState<ImageBitmap?>(null, name) { value = loader.load(name) }
    Box(
        Modifier.size(64.dp).clip(shape).background(colors.surfaceContainerHigh),
        Alignment.Center,
    ) {
        image?.let {
            Image(
                it,
                contentDescription = null,
                Modifier.size(64.dp),
                contentScale = ContentScale.Crop,
            )
        } ?: NoteIcon(colors.onSurfaceVariant)
    }
}

@Composable
private fun NoteIcon(tint: Color) {
    Icon(
        painterResource(R.drawable.ic_setup_music),
        contentDescription = null,
        Modifier.size(26.dp),
        tint = tint,
    )
}

/** The folded or unfolded header card of the existing songs. */
@Composable
internal fun ExistingCard(existing: ExistingPart, onToggle: () -> Unit, closed: Boolean) {
    val colors = MaterialTheme.colorScheme
    val summary = existing.summary
    val label =
        stringResource(if (existing.folded) R.string.existing_show else R.string.existing_hide)
    val parts = buildList {
        add(pluralStringResource(R.plurals.existing_songs, summary.songs, summary.songs))
        add(pluralStringResource(R.plurals.existing_meet, summary.meetingBar, summary.meetingBar))
        summary.mostCommonGap?.let {
            add(stringResource(R.string.existing_gap, stringResource(it.nameRes)))
        }
    }
    val shape =
        if (closed) RoundedCornerShape(24.dp)
        else RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    Row(
        Modifier.padding(horizontal = 12.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceContainer)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onToggle)
            .padding(
                start = 18.dp,
                end = 12.dp,
                top = 14.dp,
                bottom = if (closed) 14.dp else 10.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(R.string.existing_title),
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight(650),
            )
            Text(
                parts.joinToString(" · "),
                color = colors.onSurfaceVariant,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
        Box(
            Modifier.size(40.dp).background(colors.surfaceContainerHigh, CircleShape),
            Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_chevron_down),
                contentDescription = label,
                Modifier.size(22.dp).rotate(if (existing.folded) 0f else 180f),
                tint = colors.onSurfaceVariant,
            )
        }
    }
}
