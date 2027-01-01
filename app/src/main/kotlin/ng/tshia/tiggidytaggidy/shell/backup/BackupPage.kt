package ng.tshia.tiggidytaggidy.shell.backup

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.backup.BackupCodec
import ng.tshia.tiggidytaggidy.backup.RestoreLeft
import ng.tshia.tiggidytaggidy.shell.leaveout.Note
import ng.tshia.tiggidytaggidy.shell.leaveout.Surfaced
import ng.tshia.tiggidytaggidy.shell.parts.NameAndLine
import ng.tshia.tiggidytaggidy.shell.parts.Section
import ng.tshia.tiggidytaggidy.shell.parts.TextAndButton
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape
import ng.tshia.tiggidytaggidy.shell.settings.HeadRoom
import ng.tshia.tiggidytaggidy.shell.settings.HeadedPage
import ng.tshia.tiggidytaggidy.shell.settings.SettingsPlace
import ng.tshia.tiggidytaggidy.shell.settings.backupDrawing
import ng.tshia.tiggidytaggidy.shell.settings.dayText
import ng.tshia.tiggidytaggidy.shell.settings.rememberBeats
import ng.tshia.tiggidytaggidy.shell.settings.rememberHeadFold
import ng.tshia.tiggidytaggidy.shell.settings.rememberSeen
import ng.tshia.tiggidytaggidy.shell.setup.SwitchRow
import ng.tshia.tiggidytaggidy.shell.theme.LocalTiggidyColors

/** What the owner can do on the page "Backup". */
class BackupActions(
    /** Save a backup; with a password the AcoustID key goes along. */
    val save: (String?) -> Unit = {},
    val open: () -> Unit = {},
    /** Connect with AcoustID; null where the app cannot. */
    val connect: (() -> Unit)? = null,
    /** The open folder is another one here, or gone (null). */
    val settle: (String, String?) -> Unit = { _, _ -> },
    val undo: () -> Unit = {},
)

/** The tag of the page's list, for tests. */
const val BACKUP_TAG = "backup"

/**
 * The page of the tile "Backup" (SPEC-backup 17; `docs/drawings/release12/`): after a restore first
 * what is still missing, then save, restore, what a backup holds and what not, and the undo.
 */
@Composable
fun BackupPage(
    state: BackupState,
    actions: BackupActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onTop: Boolean = true,
) {
    var showing by rememberSaveable { mutableStateOf(false) }
    // The passwords are only remembered here: never in the state the system saves.
    val typed = remember { TypedPassword() }
    val seen = rememberSeen(rememberBeats(onTop))
    val list = rememberLazyListState()
    val fold = rememberHeadFold {
        if (list.firstVisibleItemIndex > 0) Int.MAX_VALUE else list.firstVisibleItemScrollOffset
    }
    val drawing = backupDrawing(seen.beat)
    HeadedPage(SettingsPlace.BACKUP, onBack, drawing, seen, list, fold, modifier) {
        LazyColumn(
            Modifier.fillMaxSize().testTag(BACKUP_TAG),
            list,
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            item {
                HeadRoom(fold)
                Said(state)
            }
            state.left?.let { left ->
                item { Back(left, state, actions, showing) { showing = !showing } }
                if (showing) {
                    items(left.waiting) {
                        Text(
                            it,
                            Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                            fontSize = 14.sp,
                        )
                    }
                }
            }
            item { SaveCard(state, typed, actions.save) }
            item {
                Card(R.string.backup_restore, stringResource(R.string.backup_restore_text)) {
                    OutlinedButton(actions.open, Tall, enabled = !state.busy) {
                        ButtonText(R.string.backup_open)
                    }
                }
            }
            if (state.left != null) {
                item {
                    Card(R.string.backup_undo_title, stringResource(R.string.backup_undo_text)) {
                        OutlinedButton(actions.undo, Tall, enabled = !state.busy) {
                            ButtonText(R.string.backup_undo)
                        }
                    }
                }
            }
            item { Holds() }
        }
    }
}

/** What came of the last tap, or that it is at work. */
@Composable
internal fun Said(state: BackupState) {
    if (state.busy) {
        Note(stringResource(R.string.backup_busy), Modifier.padding(top = 8.dp), loud = false)
        return
    }
    val (text, bad) =
        when (state.note) {
            BackupNote.SAVED -> R.string.backup_saved to false
            BackupNote.UNDONE -> R.string.backup_undone to false
            BackupNote.NOT_SAVED -> R.string.backup_not_saved to true
            BackupNote.NOT_SAVED_NO_SONGS -> R.string.backup_not_saved_no_songs to true
            BackupNote.NOT_RESTORED -> R.string.backup_not_restored to true
            BackupNote.FAILED -> R.string.backup_failed to true
            null -> return
        }
    Note(stringResource(text), Modifier.padding(top = 8.dp), loud = bad)
}

