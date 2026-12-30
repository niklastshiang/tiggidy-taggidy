package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import android.text.format.Formatter
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.pipeline.AligningKind
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.Mark
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.nameRes
import ng.tshia.tiggidytaggidy.shell.owner.OwnersWrites
import ng.tshia.tiggidytaggidy.shell.parts.CoverDeparture
import ng.tshia.tiggidytaggidy.shell.parts.DoneMark
import ng.tshia.tiggidytaggidy.shell.parts.ExplicitMark
import ng.tshia.tiggidytaggidy.shell.parts.Highlighted
import ng.tshia.tiggidytaggidy.shell.parts.MeasuringMark
import ng.tshia.tiggidytaggidy.shell.parts.PRESS_SHRINK
import ng.tshia.tiggidytaggidy.shell.parts.PressCorner
import ng.tshia.tiggidytaggidy.shell.parts.RowCorners
import ng.tshia.tiggidytaggidy.shell.parts.StripFill
import ng.tshia.tiggidytaggidy.shell.parts.coverStart
import ng.tshia.tiggidytaggidy.shell.parts.pressProgress
import ng.tshia.tiggidytaggidy.shell.parts.rememberCoverDeparture
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.setup.progressText
import ng.tshia.tiggidytaggidy.shell.status.OpensArrow
import ng.tshia.tiggidytaggidy.shell.status.opens
import ng.tshia.tiggidytaggidy.shell.theme.LocalTiggidyColors

/** Loads a row's small cover from the app's cache; null when the file cannot be read. */
fun interface ThumbnailLoader {
    /** Decodes the thumbnail file [name], off the main thread. */
    suspend fun load(name: String): ImageBitmap?
}

/**
 * A missing requirement (or the models) as an amber card with the button that fixes it. With large
 * letters the button is under the words: beside it they had no room for a long one, and it was
 * broken in two (seen on the phone, 2026-12-30).
 */
@Composable
internal fun Notice(status: StepStatus, waiting: Int, onFix: (StepStatus) -> Unit) {
    val colors = LocalTiggidyColors.current
    val fix = status.fix
    val size =
        (fix as? Fix.DownloadModels)
            ?.let { Formatter.formatShortFileSize(LocalContext.current, it.totalBytes) }
            .orEmpty()
    val oneModel = (fix as? Fix.DownloadModels)?.part == 1
    val metered = (fix as? Fix.DownloadModels)?.wifiOnly == false
    val text = status.step.noticeText(waiting, size, oneModel, metered)
    val waitingForWifi = fix is Fix.DownloadModels && fix.consented
    val card =
        Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
            .fillMaxWidth()
            .background(colors.noticeContainer, RoundedCornerShape(20.dp))
            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)
    val sentence =
        if (fix is Fix.DownloadModels && waitingForWifi) fix.progressText() else text.text
    // A failed download offers the button again: the next step may say "tap Download".
    val offered = !waitingForWifi || fix.failure != null
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(card, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            NoticeWords(text.title, sentence)
            if (offered) NoticeButton(status, onFix, Modifier.align(Alignment.End))
        }
    } else {
        Row(
            card,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            NoticeWords(text.title, sentence, Modifier.weight(1f))
            if (offered) NoticeButton(status, onFix)
        }
    }
}

