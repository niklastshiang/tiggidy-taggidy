package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllEnd
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllNumbers
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllState
import ng.tshia.tiggidytaggidy.shell.theme.LocalTiggidyColors

/**
 * Whether anything stands in the place of the card above the songs: the offer (manual mode), a run
 * at work, how a run ended, or what the last tap came to (SPEC-suggestions 15, rule 10;
 * `release7/list-manual.html`). The automatic mode has no card of its own: it shows a run only.
 */
internal val ListState.showsSuggestionsCard: Boolean
    get() = accept.run != null || offersSuggestions || accept.note != null

/** The card above the songs, whichever it is now; see [showsSuggestionsCard]. */
@Composable
internal fun SuggestionsCard(
    state: ListState,
    canTakeBack: Boolean,
    onLookThrough: () -> Unit,
    onAcceptAll: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    onTakeBack: () -> Unit,
) {
    val accept = state.accept
    val run = accept.run
    when {
        run != null && run.end == null -> RunCard(run, accept.cancelling, onCancel)
        run != null -> EndCard(run, canTakeBack, onTakeBack, onDismiss)
        state.offersSuggestions ->
            OfferCard(
                state.suggestionSongs,
                state.writableSongs,
                onLookThrough,
                onAcceptAll,
            )
    }
    accept.note?.let { NoteLine(it) }
}

/**
 * The manual mode's card: how many songs have suggestions, and the two ways on. Where fewer songs
 * can be written at once than have suggestions ([writable], the number the question of "Accept
 * fills and repairs" writes into), the card says both numbers and how many only differ.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OfferCard(
    songs: Int,
    writable: Int,
    onLookThrough: () -> Unit,
    onAcceptAll: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            .fillMaxWidth()
            .background(colors.primaryContainer, RoundedCornerShape(32.dp))
            .padding(start = 18.dp, end = 16.dp, top = 18.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(44.dp).background(colors.primary, RoundedCornerShape(16.dp)),
                Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_suggest),
                    contentDescription = null,
                    Modifier.size(24.dp),
                    tint = colors.onPrimary,
                )
            }
            Text(
                if (writable in 1 until songs) {
                    pluralStringResource(R.plurals.list_sugg_title_both, songs, songs, writable)
                } else {
                    pluralStringResource(R.plurals.list_sugg_title, songs, songs)
                },
                Modifier.weight(1f).semantics { heading() },
                color = colors.onPrimaryContainer,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight(720),
            )
        }
        Text(
            stringResource(R.string.list_sugg_text),
            color = colors.onPrimaryContainer,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
        if (writable < songs) {
            Text(
                pluralStringResource(
                    R.plurals.list_sugg_differs,
                    songs - writable,
                    songs - writable,
                ),
                color = colors.onPrimaryContainer,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            TextButton(
                onClick = onLookThrough,
                Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 18.dp),
            ) {
                Text(
                    stringResource(R.string.list_sugg_look),
                    color = colors.onPrimaryContainer,
                    fontSize = 15.sp,
                    fontWeight = FontWeight(650),
                )
            }
            // With nothing to write (only differences wait) the button is not offered.
            if (writable > 0) {
                Button(
                    onClick = onAcceptAll,
                    Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 22.dp),
                ) {
                    Text(
                        stringResource(R.string.list_sugg_accept_all),
                        fontSize = 15.sp,
                        fontWeight = FontWeight(650),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** A run at work: song x of y, the song in hand, and Cancel, which stops between two songs. */
@Composable
private fun RunCard(run: AcceptAllState, cancelling: Boolean, onCancel: () -> Unit) {
    val total = run.total
    val at = if (total == 0) 0 else (run.done + 1).coerceAtMost(total)
    ProgressFace(
        count = stringResource(R.string.list_progress_count, at, total),
        sentence = stringResource(R.string.list_accept_progress_title, at, total),
        label = stringResource(R.string.list_accept_label),
        title = run.title ?: stringResource(R.string.list_accept_idle),
        done = run.done,
        total = total,
        cancelLabel = stringResource(R.string.list_cancel),
        onCancel = onCancel,
        note = if (cancelling) stringResource(R.string.list_accept_cancelling) else null,
    )
}

