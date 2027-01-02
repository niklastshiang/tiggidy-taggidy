package ng.tshia.tiggidytaggidy.shell.duplicates

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.KeptPair
import ng.tshia.tiggidytaggidy.shell.list.ThumbnailLoader
import ng.tshia.tiggidytaggidy.shell.log.SmallCover
import ng.tshia.tiggidytaggidy.shell.parts.AppButton
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.NameAndLine
import ng.tshia.tiggidytaggidy.shell.parts.ScreenTop
import ng.tshia.tiggidytaggidy.shell.parts.Section
import ng.tshia.tiggidytaggidy.shell.parts.TextAndButton
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape
import ng.tshia.tiggidytaggidy.shell.settings.PageTitleSteps
import ng.tshia.tiggidytaggidy.shell.song.label

/** The tag of the page's list, for tests. */
const val DUPLICATES_TAG = "duplicates"

/** "3 songs are there twice", above the suggestions; a tap opens the page (SPEC-duplicates 12). */
@Composable
internal fun DuplicatesCard(offer: DuplicatesOffer, thumbnails: ThumbnailLoader) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(32.dp))
            .background(colors.primaryContainer)
            .clickable(role = Role.Button, onClick = offer.onOpen)
            .padding(horizontal = 14.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CoverPair(offer.covers, thumbnails)
        Column(Modifier.weight(1f)) {
            Text(
                pluralStringResource(R.plurals.duplicates_card, offer.songs, offer.songs),
                color = colors.onPrimaryContainer,
                fontSize = 18.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight(680),
            )
            Text(
                stringResource(R.string.duplicates_card_text),
                color = colors.onPrimaryContainer,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        }
        Chevron()
    }
}

/**
 * The songs that are there twice (SPEC-duplicates 13; `docs/drawings/release12/`): a tap on one
 * opens its files ([onOpen]); [onAskAgain] takes back that the owner keeps two of them.
 */
@Composable
fun DuplicatesPage(
    state: DuplicatesState,
    thumbnails: ThumbnailLoader,
    onBack: () -> Unit,
    onOpen: (Uri) -> Unit,
    onAskAgain: (KeptPair) -> Unit,
) {
    var unfolded by rememberSaveable { mutableStateOf(false) }
    val (albums, twice) = state.sets.partition { it.otherAlbums }
    LazyColumn(
        Modifier.fillMaxSize().testTag(DUPLICATES_TAG),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        item {
            ScreenTop(stringResource(R.string.duplicates_title), onBack, PageTitleSteps)
            Hint(R.string.duplicates_what)
            if (state.sets.isEmpty()) Hint(R.string.duplicates_none)
        }
        if (twice.isNotEmpty()) {
            section(R.string.duplicates_twice)
            sets(twice, thumbnails, onOpen)
        }
        if (albums.isNotEmpty()) {
            section(R.string.duplicates_albums)
            sets(albums, thumbnails, onOpen)
            item { Hint(R.string.duplicates_albums_hint) }
        }
        if (state.kept.isNotEmpty()) {
            section(R.string.duplicates_kept)
            val rows = if (unfolded) state.kept else emptyList()
            item {
                val shape = segmentedShape(0, rows.size + 1)
                KeptHead(state.kept.size, unfolded, shape) { unfolded = !unfolded }
            }
            itemsIndexed(rows, { _, kept -> "${kept.pair.a} ${kept.pair.b}" }) { index, kept ->
                KeptRow(kept, segmentedShape(index + 1, rows.size + 1)) { onAskAgain(kept.pair) }
            }
        }
    }
}

private fun LazyListScope.section(@StringRes title: Int) {
    item { Section(title, Modifier.padding(top = 18.dp, bottom = 8.dp)) }
}

private fun LazyListScope.sets(
    sets: List<DuplicateSet>,
    thumbnails: ThumbnailLoader,
    onOpen: (Uri) -> Unit,
) {
    itemsIndexed(sets, { _, set -> set.files.first().uri.toString() }) { index, set ->
        SetRow(set, thumbnails, segmentedShape(index, sets.size)) { onOpen(set.files.first().uri) }
    }
}