@Composable
private fun NoticeWords(title: String, sentence: String, modifier: Modifier = Modifier) {
    val color = LocalTiggidyColors.current.onNoticeContainer
    Column(modifier) {
        Text(
            title,
            color = color,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight(650),
        )
        Text(sentence, color = color, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun NoticeButton(
    status: StepStatus,
    onFix: (StepStatus) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalTiggidyColors.current
    Button(
        onClick = { onFix(status) },
        modifier.heightIn(min = 44.dp),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = colors.onNoticeContainer,
                contentColor = colors.noticeContainer,
            ),
        contentPadding = PaddingValues(horizontal = 18.dp),
    ) {
        Text(
            stringResource(
                if (status.step == SetupStep.MODELS) R.string.list_download else R.string.list_fix,
            ),
            fontSize = 14.sp,
            fontWeight = FontWeight(650),
        )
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

/**
 * The amber card after a pass that could not give the app write access to [songs] songs: what
 * happened in a sentence and "Try again", which starts one pass (SPEC-write-grants, "Found on the
 * phone on 2026-12-18", rule 5). It is the card W2 of the status card in a form the list can show
 * now.
 */
@Composable
internal fun GrantsLeftNotice(songs: Int, onTryAgain: () -> Unit) {
    val colors = LocalTiggidyColors.current
    // The button sits under the words, not beside them: at the largest font a button beside them
    // leaves a column too narrow for one German word (measured, native graphics, font scale 2).
    Column(
        Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
            .fillMaxWidth()
            .background(colors.noticeContainer, RoundedCornerShape(20.dp))
            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column {
            Text(
                pluralStringResource(R.plurals.list_grants_left_title, songs, songs),
                color = colors.onNoticeContainer,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight(650),
            )
            Text(
                stringResource(R.string.list_grants_left_text),
                color = colors.onNoticeContainer,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
        Button(
            onClick = onTryAgain,
            Modifier.heightIn(min = 48.dp).align(Alignment.End),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = colors.onNoticeContainer,
                    contentColor = colors.noticeContainer,
                ),
            contentPadding = PaddingValues(horizontal = 18.dp),
        ) {
            Text(
                stringResource(R.string.list_grants_try_again),
                fontSize = 14.sp,
                fontWeight = FontWeight(650),
            )
        }
    }
}

/** The progress card while the alignment service runs, with Cancel. */
@Composable
internal fun ProgressCard(
    card: ProgressCard,
    onCancel: () -> Unit,
    onOpen: (() -> Unit)? = null,
) {
    ProgressFace(
        count = stringResource(R.string.list_progress_count, card.n, card.m),
        sentence =
            stringResource(
                if (card.kind == AligningKind.HEARING) R.string.list_hearing_title
                else R.string.list_progress_title,
                card.n,
                card.m,
            ),
        label =
            stringResource(
                if (card.kind == AligningKind.HEARING) R.string.list_hearing_label
                else R.string.list_progress_label,
            ),
        title = card.title,
        done = card.done,
        total = card.total,
        cancelLabel = stringResource(R.string.list_cancel),
        onCancel = onCancel,
        onOpen = onOpen,
    )
}

/**
 * The look of a progress card (SPEC-expressive-look): the count large, a label and the song in
 * hand, the wavy bar and Cancel; [note] is a line under the button (what Cancel is doing). The
 * alignment service and "Accept all" both show their work like this. With [onOpen] a tap on the
 * card opens the view of what is happening (SPEC-studio-view 1).
 */
@Composable
internal fun ProgressFace(
    count: String,
    sentence: String,
    label: String,
    title: String,
    done: Int,
    total: Int,
    cancelLabel: String,
    onCancel: () -> Unit,
    note: String? = null,
    onOpen: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val percent = if (total > 0) done * 100 / total else 0
    val description = stringResource(R.string.list_progress_description, percent)
    Column(
        Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(36.dp))
            .background(colors.primary)
            .opens(stringResource(R.string.studio_open), onOpen)
            .padding(start = 22.dp, end = 20.dp, top = 20.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                count,
                Modifier.semantics { contentDescription = sentence },
                color = colors.onPrimary,
                fontSize = 72.sp,
                lineHeight = 72.sp,
                fontWeight = FontWeight(850),
                letterSpacing = (-2).sp,
                maxLines = 1,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    color = colors.onPrimary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight(650),
                    letterSpacing = 0.4.sp,
                )
                Text(
                    title,
                    color = colors.onPrimary,
                    fontSize = 26.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight(750),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onOpen != null) OpensArrow(colors.onPrimary)
        }
        val bar = Modifier.fillMaxWidth().semantics { contentDescription = description }
        val stroke = with(LocalDensity.current) { Stroke(6.dp.toPx(), cap = StrokeCap.Round) }
        val track = colors.onPrimary.copy(alpha = TRACK_ALPHA)
        if (total > 0) {
            LinearWavyProgressIndicator(
                progress = { done.toFloat() / total },
                modifier = bar,
                color = colors.onPrimary,
                trackColor = track,
                stroke = stroke,
                trackStroke = stroke,
            )
        } else {
            LinearWavyProgressIndicator(
                modifier = bar,
                color = colors.onPrimary,
                trackColor = track,
                stroke = stroke,
                trackStroke = stroke,
            )
        }
        Button(
            onClick = onCancel,
            Modifier.heightIn(min = 48.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ),
            contentPadding = PaddingValues(horizontal = 24.dp),
        ) {
            Text(cancelLabel, fontSize = 15.sp, fontWeight = FontWeight(650))
        }
        note?.let {
            Text(
                it,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.onPrimary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
    }
}

private const val TRACK_ALPHA = 0.35f

/**
 * A group's label on the left, its count as a tonal pill on the right. The current group of the new
 * songs ([SongGroup.large]) has the larger label (SPEC-expressive-look, 11). A complete group has
 * the header that folds and unfolds it instead ([CompleteHeader]).
 */
@Composable
internal fun GroupHeader(group: SongGroup, start: Dp, end: Dp, onToggle: (GroupId) -> Unit) {
    val fold = group.fold
    if (fold is GroupFold.Complete) {
        CompleteHeader(group, fold.folded) { onToggle(fold.id) }
        return
    }
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(start = start, end = end, top = 18.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            group.label.text(),
            Modifier.weight(1f).semantics { heading() },
            color = colors.primary,
            fontSize = if (group.large) 24.sp else 18.sp,
            lineHeight = if (group.large) 30.sp else 24.sp,
            fontWeight = FontWeight(720),
        )
        Text(
            group.countText(),
            Modifier.background(colors.secondaryContainer, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 5.dp),
            color = colors.onSecondaryContainer,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight(650),
        )
    }
}

/** The header of a letter in A–Z. */
@Composable
internal fun LetterHeader(letter: Char) {
    val spoken = letter.spoken()
    Text(
        "$letter",
        Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 8.dp).semantics {
            heading()
            contentDescription = spoken
        },
        color = MaterialTheme.colorScheme.primary,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight(800),
    )
}

/**
 * The header of a group whose songs all meet the bar; a tap folds or unfolds it. The mark says that
 * they do; a screen reader hears it in words (SPEC-song-status 2).
 */
@Composable
private fun CompleteHeader(group: SongGroup, folded: Boolean, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(if (folded) R.string.group_show else R.string.group_hide)
    val state = stringResource(if (folded) R.string.group_folded else R.string.group_open)
    Row(
        Modifier.padding(
                start = 12.dp,
                end = 12.dp,
                top = 16.dp,
                bottom = if (folded) 0.dp else 8.dp,
            )
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(colors.primaryContainer)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onToggle)
            .semantics {
                heading()
                stateDescription = state
            }
            .padding(start = 20.dp, end = 18.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                group.label.text(),
                color = colors.onPrimaryContainer,
                fontSize = 18.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight(720),
            )
            val said = pluralStringResource(R.plurals.group_all_meet, group.total, group.total)
            Text(
                pluralStringResource(R.plurals.group_count, group.total, group.total),
                Modifier.semantics { contentDescription = said },
                color = colors.onPrimaryContainer,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
        DoneMark(description = null)
        Icon(
            painterResource(R.drawable.ic_chevron_down),
            contentDescription = null,
            Modifier.size(22.dp).rotate(if (folded) 0f else 180f),
            tint = colors.onPrimaryContainer,
        )
    }
}

/**
 * A song of the current group as a large card (SPEC-expressive-look, 10): the cover 108 dp, the
 * title as card title, the strip thicker. It opens the song; the strip and its line are a target of
 * their own, as in a row.
 */
@Composable
internal fun SongCardView(
    row: SongRow,
    thumbnails: ThumbnailLoader,
    onOpen: (Uri) -> Unit,
    onMarks: (SongRow) -> Unit,
    justDone: Set<Int>? = null,
) {
    val colors = MaterialTheme.colorScheme
    val marksLabel = stringResource(R.string.marks_title)
    val interaction = remember { MutableInteractionSource() }
    val press by pressProgress(interaction)
    val departure = rememberCoverDeparture(row.uri, corner = 26.dp)
    val surface by
        animateColorAsState(
            if (justDone != null) colors.primaryContainer else colors.surfaceContainer,
            MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "surface",
        )
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = 1f - PRESS_SHRINK * press
                scaleY = 1f - PRESS_SHRINK * press
            }
            .clip(RoundedCornerShape(32.dp + PressCorner * press))
            .background(surface)
            .semantics { this[Highlighted] = justDone != null }
            .clickable(interaction, LocalIndication.current, role = Role.Button) {
                departure.depart()
                onOpen(row.uri)
            }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Thumbnail(row, thumbnails, departure, size = 108.dp, corner = 26.dp, icon = 40.dp)
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TitleWithMark(
                    row,
                    surface,
                    markSize = 20.sp,
                    Modifier.weight(1f),
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight(720),
                    letterSpacing = (-0.2).sp,
                )
                StandingMark(row, justDone != null)
            }
            Text(
                row.artist ?: stringResource(R.string.row_unknown_artist),
                color = colors.onSurfaceVariant,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Column(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(
                    onClickLabel = marksLabel,
                    role = Role.Button,
                ) {
                    onMarks(row)
                },
                verticalArrangement = Arrangement.Center,
            ) {
                Strip(row.marks, height = 10.dp, gap = 4.dp, filling = justDone.orEmpty())
                RowNote(row, Modifier.padding(top = 6.dp), size = 13.sp)
            }
        }
        if (row.suggestions > 0 && !row.countSuggestions) SuggestionSign(row.suggestions)
    }
}