/**
 * How a run ended, in words: the heading, why, how many songs were written and, by reason, how many
 * were not. It stays until the owner dismisses it; the same button as in the top bar takes the run
 * back where the list offers it.
 */
@Composable
private fun EndCard(
    run: AcceptAllState,
    canTakeBack: Boolean,
    onTakeBack: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val notice = LocalTiggidyColors.current
    val end = run.end ?: return
    val calm = end == AcceptAllEnd.DONE || end == AcceptAllEnd.CANCELLED
    val container = if (calm) colors.primaryContainer else notice.noticeContainer
    val on = if (calm) colors.onPrimaryContainer else notice.onNoticeContainer
    val notWritten = run.notWritten.values.sum()
    Column(
        Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            .fillMaxWidth()
            .background(container, RoundedCornerShape(32.dp))
            .padding(start = 20.dp, end = 16.dp, top = 18.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            end.title(run.written),
            Modifier.semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
            color = on,
            fontSize = 20.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight(720),
        )
        Text(end.sentence(), color = on, fontSize = 14.sp, lineHeight = 20.sp)
        Text(
            pluralStringResource(R.plurals.list_accept_song_written, run.written, run.written),
            color = on,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight(650),
        )
        if (notWritten > 0) {
            Text(
                pluralStringResource(R.plurals.list_accept_not_written, notWritten, notWritten),
                color = on,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight(650),
            )
            for ((reason, count) in run.notWritten.entries.sortedBy { it.key.ordinal }) {
                Reason(reason.sentence(count), on)
            }
        }
        if (run.notReached > 0) {
            Text(
                pluralStringResource(
                    R.plurals.list_accept_not_reached,
                    run.notReached,
                    run.notReached,
                ),
                color = on,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            if (canTakeBack) {
                TextButton(
                    onClick = onTakeBack,
                    Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp),
                ) {
                    Text(
                        stringResource(R.string.last_run_button),
                        color = on,
                        fontSize = 15.sp,
                        fontWeight = FontWeight(650),
                    )
                }
            }
            Button(
                onClick = onDismiss,
                Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = on, contentColor = container),
                contentPadding = PaddingValues(horizontal = 24.dp),
            ) {
                Text(
                    stringResource(R.string.list_accept_dismiss),
                    fontSize = 15.sp,
                    fontWeight = FontWeight(650),
                )
            }
        }
    }
}

@Composable
private fun Reason(text: String, color: androidx.compose.ui.graphics.Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("•", color = color, fontSize = 14.sp, lineHeight = 20.sp)
        Text(text, Modifier.weight(1f), color = color, fontSize = 14.sp, lineHeight = 20.sp)
    }
}

/**
 * What the last tap on "Accept all" came to when it began no run: one line, read out when it comes.
 */
@Composable
private fun NoteLine(note: AcceptAllNote) {
    Text(
        note.text(),
        Modifier.fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
}

/**
 * The question before "Accept all" (drawing `release7/accept-all.html`) with the numbers of this
 * moment: the songs that are written, apart from them those with only differences (left to the
 * owner), and where the run is taken back.
 */
@Composable
internal fun AcceptAllDialog(
    numbers: AcceptAllNumbers,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val songs = pluralStringResource(R.plurals.list_accept_songs, numbers.toWrite, numbers.toWrite)
    val write = stringResource(R.string.list_accept_write, songs)
    val bold = buildAnnotatedString {
        append(write)
        val at = write.indexOf(songs)
        if (at >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold), at, at + songs.length)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(onClick = onConfirm, Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.list_accept_confirm), fontWeight = FontWeight(650))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.list_cancel))
            }
        },
        title = { Text(stringResource(R.string.list_accept_title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(bold)
                if (numbers.onlyDiffers > 0) {
                    Text(
                        pluralStringResource(
                            R.plurals.list_accept_differs,
                            numbers.onlyDiffers,
                            numbers.onlyDiffers,
                        ),
                    )
                }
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