@Composable
private fun SetRow(
    set: DuplicateSet,
    thumbnails: ThumbnailLoader,
    shape: Shape,
    onOpen: () -> Unit,
) {
    val first = set.files.first()
    Surfaced(shape, Modifier.clickable(role = Role.Button, onClick = onOpen)) {
        CoverPair(set.files.map { it.song.thumbnail }, thumbnails)
        Column(Modifier.weight(1f)) {
            NameAndLine(
                first.title,
                first.song.artist?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.row_unknown_artist),
            )
            Small(set.line())
            if (!set.soundCompared) Small(stringResource(R.string.duplicates_by_name))
        }
        Chevron()
    }
}

/** What tells the files apart at a glance: their albums, their formats, or how many there are. */
@Composable
private fun DuplicateSet.line(): String {
    if (otherAlbums) {
        val albums = files.mapNotNull { it.song.album?.takeIf(String::isNotBlank) }.distinct()
        return listed(albums)
    }
    val formats = files.map { it.song.file.codec.label() }
    val one = formats.distinct().singleOrNull() ?: return listed(formats.distinct())
    return stringResource(R.string.duplicates_same_format, files.size, one)
}

/** "FLAC", "FLAC and MP3", "FLAC, AAC and MP3". */
@Composable
private fun listed(names: List<String>): String =
    if (names.size < 2) names.joinToString()
    else
        stringResource(
            R.string.leave_out_both,
            names.dropLast(1).joinToString(", "),
            names.last(),
        )

/** How many pairs the owner keeps; a tap shows or hides them. */
@Composable
private fun KeptHead(pairs: Int, unfolded: Boolean, shape: Shape, onToggle: () -> Unit) {
    val spoken =
        stringResource(if (unfolded) R.string.duplicates_hide else R.string.duplicates_show)
    Surfaced(
        shape,
        Modifier.clickable(onClickLabel = spoken, role = Role.Button, onClick = onToggle),
    ) {
        NameAndLine(
            pluralStringResource(R.plurals.duplicates_pairs, pairs, pairs),
            stringResource(R.string.duplicates_kept_line),
            Modifier.weight(1f),
        )
        Icon(
            painterResource(R.drawable.ic_chevron_down),
            contentDescription = null,
            Modifier.size(20.dp).rotate(if (unfolded) TURNED_UP else 0f),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun KeptRow(kept: KeptSongs, shape: Shape, onAskAgain: () -> Unit) {
    val title = kept.a.title?.takeIf { it.isNotBlank() } ?: kept.a.displayName
    Surfaced(shape) {
        val formats = listed(listOf(kept.a.file.codec.label(), kept.b.file.codec.label()))
        val spoken = stringResource(R.string.duplicates_ask_again_song, title)
        TextAndButton(title, formats) {
            AppButton(
                stringResource(R.string.duplicates_ask_again),
                onAskAgain,
                ButtonWeight.LEVEL,
                Modifier.semantics { contentDescription = spoken },
            )
        }
    }
}

/** One row of a group on its own surface; [modifier] is what a tap on it does. */
@Composable
private fun Surfaced(
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .then(modifier)
            .heightIn(min = 66.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/**
 * Two covers, one behind the other: as wide as the one cover of a song's row, so that the texts of
 * both begin at one line, and both at the middle of the height.
 */
@Composable
private fun CoverPair(names: List<String?>, thumbnails: ThumbnailLoader) {
    val ground = MaterialTheme.colorScheme.surface
    Box(Modifier.size(52.dp), Alignment.CenterStart) {
        SmallCover(names.getOrNull(1), thumbnails, size = 38.dp)
        SmallCover(
            names.firstOrNull(),
            thumbnails,
            Modifier.align(Alignment.CenterEnd).border(2.dp, ground, RoundedCornerShape(14.dp)),
            size = 46.dp,
        )
    }
}

@Composable
private fun Chevron() {
    Icon(
        painterResource(R.drawable.ic_chevron_right),
        contentDescription = null,
        Modifier.size(20.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Small(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )
}

/** A line of text on a page of the duplicates. */
@Composable
internal fun Hint(@StringRes text: Int, modifier: Modifier = Modifier) {
    Text(
        stringResource(text),
        modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
}

private const val TURNED_UP = 180f