/** A row's title on one line, cut before the "E" of an explicit song, never the "E" itself. */
@Composable
private fun TitleWithMark(
    row: SongRow,
    surface: Color,
    markSize: TextUnit,
    modifier: Modifier = Modifier,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    fontWeight: FontWeight,
    letterSpacing: TextUnit = TextUnit.Unspecified,
) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            row.title,
            Modifier.weight(1f, fill = false),
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            letterSpacing = letterSpacing,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (row.explicit) {
            ExplicitMark(markSize, MaterialTheme.colorScheme.onSurfaceVariant, surface)
        }
    }
}

/**
 * A song as a compact, segmented row (SPEC-expressive-look, 3 and 10): its own surface
 * ([container]) in [shape], 3 dp from the next row of its group.
 */
@Composable
internal fun SongRowView(
    row: SongRow,
    thumbnails: ThumbnailLoader,
    onOpen: (Uri) -> Unit,
    onMarks: (SongRow) -> Unit,
    corners: RowCorners,
    container: Color = MaterialTheme.colorScheme.surfaceContainer,
    justDone: Set<Int>? = null,
) {
    val colors = MaterialTheme.colorScheme
    val marksLabel = stringResource(R.string.marks_title)
    val interaction = remember { MutableInteractionSource() }
    val press by pressProgress(interaction)
    val departure = rememberCoverDeparture(row.uri, corner = 14.dp)
    val surface by
        animateColorAsState(
            if (justDone != null) colors.primaryContainer else container,
            MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "surface",
        )
    val top = corners.top + PressCorner * press
    val bottom = corners.bottom + PressCorner * press
    Row(
        Modifier.padding(horizontal = 12.dp)
            .padding(bottom = 3.dp)
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = 1f - PRESS_SHRINK * press
                scaleY = 1f - PRESS_SHRINK * press
            }
            .clip(RoundedCornerShape(top, top, bottom, bottom))
            .background(surface)
            .semantics { this[Highlighted] = justDone != null }
            .clickable(interaction, LocalIndication.current, role = Role.Button) {
                departure.depart()
                onOpen(row.uri)
            }
            .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Thumbnail(row, thumbnails, departure, size = 52.dp, corner = 14.dp, icon = 22.dp)
        Column(Modifier.weight(1f)) {
            TitleWithMark(
                row,
                surface,
                markSize = 16.sp,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight(600),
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
                Strip(row.marks, height = 6.dp, filling = justDone.orEmpty())
                RowNote(row, Modifier.padding(top = 4.dp))
            }
        }
        if (row.suggestions > 0 && !row.countSuggestions) SuggestionSign(row.suggestions)
        StandingMark(row, justDone != null)
    }
}

