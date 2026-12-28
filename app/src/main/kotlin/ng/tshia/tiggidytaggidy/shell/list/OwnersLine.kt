package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.owner.ChangedPart
import ng.tshia.tiggidytaggidy.shell.owner.NotWritten
import ng.tshia.tiggidytaggidy.shell.owner.NotWrittenWhy
import ng.tshia.tiggidytaggidy.shell.owner.OwnersNote

/**
 * What became of the owner's last change in a song's view, named part by part (SPEC-cover 13,
 * SPEC-explicit 5): one line, and one more for what could not be written.
 */
@Composable
internal fun OwnersLine(note: OwnersNote) {
    val result = note.result
    val written = result.written.map { it.done() }
    val lines =
        listOfNotNull(
            if (written.isEmpty()) null
            else stringResource(R.string.owners_change_done, note.song, written.joinToString()),
        ) + result.not.map { it.line(note.song) }
    Text(
        lines.joinToString("\n"),
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp),
        color =
            if (result.not.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.error,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
}

@Composable
private fun ChangedPart.done(): String =
    stringResource(
        when (this) {
            ChangedPart.COVER -> R.string.owners_change_cover
            ChangedPart.MARKED_EXPLICIT -> R.string.owners_change_explicit_on
            ChangedPart.UNMARKED_EXPLICIT -> R.string.owners_change_explicit_off
            ChangedPart.BPM -> R.string.owners_change_bpm
            ChangedPart.NAME -> R.string.owners_change_name
            ChangedPart.ALBUM -> R.string.owners_change_album
        },
    )

@Composable
private fun NotWritten.line(song: String): String =
    stringResource(
        when (parts.singleOrNull()) {
            ChangedPart.COVER -> R.string.cover_change_not
            ChangedPart.MARKED_EXPLICIT,
            ChangedPart.UNMARKED_EXPLICIT -> R.string.explicit_change_not
            ChangedPart.BPM -> R.string.bpm_change_not
            ChangedPart.NAME -> R.string.name_change_not
            ChangedPart.ALBUM,
            null -> R.string.owners_change_not
        },
        song,
        stringResource(
            when (why) {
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
