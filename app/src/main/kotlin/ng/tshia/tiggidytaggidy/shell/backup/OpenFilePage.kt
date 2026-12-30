package ng.tshia.tiggidytaggidy.shell.backup

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.backup.BackupHead
import ng.tshia.tiggidytaggidy.backup.RestorePreview
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.parts.ScreenTop
import ng.tshia.tiggidytaggidy.shell.parts.Section
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape
import ng.tshia.tiggidytaggidy.shell.parts.title
import ng.tshia.tiggidytaggidy.shell.settings.LARGE
import ng.tshia.tiggidytaggidy.shell.settings.PageTitleSteps
import ng.tshia.tiggidytaggidy.shell.settings.SettingsPlace
import ng.tshia.tiggidytaggidy.shell.settings.StandingHead
import ng.tshia.tiggidytaggidy.shell.settings.backupDrawing
import ng.tshia.tiggidytaggidy.shell.settings.dayText

/** What the owner can do while a backup is open. */
class OpenFileActions(
    val close: () -> Unit = {},
    val openOther: () -> Unit = {},
    val getNewVersion: () -> Unit = {},
    val unlock: (String) -> Unit = {},
    /** The folder of the backup is another one here. */
    val choose: (String, String) -> Unit = { _, _ -> },
    val restore: () -> Unit = {},
)

/**
 * An open backup (SPEC-backup 6 and 12): why it cannot be restored, its password, or what restoring
 * would do. Nothing has changed until "Restore".
 */
@Composable
fun OpenFilePage(
    state: BackupState,
    file: OpenFile,
    actions: OpenFileActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            ScreenTop(stringResource(R.string.backup_restore), actions.close, PageTitleSteps)
            when (file) {
                is OpenFile.Refused -> RefusalCard(file.why, state.busy, actions)
                is OpenFile.Locked -> {
                    Head(file.head, stringResource(R.string.backup_locked, file.head.version))
                    PasswordCard(file.wrong, state.busy, actions.unlock)
                }
                is OpenFile.Shown -> {
                    val songs =
                        pluralStringResource(
                            R.plurals.leave_out_songs,
                            file.songs,
                            file.songs,
                        )
                    Head(
                        file.head,
                        stringResource(R.string.backup_from, file.head.version, songs),
                    )
                    Preview(file, state.folders, actions.choose)
                }
            }
            Said(state)
            Spacer(Modifier.height(24.dp))
        }
        if (file is OpenFile.Shown) Feet(state.busy, actions)
    }
}

/** From when and which version the backup is. */
@Composable
private fun Head(head: BackupHead, line: String) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .background(colors.primaryContainer, RoundedCornerShape(28.dp))
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_file),
            contentDescription = null,
            Modifier.size(38.dp),
            tint = colors.onPrimaryContainer,
        )
        Column {
            Text(
                stringResource(R.string.backup_of, dayText(head.created)),
                color = colors.onPrimaryContainer,
                fontSize = 18.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight(700),
            )
            Text(line, color = colors.onPrimaryContainer, fontSize = 14.sp, lineHeight = 19.sp)
        }
    }
}

@Composable
private fun PasswordCard(wrong: Boolean, busy: Boolean, onUnlock: (String) -> Unit) {
    // Only remembered: never in the state the system saves.
    val password = remember { TextFieldState() }
    Card(R.string.backup_unlock_title, stringResource(R.string.backup_unlock_text)) {
        PasswordField(
            R.string.backup_password,
            password,
            stringResource(R.string.backup_wrong).takeIf { wrong },
            wrong,
        )
        Button(
            { onUnlock(password.text.toString()) },
            Tall,
            enabled = !busy && password.text.isNotEmpty(),
        ) {
            ButtonText(R.string.backup_unlock)
        }
    }
}