/**
 * The two password fields as they are typed, and whether the key goes along. Only remembered: never
 * in the state the system saves.
 */
private class TypedPassword {
    var withKey by mutableStateOf(false)
    val first = TextFieldState()
    val second = TextFieldState()

    val short: Boolean
        get() = first.text.length < BackupCodec.PASSWORD_LENGTH

    val differs: Boolean
        get() = !first.text.contentEquals(second.text)

    fun forget() {
        withKey = false
        first.clearText()
        second.clearText()
    }
}

@Composable
private fun SaveCard(state: BackupState, typed: TypedPassword, onSave: (String?) -> Unit) {
    val withKey = typed.withKey && state.keyThere
    Card(R.string.backup_save_title, stringResource(R.string.backup_save_text)) {
        if (state.keyThere) {
            SwitchRow(
                stringResource(R.string.backup_key),
                stringResource(R.string.backup_key_sub),
                typed.withKey,
                onChange = { typed.withKey = it },
            )
        }
        if (withKey) {
            PasswordField(
                R.string.backup_password,
                typed.first,
                pluralStringResource(
                        R.plurals.backup_password_short,
                        BackupCodec.PASSWORD_LENGTH,
                        BackupCodec.PASSWORD_LENGTH,
                    )
                    .takeIf { typed.short },
            )
            PasswordField(
                R.string.backup_password_again,
                typed.second,
                stringResource(R.string.backup_password_differs).takeIf {
                    typed.second.text.isNotEmpty() && typed.differs
                },
            )
            CardText(stringResource(R.string.backup_password_hint))
        }
        Button(
            onClick = {
                onSave(typed.first.text.toString().takeIf { withKey })
                typed.forget()
            },
            Tall,
            enabled = !state.busy && (!withKey || !typed.short && !typed.differs),
        ) {
            Icon(painterResource(R.drawable.ic_file), null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            ButtonText(R.string.backup_save)
        }
    }
}

/** One password, never shown; [hint] says what is still wrong with it. */
@Composable
internal fun PasswordField(
    @StringRes label: Int,
    typed: TextFieldState,
    hint: String?,
    wrong: Boolean = false,
) {
    OutlinedSecureTextField(
        typed,
        Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) },
        isError = wrong,
        supportingText = hint?.let { { Text(it) } },
        // Not even the last letter typed, which the field shows for a moment by itself.
        textObfuscationMode = TextObfuscationMode.Hidden,
    )
}

/** After a restore: that it worked, and what is still missing. */
@Composable
private fun Back(
    left: RestoreLeft,
    state: BackupState,
    actions: BackupActions,
    showing: Boolean,
    onShow: () -> Unit,
) {
    val connect = actions.connect.takeIf { left.connect }
    val rows = left.openFolders.size + listOfNotNull(connect).size + minOf(left.waiting.size, 1)
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Card(
            if (rows == 0) R.string.backup_back_all else R.string.backup_back_almost,
            stringResource(R.string.backup_back_text, dayText(left.head.created)),
            surface = colors.primaryContainer,
            ink = colors.onPrimaryContainer,
        )
        if (rows == 0) return@Column
        Section(R.string.backup_missing_title, Modifier.padding(top = 18.dp, bottom = 8.dp))
        var index = 0
        connect?.let {
            FactRow(
                stringResource(R.string.settings_acoustid_title),
                stringResource(R.string.backup_connect_sub),
                segmentedShape(index++, rows),
                button = true,
            ) {
                SmallButton(R.string.backup_connect, it)
            }
        }
        for (folder in left.openFolders) {
            FactRow(
                folder.removeSuffix("/"),
                stringResource(R.string.backup_folder_open_sub),
                segmentedShape(index++, rows),
                button = true,
            ) {
                ChooseFolder(folder, state.folders, canBeGone = true) { now ->
                    actions.settle(folder, now)
                }
            }
        }
        if (left.waiting.isNotEmpty()) {
            val count = left.waiting.size
            FactRow(
                pluralStringResource(R.plurals.leave_out_songs, count, count),
                stringResource(R.string.backup_waiting_sub),
                segmentedShape(index, rows),
                button = true,
            ) {
                SmallButton(
                    if (showing) R.string.backup_waiting_hide else R.string.backup_waiting_show,
                    onShow,
                )
            }
        }
    }
}

