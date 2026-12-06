package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.cover.CoverChange
import ng.tshia.tiggidytaggidy.cover.CoverChangeNote
import ng.tshia.tiggidytaggidy.cover.NotWrittenWhy

/**
 * What "Take back the last run" asks before it starts (SPEC-undo, 11): how many [songs] go back and
 * that the app leaves them alone afterwards. The confirming button is in the error colour.
 */
@Composable
internal fun LastRunDialog(songs: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    stringResource(R.string.last_run_confirm),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.list_cancel)) }
        },
        title = { Text(stringResource(R.string.last_run_title)) },
        text = { Text(pluralStringResource(R.plurals.last_run_text, songs, songs)) },
    )
}

/** One line under the notices: what became of the last run's undo. */
@Composable
internal fun LastRunLine(result: LastRunResult) {
    val done = pluralStringResource(R.plurals.last_run_done, result.takenBack, result.takenBack)
    Text(
        if (result.not == 0) {
            done
        } else {
            pluralStringResource(R.plurals.last_run_done_not, result.not, done, result.not)
        },
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp),
        color =
            if (result.not == 0) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.error
            },
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
}

/** The one line of the owner's last cover change (SPEC-cover 13). */
@Composable
internal fun CoverChangeLine(note: CoverChangeNote) {
    val change = note.change
    Text(
        when (change) {
            CoverChange.Changed -> stringResource(R.string.cover_change_done, note.song)
            is CoverChange.NotWritten ->
                stringResource(
                    R.string.cover_change_not,
                    note.song,
                    stringResource(
                        when (change.why) {
                            NotWrittenWhy.NO_PICTURE -> R.string.cover_change_why_picture
                            NotWrittenWhy.CHANGED -> R.string.cover_change_why_changed
                            NotWrittenWhy.GONE -> R.string.cover_change_why_gone
                            NotWrittenWhy.REFUSED -> R.string.cover_change_why_refused
                            NotWrittenWhy.FAILED -> R.string.cover_change_why_failed
                            NotWrittenWhy.NO_ROOM -> R.string.cover_change_why_room
                            NotWrittenWhy.UNSUPPORTED -> R.string.cover_change_why_unsupported
                        },
                    ),
                )
        },
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp),
        color =
            if (change is CoverChange.Changed) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.error,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
}
