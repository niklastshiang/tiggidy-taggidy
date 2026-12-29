package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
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
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.label
import ng.tshia.tiggidytaggidy.shell.owner.Accepted
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape
import ng.tshia.tiggidytaggidy.shell.theme.LocalTiggidyColors

/** The test tag of the card's "Accept" and "Decline all". */
const val SUGGESTIONS_CARD = "suggestions-card"
const val SUGGESTIONS_ACCEPT = "suggestions-accept"
const val SUGGESTIONS_DECLINE_ALL = "suggestions-decline-all"

/** The small sign beside the card's title in the automatic mode (SPEC-suggestions 14). */
const val SUGGESTIONS_SIGN = "suggestions-sign"

/**
 * The card "Suggestions" (SPEC-suggestions 8; drawing `release7/song-manual.html`): a line per
 * item, "before → after", where it comes from and a tick; "Decline all" and "Accept"; and, after a
 * tap, what became of it ([SuggestionCard.note]). [fileCover] is the cover the file has now, the
 * "before" of a cover line; [undoOffered] says the view offers "Take back change" below.
 */
@Composable
internal fun SuggestionsCard(
    card: SuggestionCard,
    fileCover: ImageBitmap?,
    undoOffered: Boolean,
    onTick: (SuggestionItem, Boolean) -> Unit,
    onAccept: () -> Unit,
    onDeclineAll: () -> Unit,
    onAllow: () -> Unit,
    quietSign: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 20.dp)
            .testTag(SUGGESTIONS_CARD)
            .fillMaxWidth()
            .background(colors.surfaceContainer, RoundedCornerShape(32.dp))
            .padding(start = 12.dp, end = 12.dp, top = 18.dp, bottom = 14.dp),
    ) {
        Column(Modifier.padding(horizontal = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.song_sugg_title),
                    Modifier.semantics { heading() },
                    color = colors.primary,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight(760),
                )
                // The quiet mode's small sign (SPEC-suggestions 14), the row's own.
                if (quietSign && card.lines.isNotEmpty()) {
                    Icon(
                        painterResource(R.drawable.ic_suggest),
                        contentDescription =
                            pluralStringResource(
                                R.plurals.row_suggestions,
                                card.lines.size,
                                card.lines.size,
                            ),
                        Modifier.size(22.dp).testTag(SUGGESTIONS_SIGN),
                        tint = colors.tertiary,
                    )
                }
            }
            if (card.lines.isNotEmpty()) {
                Text(
                    if (card.tickedCount == 0) stringResource(R.string.song_sugg_nothing_ticked)
                    else
                        pluralStringResource(
                            R.plurals.song_sugg_ticked,
                            card.tickedCount,
                            card.tickedCount,
                            card.lines.size,
                        ),
                    Modifier.padding(top = 4.dp, bottom = 12.dp),
                    color = colors.onSurfaceVariant,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
            }
        }
        card.note?.let { Note(it, undoOffered, onAllow) }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            card.lines.forEachIndexed { index, line ->
                SuggestionRow(
                    line,
                    card,
                    fileCover,
                    segmentedShape(index, card.lines.size, outer = 20.dp),
                    onTick,
                )
            }
        }
        if (card.lines.isNotEmpty()) {
            // At a large font the two buttons stand one above the other: a word is never broken.
            val stacked = LocalDensity.current.fontScale > 1.3f
            if (stacked) {
                Column(
                    Modifier.fillMaxWidth().padding(top = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val acceptWidth = Modifier.fillMaxWidth()
                    val buttonWidth = Modifier.fillMaxWidth()
                    Button(
                        onAccept,
                        acceptWidth.heightIn(min = 56.dp).testTag(SUGGESTIONS_ACCEPT),
                        enabled = card.canAccept,
                        shape = RoundedCornerShape(28.dp),
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary,
                            ),
                    ) {
                        Text(
                            stringResource(
                                if (card.working) R.string.song_sugg_working
                                else R.string.song_sugg_accept,
                            ),
                            fontSize = 17.sp,
                            fontWeight = FontWeight(650),
                        )
                    }

                    TextButton(
                        onDeclineAll,
                        buttonWidth.heightIn(min = 56.dp).testTag(SUGGESTIONS_DECLINE_ALL),
                        enabled = !card.working,
                        shape = RoundedCornerShape(28.dp),
                    ) {
                        Text(
                            stringResource(R.string.song_sugg_decline_all),
                            fontSize = 16.sp,
                            fontWeight = FontWeight(650),
                        )
                    }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(top = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val acceptWidth = Modifier.weight(1f)
                    val buttonWidth = Modifier
                    TextButton(
                        onDeclineAll,
                        buttonWidth.heightIn(min = 56.dp).testTag(SUGGESTIONS_DECLINE_ALL),
                        enabled = !card.working,
                        shape = RoundedCornerShape(28.dp),
                    ) {
                        Text(
                            stringResource(R.string.song_sugg_decline_all),
                            fontSize = 16.sp,
                            fontWeight = FontWeight(650),
                        )
                    }

                    Button(
                        onAccept,
                        acceptWidth.heightIn(min = 56.dp).testTag(SUGGESTIONS_ACCEPT),
                        enabled = card.canAccept,
                        shape = RoundedCornerShape(28.dp),
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary,
                            ),
                    ) {
                        Text(
                            stringResource(
                                if (card.working) R.string.song_sugg_working
                                else R.string.song_sugg_accept,
                            ),
                            fontSize = 17.sp,
                            fontWeight = FontWeight(650),
                        )
                    }
                }
            }
            Text(
                stringResource(R.string.song_sugg_foot) +
                    if (card.ownChanges) " " + stringResource(R.string.song_sugg_foot_own) else "",
                Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp),
                color = colors.onSurfaceVariant,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
    }
}