/** What a backup holds, and what it does not. */
@Composable
private fun Holds() {
    val held =
        listOf(
            R.string.backup_in_settings to R.string.backup_in_settings_sub,
            R.string.backup_in_left_out to R.string.backup_in_left_out_sub,
            R.string.backup_in_songs to R.string.backup_in_songs_sub,
        )
    val not =
        listOf(
            R.string.backup_out_music to R.string.backup_out_music_sub,
            R.string.backup_out_undo to R.string.backup_out_undo_sub,
        )
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Section(R.string.backup_in_title, Modifier.padding(top = 18.dp, bottom = 8.dp))
        held.forEachIndexed { index, (name, line) ->
            FactRow(stringResource(name), stringResource(line), segmentedShape(index, held.size)) {
                Tick()
            }
        }
        Section(R.string.backup_out_title, Modifier.padding(top = 18.dp, bottom = 8.dp))
        not.forEachIndexed { index, (name, line) ->
            FactRow(stringResource(name), stringResource(line), segmentedShape(index, not.size)) {
                Mark(R.drawable.ic_close, MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A row that says something, with a mark or a button at its [end]. */
@Composable
internal fun FactRow(
    name: String,
    line: String?,
    shape: Shape,
    button: Boolean = false,
    end: @Composable () -> Unit = {},
) {
    Surfaced(shape) {
        if (button) {
            TextAndButton(name, line, end)
        } else {
            NameAndLine(name, line, Modifier.weight(1f))
            end()
        }
    }
}

/** The mark of what is there; the row's text says the same. */
@Composable internal fun Tick() = Mark(R.drawable.ic_check, LocalTiggidyColors.current.good)

@Composable
private fun Mark(@DrawableRes icon: Int, tint: Color) =
    Icon(painterResource(icon), contentDescription = null, Modifier.size(24.dp), tint = tint)

/** A card with a title, a text and what can be done. */
@Composable
internal fun Card(
    @StringRes title: Int,
    text: String,
    surface: Color = MaterialTheme.colorScheme.surfaceContainer,
    ink: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        Modifier.padding(top = 9.dp)
            .fillMaxWidth()
            .background(surface, RoundedCornerShape(28.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            stringResource(title),
            Modifier.semantics { heading() },
            color = ink,
            fontSize = 18.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight(700),
        )
        CardText(
            text,
            if (ink == MaterialTheme.colorScheme.onSurface) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                ink
            },
        )
        content()
    }
}

@Composable
internal fun CardText(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, color = color, fontSize = 14.sp, lineHeight = 20.sp)

@Composable
internal fun ButtonText(@StringRes text: Int) =
    Text(stringResource(text), fontSize = 15.sp, fontWeight = FontWeight(650))

internal val Tall = Modifier.heightIn(min = 48.dp)

@Composable
private fun SmallButton(@StringRes text: Int, onClick: () -> Unit) =
    OutlinedButton(onClick, Tall) { ButtonText(text) }

/**
 * "Choose folder" for the [folder] of the backup that is not here: its dialog lists the [folders]
 * with songs and, where it [canBeGone], that there is no such folder any more (null).
 */
@Composable
internal fun ChooseFolder(
    folder: String,
    folders: List<String>,
    canBeGone: Boolean = false,
    onChoose: (String?) -> Unit,
) {
    var choosing by rememberSaveable(folder) { mutableStateOf(false) }
    val name = folder.removeSuffix("/")
    val spoken = stringResource(R.string.backup_choose_folder_for, name)
    OutlinedButton({ choosing = true }, Tall.semantics { contentDescription = spoken }) {
        ButtonText(R.string.backup_choose_folder)
    }
    if (!choosing) return
    fun chosen(now: String?) {
        choosing = false
        onChoose(now)
    }
    AlertDialog(
        onDismissRequest = { choosing = false },
        confirmButton = {
            TextButton({ choosing = false }) { Text(stringResource(R.string.backup_cancel)) }
        },
        title = { Text(stringResource(R.string.backup_choose_title, name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(
                        if (folders.isEmpty()) R.string.backup_choose_none
                        else R.string.backup_choose_text,
                    ),
                )
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(folders) { path -> Choice(path.removeSuffix("/")) { chosen(path) } }
                    if (canBeGone) {
                        item {
                            Choice(stringResource(R.string.backup_choose_gone)) { chosen(null) }
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun Choice(text: String, onClick: () -> Unit) =
    Text(
        text,
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = 12.dp),
        color = MaterialTheme.colorScheme.primary,
        fontSize = 16.sp,
    )