/** The card of a file that cannot be restored: what is wrong, that nothing changed, a way on. */
@Composable
private fun RefusalCard(why: Refusal, busy: Boolean, actions: OpenFileActions) {
    val text =
        when (why) {
            is Refusal.Newer ->
                stringResource(
                    R.string.backup_newer_text,
                    why.version,
                    BuildConfig.VERSION_NAME,
                )
            Refusal.Damaged -> stringResource(R.string.backup_damaged_text)
            Refusal.NotABackup -> stringResource(R.string.backup_not_one_text)
            Refusal.Unreadable -> stringResource(R.string.backup_unreadable_text)
            Refusal.NoSongs -> stringResource(R.string.backup_no_songs_text)
        }
    Card(why.title, text) {
        when (why) {
            is Refusal.Newer ->
                Button(actions.getNewVersion, Tall) { ButtonText(R.string.backup_newer_get) }
            // Android asks again, or the owner has allowed it in the system settings by now.
            Refusal.NoSongs -> OpenButton(R.string.backup_open, busy, actions)
            else -> OpenButton(R.string.backup_open_other, busy, actions)
        }
    }
}

@Composable
private fun OpenButton(@StringRes text: Int, busy: Boolean, actions: OpenFileActions) =
    OutlinedButton(actions.openOther, Tall, enabled = !busy) { ButtonText(text) }

@get:StringRes
private val Refusal.title: Int
    get() =
        when (this) {
            is Refusal.Newer -> R.string.backup_newer_title
            Refusal.Damaged -> R.string.backup_damaged_title
            Refusal.NotABackup -> R.string.backup_not_one_title
            Refusal.Unreadable -> R.string.backup_unreadable_title
            Refusal.NoSongs -> R.string.backup_no_songs_title
        }

/** What restoring would do: the settings, what is left out, the songs. */
@Composable
private fun Preview(
    file: OpenFile.Shown,
    folders: List<String>,
    onChoose: (String, String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        SettingsRows(file.preview)
        LeftOutRows(file, folders, onChoose)
        SongRows(file)
    }
}

@Composable
private fun SettingsRows(preview: RestorePreview) {
    Section(R.string.title_settings, Modifier.padding(top = 18.dp, bottom = 8.dp))
    val rows = if (preview.connected) 2 else 1
    val replace =
        preview.mode?.let {
            stringResource(R.string.backup_all_settings_mode, stringResource(it.title))
        } ?: stringResource(R.string.backup_all_settings_sub)
    val unknown =
        preview.unknownSettings
            .takeIf { it > 0 }
            ?.let { pluralStringResource(R.plurals.backup_unknown_settings, it, it) }
    FactRow(
        stringResource(R.string.backup_all_settings),
        listOfNotNull(replace, unknown).joinToString(" "),
        segmentedShape(0, rows),
    ) {
        Tick()
    }
    if (preview.connected) {
        FactRow(
            stringResource(R.string.settings_acoustid_title),
            stringResource(
                if (preview.withKey) R.string.backup_with_key else R.string.backup_connect_later,
            ),
            segmentedShape(1, rows),
        ) {
            if (preview.withKey) Tick()
        }
    }
}

@Composable
private fun LeftOutRows(
    file: OpenFile.Shown,
    folders: List<String>,
    onChoose: (String, String) -> Unit,
) {
    val preview = file.preview
    val taken = preview.foldersIn
    val rows = preview.folders.size + taken.size + minOf(preview.leftOutSongs, 1)
    if (rows == 0) return
    Section(R.string.tile_leave_out, Modifier.padding(top = 18.dp, bottom = 8.dp))
    preview.folders.entries.forEachIndexed { index, (folder, here) ->
        val now = file.chosen[folder]
        FactRow(
            folder.removeSuffix("/"),
            when {
                here -> stringResource(R.string.backup_folder_here)
                now != null -> stringResource(R.string.backup_folder_chosen, now.removeSuffix("/"))
                else -> stringResource(R.string.backup_folder_not_here)
            },
            segmentedShape(index, rows),
            button = !here,
        ) {
            if (here) {
                Tick()
            } else {
                ChooseFolder(folder, folders) { chosen ->
                    if (chosen != null) onChoose(folder, chosen)
                }
            }
        }
    }
    taken.forEachIndexed { index, folder ->
        FactRow(
            folder.removeSuffix("/"),
            stringResource(R.string.folders_in),
            segmentedShape(preview.folders.size + index, rows),
        ) {
            Tick()
        }
    }
    if (preview.leftOutSongs > 0) {
        val count = preview.leftOutSongs
        FactRow(
            pluralStringResource(R.plurals.backup_single_songs, count, count),
            stringResource(R.string.backup_single_found, preview.leftOutFound),
            segmentedShape(rows - 1, rows),
        ) {
            if (preview.leftOutFound == count) Tick()
        }
    }
    val open = preview.folders.any { (folder, here) -> !here && folder !in file.chosen }
    if (open && preview.mode == WriteMode.AUTOMATIC) OpenFolderNote()
}

