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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.LeftOutSong
import ng.tshia.tiggidytaggidy.shell.ComesToFrontEffect
import ng.tshia.tiggidytaggidy.shell.parts.AppButton
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.NameAndLine
import ng.tshia.tiggidytaggidy.shell.parts.Section
import ng.tshia.tiggidytaggidy.shell.parts.TextAndButton
import ng.tshia.tiggidytaggidy.shell.parts.TiggidySheet
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape
import ng.tshia.tiggidytaggidy.shell.settings.HeadRoom
import ng.tshia.tiggidytaggidy.shell.settings.HeadedPage
import ng.tshia.tiggidytaggidy.shell.settings.SettingsPlace
import ng.tshia.tiggidytaggidy.shell.settings.leaveOutDrawing
import ng.tshia.tiggidytaggidy.shell.settings.rememberBeats
import ng.tshia.tiggidytaggidy.shell.settings.rememberHeadFold
import ng.tshia.tiggidytaggidy.shell.settings.rememberSeen

/** The page "Folders" on [controller], read again each time it comes to the front. */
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
        val actions =
            LeaveOutActions(controller::setTop, controller::setFolders, controller::bringBack)
        LeaveOutPage(it, onBack, actions, modifier, onTop)
    }
}

/** What a tap on the page does; the folders by path, true for one the app works on from now on. */
class LeaveOutActions(
    /** The switch of `Music` or `Download`. */
    val setTop: (String, Boolean) -> Unit = { _, _ -> },
    /** An exception turned round, or the folders of a sheet. */
    val setFolders: (Collection<String>, Boolean) -> Unit = { _, _ -> },
    /** "Bring back" of a song left out by itself. */
    val bringBack: (Uri) -> Unit = {},
)

/** The tag of the page's list, for tests. */
const val LEAVE_OUT_TAG = "leave-out"

/**
 * The page of the tile "Folders" (SPEC-folders 8 to 11; `docs/drawings/release13/`): the two
 * folders at the top with a switch each, the exceptions with their way back, and the ways to a new
 * one.
 */
@Composable
fun LeaveOutPage(
    state: LeaveOutState,
    onBack: () -> Unit,
    actions: LeaveOutActions,
    modifier: Modifier = Modifier,
    onTop: Boolean = true,
) {
    val seen = rememberSeen(rememberBeats(onTop))
    val list = rememberLazyListState()
    // The first item is higher than what the head folds away.
    val fold = rememberHeadFold {
        if (list.firstVisibleItemIndex > 0) Int.MAX_VALUE else list.firstVisibleItemScrollOffset
    }
    val some = state.songs.isNotEmpty() || state.exceptions.isNotEmpty() || state.top.any { !it.on }
    val drawing = leaveOutDrawing(some, seen.beat)
    // The open sheet: true takes folders in, false leaves them out; null for none.
    var sheet by rememberSaveable { mutableStateOf<Boolean?>(null) }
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
                Section(R.string.folders_work_title, Modifier.padding(top = 18.dp, bottom = 8.dp))
                if (state.unreadable)
                    Note(stringResource(R.string.leave_out_unreadable), loud = true)
            }
            itemsIndexed(state.top, { _, row -> row.path }) { index, row ->
                Top(row, segmentedShape(index, state.top.size), actions.setTop)
            }
            exceptions(state, actions) { sheet = it }
            item {
                Note(stringResource(R.string.leave_out_songs_hint), Modifier.padding(top = 8.dp))
            }
        }
    }
    sheet?.let { takeIn ->
        TiggidySheet(onClosed = { sheet = null }) { close ->
            FolderPicker(if (takeIn) state.toTakeIn else state.toLeaveOut, takeIn) { paths ->
                actions.setFolders(paths, takeIn)
                close()
            }
        }
    }
}

/** The part "Exceptions"; [onSheet] opens the sheet that takes folders in, or leaves them out. */
private fun LazyListScope.exceptions(
    state: LeaveOutState,
    actions: LeaveOutActions,
    onSheet: (takeIn: Boolean) -> Unit,
) {
    val ways = buildList {
        if (state.toTakeIn.isNotEmpty()) add(true)
        if (state.toLeaveOut.isNotEmpty()) add(false)
    }
    val folders = state.exceptions.size
    val rows = folders + state.songs.size + ways.size
    if (rows == 0) return
    item {
        Section(R.string.folders_exceptions, Modifier.padding(top = 24.dp, bottom = 8.dp))
    }
    itemsIndexed(state.exceptions, { _, row -> row.path }) { index, row ->
        ExceptionRow(row, segmentedShape(index, rows)) { actions.setFolders(listOf(row.path), it) }
    }
    itemsIndexed(state.songs, { _, song -> song.uri.toString() }) { index, song ->
        LeftOutRow(song, segmentedShape(folders + index, rows)) { actions.bringBack(song.uri) }
    }
    itemsIndexed(ways, { _, takeIn -> takeIn }) { index, takeIn ->
        AddRow(takeIn, segmentedShape(rows - ways.size + index, rows)) { onSheet(takeIn) }
    }
}