/**
 * The mark of a [row] whose song meets the bar, or of one that only waits to be measured; else
 * nothing (SPEC-song-status 1 and 5).
 */
@Composable
private fun StandingMark(row: SongRow, justDone: Boolean) {
    if (row.meetsBar) DoneMark(stringResource(R.string.row_meets), morphIn = justDone)
    else if (row.awaitsMeasuring) MeasuringMark()
}

/**
 * The note below the strip, by [rowLine]: a lead and at most one tail that is never cut
 * (SPEC-standings 26). Both stand on one line when they fit. When they do not, the tail goes to a
 * line of its own and the lead is shown whole, on two lines at most; only a lead longer than that
 * is cut with an ellipsis. A song that meets the bar has its mark and no words for it: then only
 * the tail stands here, if there is one (SPEC-song-status 1).
 */
@Composable
private fun RowNote(row: SongRow, modifier: Modifier, size: TextUnit = 12.sp) {
    val colors = MaterialTheme.colorScheme
    val line = rowLine(row)
    val tail = line.tail?.text()
    if (line.lead == RowLead.Meets) {
        tail?.let { NoteText(it, modifier, size, colors.onSurfaceVariant, 400, cut = false) }
        return
    }
    LeadAndTail(
        modifier,
        size,
        lead = {
            when (val first = line.lead) {
                // The manual mode says it in words: the number of the lines the song's card will
                // have.
                is RowLead.Suggestions -> SuggestionsNote(first.count, Modifier, size)
                is RowLead.Lyrics -> {
                    val failed =
                        first.line is LyricsLine.NothingFound ||
                            first.line is LyricsLine.Failed ||
                            first.line is LyricsLine.OwnMisfit ||
                            first.line is LyricsLine.OwnCannot
                    NoteText(
                        first.line.rowText(),
                        Modifier,
                        size,
                        if (failed) colors.error else colors.onSurfaceVariant,
                        if (failed) 600 else 400,
                    )
                }
                RowLead.Meets -> Unit
                RowLead.NotMeasured ->
                    NoteText(
                        stringResource(R.string.row_not_measured),
                        Modifier,
                        size,
                        colors.onSurfaceVariant,
                        400,
                    )
                is RowLead.Missing -> {
                    val names = first.items.map { stringResource(it.nameRes) }
                    NoteText(
                        stringResource(R.string.row_missing, names.joinToString(", ")),
                        Modifier,
                        size,
                        colors.onSurfaceVariant,
                        400,
                    )
                }
                RowLead.LowQuality ->
                    NoteText(
                        stringResource(R.string.row_low_quality),
                        Modifier,
                        size,
                        colors.onSurfaceVariant,
                        400,
                    )
                RowLead.Damaged ->
                    NoteText(
                        stringResource(R.string.row_damaged),
                        Modifier,
                        size,
                        colors.onSurfaceVariant,
                        400,
                    )
            }
        },
        tail =
            tail?.let {
                { NoteText(it, Modifier, size, colors.onSurfaceVariant, 400, cut = false) }
            },
        dot = {
            // Only the picture of a join: the words of the tail stand for themselves.
            NoteText(
                "·",
                Modifier.clearAndSetSemantics { testTag = ROW_NOTE_DOT },
                size,
                colors.onSurfaceVariant,
                400,
                cut = false,
            )
        },
    )
}