/** What became of the last tap, in a sentence; read out when it appears. */
@Composable
private fun Note(result: Accepted, undoOffered: Boolean, onAllow: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.padding(bottom = 12.dp)
            .fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            result.text(undoOffered),
            color = colors.onSurface,
            fontSize = 15.sp,
            lineHeight = 21.sp,
        )
        if (result == Accepted.Refused) {
            Button(onAllow, Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.song_sugg_allow), fontWeight = FontWeight(650))
            }
        }
    }
}

/** The sentence for what became of a tap on "Accept" or "Decline all". */
@Composable
internal fun Accepted.text(undoOffered: Boolean): String {
    val undo = if (undoOffered) stringResource(R.string.song_sugg_undo_offered) else null
    val sentences =
        when (this) {
            is Accepted.Written ->
                listOf(
                    stringResource(R.string.song_sugg_done),
                    stringResource(R.string.song_sugg_done_own).takeIf { own.isNotEmpty() },
                    stringResource(R.string.song_sugg_done_declined).takeIf {
                        declined.isNotEmpty()
                    },
                    stringResource(R.string.song_sugg_done_waiting).takeIf { waiting.isNotEmpty() },
                    undo,
                )
            is Accepted.LrcOnly ->
                listOf(
                    stringResource(R.string.song_sugg_lrc_only),
                    stringResource(R.string.song_sugg_lrc_only_own).takeIf {
                        ownNotWritten.isNotEmpty()
                    },
                    undo,
                )
            is Accepted.AllDeclined ->
                listOf(
                    stringResource(R.string.song_sugg_declined),
                    stringResource(R.string.song_sugg_declined_waiting).takeIf {
                        waiting.isNotEmpty()
                    },
                )
            else -> listOf(stringResource(noteOf(this)))
        }
    return sentences.filterNotNull().joinToString(" ")
}

/** The one sentence of a result that has no parts. */
private fun noteOf(result: Accepted): Int =
    when (result) {
        Accepted.CardChanged -> R.string.song_sugg_card_changed
        Accepted.Behind -> R.string.song_sugg_behind
        Accepted.Changed -> R.string.song_sugg_changed
        Accepted.Gone -> R.string.song_sugg_gone
        Accepted.Refused -> R.string.song_sugg_refused
        Accepted.Busy -> R.string.song_sugg_busy
        Accepted.NoRoom -> R.string.song_sugg_no_room
        Accepted.Failed -> R.string.song_sugg_failed
        Accepted.Unclear -> R.string.song_sugg_unclear
        Accepted.NothingWaiting -> R.string.song_sugg_nothing_waiting
        Accepted.NothingTicked -> R.string.song_sugg_none_ticked
        Accepted.OwnersPictureMissing -> R.string.song_sugg_picture_missing
        Accepted.Unsupported -> R.string.song_sugg_unsupported
        is Accepted.Written,
        is Accepted.LrcOnly,
        is Accepted.AllDeclined -> error("has parts of its own")
    }