/** Why the app asks first until every folder is found. */
@Composable
private fun OpenFolderNote() {
    Row(
        Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_warn),
            contentDescription = null,
            Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        CardText(stringResource(R.string.backup_open_note))
    }
}

@Composable
private fun SongRows(file: OpenFile.Shown) {
    Section(R.string.backup_songs_title, Modifier.padding(top = 18.dp, bottom = 8.dp))
    val preview = file.preview
    if (file.songs == 0) {
        FactRow(stringResource(R.string.backup_songs_none), null, segmentedShape(0, 1))
        return
    }
    val rows = if (preview.notFound > 0) 2 else 1
    FactRow(
        pluralStringResource(R.plurals.backup_songs_found, file.songs, preview.found, file.songs),
        stringResource(R.string.backup_songs_found_sub),
        segmentedShape(0, rows),
    ) {
        Tick()
    }
    if (preview.notFound > 0) {
        FactRow(
            pluralStringResource(
                R.plurals.backup_songs_missing,
                preview.notFound,
                preview.notFound,
            ),
            stringResource(R.string.backup_songs_missing_sub),
            segmentedShape(1, rows),
        )
    }
}

@Composable
private fun Feet(busy: Boolean, actions: OpenFileActions) {
    val cancel =
        @Composable { foot: Modifier ->
            OutlinedButton(actions.close, foot, enabled = !busy, contentPadding = Narrow) {
                ButtonText(R.string.backup_cancel)
            }
        }
    val restore =
        @Composable { foot: Modifier ->
            Button(actions.restore, foot, enabled = !busy, contentPadding = Narrow) {
                ButtonText(R.string.backup_restore)
            }
        }
    // Half the width breaks "Wiederherstellen" in large letters.
    if (LocalDensity.current.fontScale > LARGE) {
        Column(
            Modifier.padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            restore(Modifier.fillMaxWidth().heightIn(min = 48.dp))
            cancel(Modifier.fillMaxWidth().heightIn(min = 48.dp))
        }
    } else {
        Row(
            Modifier.padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            cancel(Modifier.weight(1f).heightIn(min = 56.dp))
            restore(Modifier.weight(1f).heightIn(min = 56.dp))
        }
    }
}

private val Narrow = PaddingValues(horizontal = 10.dp, vertical = 8.dp)

/** The setup's first question: "Been here before?" (picture 3). */
@Composable
fun BackupWelcome(
    state: BackupState,
    onOpen: () -> Unit,
    onWithout: () -> Unit,
    modifier: Modifier = Modifier,
    onTop: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(
                stringResource(R.string.backup_welcome_title),
                Modifier.padding(top = 44.dp).semantics { heading() },
                color = colors.primary,
                fontSize = 40.sp,
                lineHeight = 46.sp,
                fontWeight = FontWeight(720),
            )
            Text(
                stringResource(R.string.backup_welcome_text),
                Modifier.padding(top = 16.dp, bottom = 24.dp),
                color = colors.onSurfaceVariant,
                fontSize = 17.sp,
                lineHeight = 25.sp,
            )
            StandingHead(SettingsPlace.BACKUP, onTop) { backupDrawing(it) }
            Spacer(Modifier.height(16.dp))
            CardText(stringResource(R.string.backup_welcome_hint))
            Said(state)
            Spacer(Modifier.height(16.dp))
        }
        val wide = Modifier.fillMaxWidth().heightIn(min = 60.dp)
        Button(onOpen, wide, enabled = !state.busy) { ButtonText(R.string.backup_open) }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onWithout, wide, enabled = !state.busy) {
            ButtonText(R.string.backup_welcome_without)
        }
    }
}