/** The words of a row's tail, without the dot that joins it to the lead on one line. */
@Composable
internal fun RowTail.text(): String =
    when (this) {
        is RowTail.MoreMissing ->
            pluralStringResource(R.plurals.row_more_missing_tail, count, count)
        RowTail.LowQuality -> stringResource(R.string.row_low_quality_tail)
        RowTail.Damaged -> stringResource(R.string.row_damaged_tail)
        is RowTail.Declined -> pluralStringResource(R.plurals.row_declined_tail, count, count)
    }

/** The tag of the dot that joins a tail to its lead on one line; tests look for it. */
internal const val ROW_NOTE_DOT = "rowNoteDot"

/** The lead's longest stretch, in lines, before it is cut. */
private const val LEAD_LINES = 2

/**
 * [lead] and [tail] (null: none) on one line when they fit, else the lead whole above the tail (two
 * lines of lead at most), by the lead's width as it would stand on one line. The gap between them
 * is 4 dp; on one line both are centred on it. The small dot ([dot]) that joins them is part of the
 * one-line form only: a tail on a line of its own begins with its first word (review fix F19).
 */
@Composable
private fun LeadAndTail(
    modifier: Modifier,
    size: TextUnit,
    lead: @Composable () -> Unit,
    tail: (@Composable () -> Unit)?,
    dot: @Composable () -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val dotStyle = LocalTextStyle.current.copy(fontSize = size)
    SubcomposeLayout(modifier) { constraints ->
        val max = constraints.maxWidth
        val gap = 4.dp.roundToPx()
        val leadM = subcompose("lead", lead).first()
        val tailM = tail?.let { subcompose("tail", it).first() }
        if (tailM == null) {
            val leadP = leadM.measure(Constraints(maxWidth = max))
            return@SubcomposeLayout layout(leadP.width, leadP.height) { leadP.placeRelative(0, 0) }
        }
        val tailP = tailM.measure(Constraints(maxWidth = max))
        val dotWidth = measurer.measure("·", dotStyle).size.width
        val oneLine = leadM.maxIntrinsicWidth(Int.MAX_VALUE)
        if (oneLine + gap + dotWidth + gap + tailP.width <= max) {
            val dotP = subcompose("dot", dot).first().measure(Constraints(maxWidth = max))
            val leadP =
                leadM.measure(Constraints(maxWidth = max - 2 * gap - dotP.width - tailP.width))
            val height = maxOf(leadP.height, tailP.height, dotP.height)
            layout(leadP.width + gap + dotP.width + gap + tailP.width, height) {
                leadP.placeRelative(0, (height - leadP.height) / 2)
                dotP.placeRelative(leadP.width + gap, (height - dotP.height) / 2)
                tailP.placeRelative(
                    leadP.width + gap + dotP.width + gap,
                    (height - tailP.height) / 2,
                )
            }
        } else {
            val leadP = leadM.measure(Constraints(maxWidth = max))
            layout(maxOf(leadP.width, tailP.width), leadP.height + tailP.height) {
                leadP.placeRelative(0, 0)
                tailP.placeRelative(0, leadP.height)
            }
        }
    }
}