/** One line: the tick, what it is about, "before → after", where it comes from. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionRow(
    line: SuggestionLine,
    card: SuggestionCard,
    fileCover: ImageBitmap?,
    shape: androidx.compose.ui.graphics.Shape,
    onTick: (SuggestionItem, Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val own = LocalTiggidyColors.current
    val overridden = line.item in card.overridden
    val ticked = card.isTicked(line)
    val label = line.label()
    val before = line.before.words(line.item)
    val after = line.after.words(line.item)
    val now = stringResource(R.string.song_sugg_now, before)
    val suggested = stringResource(R.string.song_sugg_suggested, after)
    Row(
        Modifier.fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .toggleable(
                value = ticked,
                enabled = !overridden && !card.working,
                role = Role.Checkbox,
                onValueChange = { onTick(line.item, it) },
            )
            .padding(start = 6.dp, end = 14.dp, top = 8.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(48.dp), Alignment.Center) {
            val frame = if (ticked) colors.primary else colors.outline
            Box(
                Modifier.size(24.dp)
                    .then(
                        if (ticked) Modifier.background(colors.primary, RoundedCornerShape(7.dp))
                        else Modifier.border(2.5.dp, frame, RoundedCornerShape(7.dp)),
                    ),
                Alignment.Center,
            ) {
                if (ticked) {
                    Icon(
                        painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        Modifier.size(18.dp),
                        tint = colors.onPrimary,
                    )
                }
            }
        }
        Column(Modifier.weight(1f).padding(top = 6.dp)) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label,
                    color = colors.onSurfaceVariant,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight(650),
                )
                if (line.kind == SuggestionKind.DIFFERS) {
                    Text(
                        stringResource(R.string.song_sugg_differs),
                        Modifier.background(own.gapContainer, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        color = own.onGapContainer,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight(700),
                    )
                } else {
                    Text(
                        "· " +
                            stringResource(
                                if (line.kind == SuggestionKind.FILLS) R.string.song_sugg_fills
                                else R.string.song_sugg_mends,
                            ),
                        color = colors.onSurfaceVariant,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight(650),
                    )
                }
            }
            val dim = if (overridden) 0.5f else 1f
            if (line.item == SuggestionItem.COVER) {
                Covers(line, fileCover, dim)
            } else {
                ChangeLine(line, dim, now, suggested)
            }
            if (line.after is Said.Lyrics) ReadLyrics(line.after)
            if (overridden) {
                Text(
                    stringResource(R.string.song_sugg_own),
                    Modifier.padding(top = 4.dp),
                    color = colors.primary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight(650),
                )
            }
            line.sourceText()?.let { source ->
                val said = stringResource(R.string.song_sugg_source, source)
                Row(
                    Modifier.padding(top = 3.dp).clearAndSetSemantics { contentDescription = said },
                    verticalAlignment = Alignment.Top,
                ) {
                    // A note for what the app did or heard itself, a globe for a web service;
                    // decorative: the words say it.
                    Box(
                        Modifier.padding(end = 5.dp)
                            .height(with(LocalDensity.current) { 18.sp.toDp() }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(
                                if (line.source.fromTheWeb()) R.drawable.ic_genre_musicbrainz
                                else R.drawable.ic_source_note,
                            ),
                            contentDescription = null,
                            Modifier.size(with(LocalDensity.current) { 14.sp.toDp() }),
                            tint = colors.onSurfaceVariant,
                        )
                    }
                    Text(
                        source,
                        color = colors.onSurfaceVariant,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                }
            }
        }
    }
}

/** "before → after": the old one struck through, the new one bold; long names wrap. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChangeLine(line: SuggestionLine, dim: Float, now: String, suggested: String) {
    val colors = MaterialTheme.colorScheme
    val ink = colors.onSurface.copy(alpha = dim)
    val soft = colors.onSurfaceVariant.copy(alpha = dim)
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 3.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
        itemVerticalAlignment = Alignment.Top,
    ) {
        SideText(
            line.before,
            line.item,
            Modifier.padding(end = 6.dp).clearAndSetSemantics { contentDescription = now },
            soft,
            struck = line.before !is Said.Empty,
        )
        Row(
            Modifier.clearAndSetSemantics { contentDescription = suggested },
            verticalAlignment = Alignment.Top,
        ) {
            // The arrow stands beside the first line of the new value, not in the middle of it.
            Box(
                Modifier.padding(end = 6.dp).height(with(LocalDensity.current) { 24.sp.toDp() }),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_line_changes),
                    contentDescription = null,
                    Modifier.size(with(LocalDensity.current) { 17.sp.toDp() }),
                    tint = ink,
                )
            }
            SideText(line.after, line.item, Modifier, ink, bold = true)
        }
    }
}

@Composable
private fun SideText(
    said: Said,
    item: SuggestionItem,
    modifier: Modifier,
    color: Color,
    struck: Boolean = false,
    bold: Boolean = false,
) {
    val empty = said is Said.Empty
    Text(
        said.words(item),
        modifier,
        color = color,
        fontSize = if (bold) 17.sp else 15.sp,
        lineHeight = if (bold) 24.sp else 21.sp,
        fontWeight = if (bold) FontWeight(650) else FontWeight.Normal,
        fontStyle = if (empty) FontStyle.Italic else FontStyle.Normal,
        textDecoration = if (struck) TextDecoration.LineThrough else TextDecoration.None,
    )
}

/** A cover line: the cover the file has and the one suggested, two pictures with their sizes. */
@Composable
private fun Covers(line: SuggestionLine, fileCover: ImageBitmap?, dim: Float) {
    val colors = MaterialTheme.colorScheme
    val before = line.before as? Said.Cover
    val after = line.after as? Said.Cover
    val now = stringResource(R.string.song_sugg_cover_now)
    val new = stringResource(R.string.song_sugg_cover_new)
    val none = stringResource(R.string.song_sugg_no_cover)
    // At a large font the size captions no longer fit side by side (they do not break at a space):
    // the two pictures then stand one under the other, the arrow pointing down between them.
    val stacked = LocalDensity.current.fontScale > 1.3f
    val before0: @Composable () -> Unit = {
        if (line.before is Said.Empty) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(56.dp)
                        .background(colors.surfaceContainerHigh, RoundedCornerShape(14.dp))
                        .semantics { contentDescription = "$now: $none" },
                )
                Text(
                    stringResource(R.string.song_sugg_no_cover),
                    color = colors.onSurfaceVariant,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontStyle = FontStyle.Italic,
                )
            }
        } else {
            Picture(
                Modifier,
                fileCover,
                before?.size,
                now,
                colors.onSurfaceVariant,
                dim,
                framed = false,
            )
        }
    }
    val after0: @Composable () -> Unit = {
        Picture(Modifier, after?.picture, after?.size, new, colors.onSurface, dim, framed = true)
    }
    if (stacked) {
        Column(
            Modifier.padding(top = 6.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            before0()
            Icon(
                painterResource(R.drawable.ic_line_changes),
                contentDescription = null,
                Modifier.size(18.dp).rotate(90f),
                tint = colors.onSurface.copy(alpha = dim),
            )
            after0()
        }
    } else {
        Row(
            Modifier.padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            before0()
            Icon(
                painterResource(R.drawable.ic_line_changes),
                contentDescription = null,
                Modifier.padding(top = 19.dp).size(18.dp),
                tint = colors.onSurface.copy(alpha = dim),
            )
            after0()
        }
    }
}