/** `Music` or `Download` with its switch. */
@Composable
private fun Top(row: TopFolder, shape: Shape, onSwitch: (String, Boolean) -> Unit) {
    val name = row.path.folderName
    Surfaced(
        shape,
        Modifier.toggleable(row.on, role = Role.Switch) { onSwitch(row.path, it) },
    ) {
        NameAndLine(name, row.line(), Modifier.weight(1f))
        Switch(checked = row.on, onCheckedChange = null)
    }
}

/** How many songs the app works on, and what is different in the folder. */
@Composable
private fun TopFolder.line(): String? {
    val count = songs?.let { pluralStringResource(R.plurals.leave_out_songs, it, it) }
    val folders = pluralStringResource(R.plurals.leave_out_folders, exceptions, exceptions)
    return when {
        !on && exceptions == 0 -> outLine(count)
        !on && count == null -> stringResource(R.string.folders_only, folders)
        !on -> stringResource(R.string.folders_only_songs, folders, count.orEmpty())
        exceptions == 0 && count == null -> null
        exceptions == 0 -> stringResource(R.string.folders_all, count.orEmpty())
        count == null -> outLine(folders)
        else -> stringResource(R.string.folders_some, count, folders)
    }
}

/** "Left out", with [what] when it is known. */
@Composable
private fun outLine(what: String?): String =
    if (what == null) stringResource(R.string.leave_out_out)
    else stringResource(R.string.leave_out_is_out, what)

/** A folder that is an exception, and the button that turns it round. */
@Composable
private fun ExceptionRow(row: FolderException, shape: Shape, onTurn: (Boolean) -> Unit) {
    val count = row.songs?.let { pluralStringResource(R.plurals.leave_out_songs, it, it) }
    val name = row.path.folderName
    Surfaced(shape) {
        if (row.out) {
            TextAndButton(name, outLine(count)) {
                BringBack(stringResource(R.string.leave_out_bring_back_song, name)) { onTurn(true) }
            }
        } else {
            val line =
                if (count == null) stringResource(R.string.folders_in)
                else stringResource(R.string.folders_is_in, count)
            TextAndButton(name, line) {
                RowButton(
                    stringResource(R.string.folders_leave_out),
                    stringResource(R.string.folders_leave_out_name, name),
                ) {
                    onTurn(false)
                }
            }
        }
    }
}

@Composable
private fun LeftOutRow(song: LeftOutSong, shape: Shape, onBringBack: () -> Unit) {
    val artist =
        song.artist?.takeIf { it.isNotBlank() } ?: stringResource(R.string.row_unknown_artist)
    Surfaced(shape) {
        TextAndButton(song.title, stringResource(R.string.folders_single_song, artist)) {
            BringBack(
                stringResource(R.string.leave_out_bring_back_song, song.title),
                onBringBack,
            )
        }
    }
}

@Composable
private fun BringBack(spoken: String, onClick: () -> Unit) =
    RowButton(stringResource(R.string.leave_out_bring_back), spoken, onClick)

@Composable
private fun RowButton(text: String, spoken: String, onClick: () -> Unit) {
    AppButton(text, onClick, ButtonWeight.LEVEL, Modifier.semantics { contentDescription = spoken })
}

/** "Leave out a folder", or "Take in a folder". */
@Composable
private fun AddRow(takeIn: Boolean, shape: Shape, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.primary
    Surfaced(shape, Modifier.clickable(role = Role.Button, onClick = onClick)) {
        Icon(
            painterResource(R.drawable.ic_plus),
            contentDescription = null,
            Modifier.size(24.dp),
            tint = color,
        )
        Text(
            stringResource(if (takeIn) R.string.folders_add_in else R.string.folders_add_out),
            Modifier.weight(1f),
            color = color,
            fontSize = 17.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight(650),
        )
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
