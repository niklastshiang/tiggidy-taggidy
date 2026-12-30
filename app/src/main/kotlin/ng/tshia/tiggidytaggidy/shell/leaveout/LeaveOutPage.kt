package ng.tshia.tiggidytaggidy.shell.leaveout

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.LeftOutSong
import ng.tshia.tiggidytaggidy.shell.ComesToFrontEffect
import ng.tshia.tiggidytaggidy.shell.parts.NameAndLine
import ng.tshia.tiggidytaggidy.shell.parts.Section
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape
import ng.tshia.tiggidytaggidy.shell.settings.HeadRoom
import ng.tshia.tiggidytaggidy.shell.settings.HeadedPage
import ng.tshia.tiggidytaggidy.shell.settings.SettingsPlace
import ng.tshia.tiggidytaggidy.shell.settings.leaveOutDrawing
import ng.tshia.tiggidytaggidy.shell.settings.rememberBeats
import ng.tshia.tiggidytaggidy.shell.settings.rememberHeadFold
import ng.tshia.tiggidytaggidy.shell.settings.rememberSeen

/** The page "Leave out" on [controller], read again each time it comes to the front. */
@Composable
fun LeaveOutRoute(
    controller: LeaveOutController,
    onBack: () -> Unit,
    onTop: Boolean,
    modifier: Modifier = Modifier,
) {
    ComesToFrontEffect(onTop) { controller.reload() }
    val state by controller.state.collectAsState()
    state?.let {
        LeaveOutPage(
            it,
            onBack,
            onFolder = controller::setFolder,
            onOpen = controller::toggle,
            onBringBack = controller::bringBack,
            modifier,
            onTop,
        )
    }
}

/** The tag of the page's list, for tests. */
const val LEAVE_OUT_TAG = "leave-out"

/**
 * The page of the tile "Leave out" (SPEC-leave-out 9 to 11; `docs/drawings/release9/`): the folders
 * with a switch each ([onFolder]), those with folders in them to open ([onOpen]), and the songs
 * left out by themselves with their way back ([onBringBack]).
 */
@Composable
fun LeaveOutPage(
    state: LeaveOutState,
    onBack: () -> Unit,
    onFolder: (String, Boolean) -> Unit,
    onOpen: (String) -> Unit,
    onBringBack: (Uri) -> Unit,
    modifier: Modifier = Modifier,
    onTop: Boolean = true,
) {
    val seen = rememberSeen(rememberBeats(onTop))
    val list = rememberLazyListState()
    // The first item is higher than what the head folds away.
    val fold = rememberHeadFold {
        if (list.firstVisibleItemIndex > 0) Int.MAX_VALUE else list.firstVisibleItemScrollOffset
    }
    val some = state.songs.isNotEmpty() || state.folders.any { row -> row.out }
    val drawing = leaveOutDrawing(some, seen.beat)
    HeadedPage(SettingsPlace.LEAVE_OUT, onBack, drawing, seen, list, fold, modifier) {
        LazyColumn(
            Modifier.fillMaxSize().testTag(LEAVE_OUT_TAG),
            list,
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            item {
                HeadRoom(fold)
                Note(stringResource(R.string.leave_out_what))
                if (state.failed) Note(stringResource(R.string.leave_out_failed), loud = true)
                Section(
                    R.string.leave_out_folders_title,
                    Modifier.padding(top = 18.dp, bottom = 8.dp),
                )
                if (state.unreadable)
                    Note(stringResource(R.string.leave_out_unreadable), loud = true)
            }
            itemsIndexed(state.folders, { _, row -> row.path }) { index, row ->
                Folder(row, segmentedShape(index, state.folders.size), onFolder, onOpen)
            }
            item {
                Section(
                    R.string.leave_out_songs_title,
                    Modifier.padding(top = 24.dp, bottom = 8.dp),
                )
            }
            itemsIndexed(state.songs, { _, song -> song.uri.toString() }) { index, song ->
                LeftOutRow(song, segmentedShape(index, state.songs.size)) { onBringBack(song.uri) }
            }
            item {
                Note(stringResource(R.string.leave_out_songs_hint), Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun Folder(
    row: FolderRow,
    shape: Shape,
    onFolder: (String, Boolean) -> Unit,
    onOpen: (String) -> Unit,
) {
    val works = !row.out && row.within == null
    val opening =
        if (row.opens) {
            Modifier.clickable(
                onClickLabel =
                    stringResource(
                        if (row.open) R.string.leave_out_hide else R.string.leave_out_show,
                    ),
            ) {
                onOpen(row.path)
            }
        } else {
            Modifier
        }
    Surfaced(shape, opening) {
        NameAndLine(row.name, row.line(), Modifier.weight(1f))
        if (row.opens) {
            Icon(
                painterResource(R.drawable.ic_chevron_down),
                contentDescription = null,
                Modifier.size(20.dp).rotate(if (row.open) TURNED_UP else 0f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val name = row.name
        Switch(
            checked = works,
            onCheckedChange = { onFolder(row.path, it) },
            Modifier.semantics { contentDescription = name },
            enabled = row.within == null,
        )
    }
}

/**
 * How many songs the folder has, when that is known, and whether they are left out, by it or by the
 * one around it.
 */
@Composable
private fun FolderRow.line(): String? {
    val count = songs?.let { pluralStringResource(R.plurals.leave_out_songs, it, it) }
    return when {
        within != null -> stringResource(R.string.leave_out_with, within.removeSuffix("/"))
        out ->
            if (count == null) stringResource(R.string.leave_out_out)
            else stringResource(R.string.leave_out_is_out, count)
        else -> count
    }
}

@Composable
private fun LeftOutRow(song: LeftOutSong, shape: Shape, onBringBack: () -> Unit) {
    Surfaced(shape) {
        NameAndLine(
            song.title,
            song.artist?.takeIf { it.isNotBlank() } ?: stringResource(R.string.row_unknown_artist),
            Modifier.weight(1f),
        )
        val spoken = stringResource(R.string.leave_out_bring_back_song, song.title)
        OutlinedButton(onBringBack, Modifier.semantics { contentDescription = spoken }) {
            Text(stringResource(R.string.leave_out_bring_back), fontSize = 15.sp)
        }
    }
}

/** One row of a group on its own surface; [modifier] is what a tap on it does. */
@Composable
internal fun Surfaced(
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
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** A line of text on the page; a [loud] one says that something did not work. */
@Composable
internal fun Note(text: String, modifier: Modifier = Modifier, loud: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.then(
            if (loud) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
        ),
    ) {
        Text(
            text,
            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            color = if (loud) colors.error else colors.onSurfaceVariant,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
}

private const val TURNED_UP = 180f
