package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllNumbers

/**
 * The question when the owner switches back to "Just do it" with suggestions waiting
 * (`release7/settings-mode.html`, SPEC-suggestions 7): how many songs the app will write into, what
 * stays a suggestion, that the noes hold, and where the run is taken back. Cancel leaves "Ask
 * first".
 */
@Composable
internal fun ModeQuestionDialog(
    numbers: AcceptAllNumbers,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val songs = pluralStringResource(R.plurals.list_accept_songs, numbers.toWrite, numbers.toWrite)
    val text = stringResource(R.string.settings_mode_q_text, songs)
    val bold = buildAnnotatedString {
        append(text)
        val at = text.indexOf(songs)
        if (at >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold), at, at + songs.length)
    }
    AlertDialog(
        onDismissRequest = onCancel,
        confirmButton = {
            Button(onClick = onConfirm, Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.settings_mode_q_confirm), fontWeight = FontWeight(650))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.list_cancel))
            }
        },
        title = { Text(stringResource(R.string.settings_mode_q_title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(bold)
                Text(
                    stringResource(
                        R.string.list_accept_undo,
                        stringResource(R.string.last_run_button),
                    ),
                )
            }
        },
    )
}

/** What the last tap on the mode came to, under the choice; read out when it appears. */
@Composable
internal fun ModeNoteLine(note: ModeNote, modifier: Modifier = Modifier) {
    val text =
        when (note.kind) {
            ModeNoteKind.MANUAL -> stringResource(R.string.settings_mode_note_manual)
            ModeNoteKind.MANUAL_RUN_GOES_ON ->
                stringResource(R.string.settings_mode_note_manual_run)
            ModeNoteKind.STARTED ->
                pluralStringResource(R.plurals.settings_mode_note_started, note.songs, note.songs)
            ModeNoteKind.RUN_AT_WORK -> stringResource(R.string.settings_mode_note_running)
            ModeNoteKind.COULD_NOT_ASK -> stringResource(R.string.settings_mode_note_could_not_ask)
            ModeNoteKind.COULD_NOT_START ->
                stringResource(R.string.settings_mode_note_could_not_start)
            ModeNoteKind.COULD_NOT_SAVE ->
                stringResource(R.string.settings_mode_note_could_not_save)
            ModeNoteKind.STARTED_NOT_SAVED ->
                pluralStringResource(
                    R.plurals.settings_mode_note_started_not_saved,
                    note.songs,
                    note.songs,
                )
        }
    Text(
        text,
        modifier.padding(horizontal = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )
}
