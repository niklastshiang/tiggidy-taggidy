package ng.tshia.tiggidytaggidy.shell.leaveout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.AppButton
import ng.tshia.tiggidytaggidy.shell.parts.ButtonSize
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.NameAndLine
import ng.tshia.tiggidytaggidy.shell.parts.Section
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape

/** The tag of the sheet's list, for tests. */
const val FOLDER_PICKER_TAG = "folder-picker"

/**
 * What stands in the sheet that chooses among [folders] (SPEC-folders 10): to be taken in
 * ([takeIn]) or left out. Nothing happens before its button, which gives the ticked ones to
 * [onDone].
 */
@Composable
fun ColumnScope.FolderPicker(
    folders: List<FolderChoice>,
    takeIn: Boolean,
    onDone: (List<String>) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var ticked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // A folder may have gone since it was ticked.
    val picked = ticked.toSet().intersect(folders.map { it.path }.toSet())
    val rows = pickRows(folders, open.toSet(), picked)
    val title = if (takeIn) R.string.folders_add_in else R.string.folders_add_out
    Section(title, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
    LazyColumn(
        Modifier.weight(1f, fill = false).padding(horizontal = 12.dp).testTag(FOLDER_PICKER_TAG),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        itemsIndexed(rows, { _, row -> row.folder.path }) { index, row ->
            val path = row.folder.path
            Pick(
                row,
                segmentedShape(index, rows.size),
                onPick = { ticked = pick(path, picked).toList() },
                onOpen = { open = if (path in open) open - path else open + path },
            )
        }
    }
    AppButton(
        when (val count = picked.size) {
            0 -> stringResource(title)
            else ->
                pluralStringResource(
                    if (takeIn) R.plurals.folders_take_in else R.plurals.folders_leave_out_count,
                    count,
                    count,
                )
        },
        { onDone(picked.toList()) },
        ButtonWeight.PREFERRED,
        Modifier.padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 24.dp).fillMaxWidth(),
        size = ButtonSize.FOOT,
        enabled = picked.isNotEmpty(),
    )
}

/** One folder: a tap ticks it, the arrow shows the folders in it. */
@Composable
private fun Pick(row: PickRow, shape: Shape, onPick: () -> Unit, onOpen: () -> Unit) {
    val name = row.folder.path.folderName
    val songs = row.folder.songs
    val count = pluralStringResource(R.plurals.leave_out_songs, songs, songs)
    Surfaced(shape, Modifier.toggleable(row.picked, role = Role.Checkbox) { onPick() }) {
        NameAndLine(
            name,
            if (row.withAll) stringResource(R.string.folders_all, count) else count,
            Modifier.weight(1f),
        )
        if (row.opens) {
            val what =
                stringResource(if (row.open) R.string.leave_out_hide else R.string.leave_out_show)
            IconButton(
                onOpen,
                Modifier.size(48.dp).semantics { contentDescription = "$name: $what" },
            ) {
                Icon(
                    painterResource(R.drawable.ic_chevron_down),
                    contentDescription = null,
                    Modifier.size(20.dp).rotate(if (row.open) TURNED_UP else 0f),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Checkbox(checked = row.picked, onCheckedChange = null)
    }
}

private const val TURNED_UP = 180f