/**
 * One piece of the note's line: shown whole up to [LEAD_LINES] lines and then cut with an ellipsis
 * ([cut]), else never cut.
 */
@Composable
private fun NoteText(
    text: String,
    modifier: Modifier,
    size: TextUnit,
    color: Color,
    weight: Int,
    cut: Boolean = true,
) {
    Text(
        text,
        modifier,
        color = color,
        fontSize = size,
        lineHeight = size * NOTE_LINE,
        fontWeight = FontWeight(weight),
        maxLines = if (cut) LEAD_LINES else Int.MAX_VALUE,
        overflow = if (cut) TextOverflow.Ellipsis else TextOverflow.Clip,
    )
}

/** "<n> suggestions" with the small sign (drawing `release7/list-manual.html`). */
@Composable
private fun SuggestionsNote(suggestions: Int, modifier: Modifier, size: TextUnit) {
    val colour = MaterialTheme.colorScheme.tertiary
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_suggest),
            contentDescription = null,
            // The sign grows with the text it stands beside (a font at twice its size).
            Modifier.size(with(LocalDensity.current) { (size * SIGN_TO_TEXT).toDp() }),
            tint = colour,
        )
        Text(
            pluralStringResource(R.plurals.row_suggestions, suggestions, suggestions),
            color = colour,
            fontSize = size,
            lineHeight = size * NOTE_LINE,
            fontWeight = FontWeight(650),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val SIGN_TO_TEXT = 1.2f

/**
 * The small sign of the automatic mode (SPEC-suggestions 14): a song has a suggestion to look at,
 * and nothing is asked of the owner. A screen reader says how many.
 */
@Composable
private fun SuggestionSign(suggestions: Int) {
    Icon(
        painterResource(R.drawable.ic_suggest),
        contentDescription =
            pluralStringResource(R.plurals.row_suggestions, suggestions, suggestions),
        Modifier.size(20.dp),
        tint = MaterialTheme.colorScheme.tertiary,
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
    filling: Set<Int> = emptySet(),
) {
    val met = marks.count { it.state == MarkState.MET }
    val said =
        description
            ?: pluralStringResource(R.plurals.row_bar_description, marks.size, met, marks.size)
    // The segments in [filling] fill one after the other; the caller decides whether anything
    // may move (SPEC-expressive-look, 7).
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val fills = remember(filling) { filling.sorted().map { it to Animatable(0f) } }
    LaunchedEffect(fills) {
        fills.forEachIndexed { order, (_, fill) ->
            launch {
                delay(FILL_STEP_MS * order)
                fill.animateTo(1f, spec)
            }
        }
    }
    Row(
        modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = said
            this[StripFill] = fills.minOfOrNull { it.second.value.coerceIn(0f, 1f) } ?: 1f
        },
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        marks.forEachIndexed { index, mark ->
            val fill = fills.firstOrNull { it.first == index }?.second
            MarkSegment(mark.state, Modifier.weight(1f), height, fill)
        }
    }
}

/** The gap between the two halves of the segment of a declined item. */
private val DECLINED_GAP = 4.dp

/** The time between two segments that start to fill. */
private const val FILL_STEP_MS = 60L

/**
 * One mark of the bar as the strip draws it: a filled pill when met, a red outline when missing and
 * fillable, a dashed grey outline when missing and not fillable in this version, a thin grey line
 * when the quality is not measured yet. The sheet "What the marks mean" draws the same.
 */
@Composable
internal fun MarkSegment(
    state: MarkState,
    modifier: Modifier,
    height: Dp = 7.dp,
    fill: Animatable<Float, AnimationVector1D>? = null,
) {
    val colors = MaterialTheme.colorScheme
    val segment = modifier.height(height)
    val corner = height / 2 + 0.5.dp
    when (state) {
        MarkState.MET ->
            if (fill == null) {
                Box(segment.background(colors.primary, RoundedCornerShape(corner)))
            } else {
                // Filling: a faint track, and the colour growing from the start. Read while
                // drawing, so that a frame of the animation draws and does not compose.
                Box(
                    segment.drawBehind {
                        val radius = CornerRadius(size.height / 2)
                        drawRoundRect(colors.primary.copy(alpha = 0.25f), cornerRadius = radius)
                        drawRoundRect(
                            colors.primary,
                            size = Size(size.width * fill.value.coerceIn(0f, 1f), size.height),
                            cornerRadius = radius,
                        )
                    },
                )
            }
        MarkState.MISSING_FILLABLE ->
            Box(segment.border(2.dp, colors.error, RoundedCornerShape(corner)))
        MarkState.MISSING_NOT_FILLABLE,
        MarkState.LOW_QUALITY,
        MarkState.DAMAGED -> Box(segment.dashedOutline(colors.outline, 1.5.dp, corner))
        // A thin line where the others are pills: no verdict yet (SPEC-song-status 5).
        MarkState.NOT_MEASURED ->
            Box(segment, Alignment.Center) {
                Box(
                    Modifier.fillMaxWidth()
                        .height(maxOf(2.dp, height / 5))
                        .background(colors.outline, CircleShape),
                )
            }
        // Two short filled halves with a gap, in the outline colour: a form of its own, not only a
        // colour (docs/drawings/release8/declined-mark.html).
        MarkState.DECLINED ->
            Row(segment, horizontalArrangement = Arrangement.spacedBy(DECLINED_GAP)) {
                repeat(2) {
                    Box(
                        Modifier.weight(1f)
                            .fillMaxHeight()
                            .background(colors.outline, RoundedCornerShape(corner)),
                    )
                }
            }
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

private const val NOTE_LINE = 1.35f

/** The small cover called [name], as far as it could be read. */
private class ReadThumbnail(val name: String?, val image: ImageBitmap?)

/**
 * A song's cover from the cache, else the note symbol in a dashed outline; a cover the owner has
 * just chosen at once, while it is written (SPEC-cover 13). It is where the cover's flight into the
 * song view starts ([departure]).
 */
@Composable
private fun Thumbnail(
    row: SongRow,
    loader: ThumbnailLoader,
    departure: CoverDeparture,
    size: Dp,
    corner: Dp,
    icon: Dp,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(corner)
    val name = row.thumbnail
    val read by
        produceState(ReadThumbnail(null, null), name) {
            value = ReadThumbnail(name, name?.let { loader.load(it) })
        }
    val covers by OwnersWrites.covers.collectAsState()
    val latest = covers[row.uri]
    val chosen = latest?.takeIf { it.goesBefore(name, loaded = read.name == name) }
    if (latest != null && chosen == null) {
        LaunchedEffect(latest) { OwnersWrites.letCoverGo(row.uri, latest.picture) }
    }
    if (name == null && chosen == null) {
        Box(
            Modifier.coverStart(departure, null)
                .size(size)
                .dashedOutline(colors.outline, 1.5.dp, corner),
            Alignment.Center,
        ) {
            NoteIcon(colors.onSurfaceVariant, icon)
        }
        return
    }
    val image = chosen?.picture ?: read.image
    Box(
        Modifier.coverStart(departure, image)
            .size(size)
            .clip(shape)
            .background(colors.surfaceContainerHigh),
        Alignment.Center,
    ) {
        image?.let {
            Image(
                it,
                contentDescription = null,
                Modifier.size(size),
                contentScale = ContentScale.Crop,
            )
        } ?: NoteIcon(colors.onSurfaceVariant, icon)
    }
}

@Composable
private fun NoteIcon(tint: Color, size: Dp) {
    Icon(
        painterResource(R.drawable.ic_setup_music),
        contentDescription = null,
        Modifier.size(size),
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