@Composable
private fun Picture(
    modifier: Modifier,
    picture: ImageBitmap?,
    size: CoverSize?,
    description: String,
    caption: Color,
    dim: Float,
    framed: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val sizeText = size?.let { stringResource(R.string.song_sugg_px, it.width, it.height) }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        val shape = RoundedCornerShape(14.dp)
        Box(
            Modifier.size(56.dp)
                .clip(shape)
                .background(colors.surfaceContainerHigh)
                .then(if (framed) Modifier.border(2.dp, colors.primary, shape) else Modifier)
                .semantics {
                    contentDescription = listOfNotNull(description, sizeText).joinToString(", ")
                },
        ) {
            picture?.let {
                Image(
                    it,
                    contentDescription = null,
                    Modifier.size(56.dp),
                    contentScale = ContentScale.Crop,
                    alpha = dim,
                )
            }
        }
        sizeText?.let {
            Text(
                it,
                Modifier.semantics { hideFromAccessibility() },
                color = caption,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

/** The lyrics as their number of lines, with a button to read them in a dialog. */
@Composable
private fun ReadLyrics(lyrics: Said.Lyrics) {
    val colors = MaterialTheme.colorScheme
    var reading by rememberSaveable { mutableStateOf(false) }
    val read = pluralStringResource(R.plurals.song_sugg_read, lyrics.lines.size, lyrics.lines.size)
    Button(
        { reading = true },
        Modifier.padding(top = 6.dp).heightIn(min = 48.dp),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = colors.secondaryContainer,
                contentColor = colors.onSecondaryContainer,
            ),
        contentPadding =
            androidx.compose.foundation.layout.PaddingValues(start = 18.dp, end = 14.dp),
    ) {
        Text(read, fontSize = 15.sp, fontWeight = FontWeight(650))
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            Modifier.padding(start = 4.dp).size(18.dp),
        )
    }
    if (reading) {
        AlertDialog(
            onDismissRequest = { reading = false },
            title = { Text(stringResource(R.string.song_sugg_lyrics_title)) },
            text = {
                LazyColumn(Modifier.fillMaxWidth()) {
                    itemsIndexed(lyrics.lines) { _, text ->
                        Text(
                            text.ifBlank { " " },
                            Modifier.padding(vertical = 3.dp),
                            fontSize = 16.sp,
                            lineHeight = 22.sp,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton({ reading = false }, Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.song_sugg_lyrics_close))
                }
            },
        )
    }
}

/** What the line is about, in words: "Title", "Genre", "Title and artist". */
@Composable
private fun SuggestionLine.label(): String =
    when (item) {
        SuggestionItem.NAME ->
            when (parts) {
                NameParts.ARTIST -> BarItem.ARTIST.label()
                NameParts.BOTH -> stringResource(R.string.song_sugg_item_title_and_artist)
                else -> BarItem.TITLE.label()
            }
        SuggestionItem.ALBUM -> BarItem.ALBUM.label()
        SuggestionItem.YEAR -> BarItem.YEAR.label()
        SuggestionItem.TRACK -> BarItem.TRACK_NUMBER.label()
        SuggestionItem.COVER -> BarItem.COVER.label()
        SuggestionItem.LYRICS -> stringResource(R.string.song_sugg_item_lyrics)
        SuggestionItem.GENRE -> stringResource(R.string.song_tag_genre)
        SuggestionItem.MOOD -> BarItem.MOOD.label()
        SuggestionItem.BPM -> BarItem.BPM.label()
        SuggestionItem.ALBUM_ARTIST -> BarItem.ALBUM_ARTIST.label()
        SuggestionItem.DISC -> BarItem.DISC_NUMBER.label()
        SuggestionItem.LOUDNESS -> BarItem.LOUDNESS.label()
    }

/** A side of a line as text: its value, or the word for "nothing" fitting the item. */
@Composable
private fun Said.words(item: SuggestionItem): String =
    when (this) {
        Said.Empty ->
            stringResource(
                when (item) {
                    SuggestionItem.LYRICS -> R.string.song_sugg_no_lyrics
                    SuggestionItem.COVER -> R.string.song_sugg_no_cover
                    else -> R.string.song_sugg_empty
                },
            )
        is Said.Words -> text
        is Said.Cover ->
            size?.let { stringResource(R.string.song_sugg_px, it.width, it.height) }.orEmpty()
        is Said.Lyrics ->
            stringResource(
                when (kind) {
                    LyricsStatus.SYNCED -> R.string.song_sugg_lyrics_synced
                    LyricsStatus.INSTRUMENTAL -> R.string.song_sugg_lyrics_instrumental
                    LyricsStatus.PLAIN -> R.string.song_sugg_lyrics_plain
                    LyricsStatus.NONE -> R.string.song_sugg_no_lyrics
                },
            )
    }

private fun LineSource?.fromTheWeb() =
    this == LineSource.LRCLIB || this == LineSource.MUSICBRAINZ || this == LineSource.COVER_ARCHIVE

/** Where the line comes from, in plain words; null when the row says nothing of it. */
@Composable
private fun SuggestionLine.sourceText(): String? {
    val name =
        when (source) {
            LineSource.LRCLIB -> stringResource(R.string.song_sugg_source_lrclib)
            LineSource.MUSICBRAINZ ->
                if (album != null && kind == SuggestionKind.DIFFERS)
                    stringResource(R.string.song_sugg_source_musicbrainz_album, album)
                else stringResource(R.string.song_sugg_source_musicbrainz)
            LineSource.COVER_ARCHIVE -> stringResource(R.string.song_sugg_source_cover_archive)
            LineSource.OWN_COVER -> stringResource(R.string.song_sugg_source_own_cover)
            LineSource.ALBUM_COVER -> stringResource(R.string.song_sugg_source_album_cover)
            LineSource.MEASURED -> stringResource(R.string.song_sugg_source_measured)
            LineSource.HEARD -> stringResource(R.string.song_sugg_source_heard)
            LineSource.ALIGNED -> stringResource(R.string.song_sugg_source_aligned)
            LineSource.CLEANING -> stringResource(R.string.song_sugg_source_cleaning)
            LineSource.INSTRUMENTAL -> stringResource(R.string.song_sugg_source_instrumental)
            null -> return null
        }
    val why =
        when (reason) {
            NameReason.SWAPPED -> stringResource(R.string.song_sugg_reason_swapped)
            NameReason.MISSPELT -> stringResource(R.string.song_sugg_reason_misspelt)
            NameReason.HEARD -> return stringResource(R.string.song_sugg_reason_heard)
            null -> return name
        }
    return stringResource(R.string.song_sugg_source_reason, name, why)
}
