package ng.tshia.tiggidytaggidy.shell.cleanup

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.LineChange
import ng.tshia.tiggidytaggidy.shell.parts.CookieShape
import ng.tshia.tiggidytaggidy.shell.parts.MainButton
import ng.tshia.tiggidytaggidy.shell.parts.ScreenTop
import ng.tshia.tiggidytaggidy.shell.parts.TiggidyLoading
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape

/**
 * "Clean up lyrics" for all songs as drawn in `docs/drawings/release4/CleanUp.dc.html`
 * (SPEC-lyrics-cleanup 12, 15 and 16): the songs with their lines and a tick each, then the
 * progress, then the result above what is left. Stateless.
 */
@Composable
fun CleanUpScreen(
    view: CleanUpView,
    onBack: () -> Unit,
    onTick: (Uri, Boolean) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val run = view.run
    val songs = view.songs
    Column(modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp),
        ) {
            item { ScreenTop(stringResource(R.string.clean_up_title), onBack) }
            when {
                run is CleanUpState.Running -> item { Progress(run, onStop) }
                run is CleanUpState.Done -> item { Result(run) }
                run is CleanUpState.Busy -> item { Busy() }
            }
            when {
                run is CleanUpState.Running -> Unit
                songs == null -> item { Looking() }
                songs.isEmpty() -> if (run !is CleanUpState.Done) item { Nothing() }
                else -> {
                    item { Intro(songs.size, after = run is CleanUpState.Done) }
                    itemsIndexed(songs, key = { _, song -> song.uri.toString() }) { index, song ->
                        SongRow(
                            song,
                            on = song.uri !in view.unticked,
                            onTick = { onTick(song.uri, it) },
                            shape = segmentedShape(index, songs.size),
                        )
                    }
                }
            }
        }
        if (run !is CleanUpState.Running && !songs.isNullOrEmpty()) {
            StartButton(view.ticked.size, onStart)
        }
    }
}

@Composable
private fun StartButton(count: Int, onStart: () -> Unit) {
    val padding = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp)
    if (count == 0) {
        Text(
            stringResource(R.string.clean_up_none_ticked),
            padding.heightIn(min = 56.dp).padding(top = 17.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            textAlign = TextAlign.Center,
        )
    } else {
        MainButton(pluralStringResource(R.plurals.clean_up_songs, count, count), onStart, padding)
    }
}

@Composable
private fun Intro(count: Int, after: Boolean) =
    Text(
        pluralStringResource(
            if (after) R.plurals.clean_up_still else R.plurals.clean_up_intro,
            count,
            count,
        ),
        Modifier.padding(
            start = 8.dp,
            end = 8.dp,
            top = if (after) 18.dp else 8.dp,
            bottom = 14.dp,
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    )

/** A song that reads as one tick box: its name, its artist and every line that goes or changes. */
@Composable
private fun SongRow(song: SongToClean, on: Boolean, onTick: (Boolean) -> Unit, shape: Shape) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.padding(bottom = 3.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceContainer)
            .toggleable(on, role = Role.Checkbox, onValueChange = onTick)
            .padding(start = 14.dp, end = 18.dp, top = 14.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Tick(on)
        Column(Modifier.weight(1f)) {
            Text(
                song.heading,
                color = colors.onSurface,
                fontSize = 17.sp,
                lineHeight = 23.sp,
                fontWeight = FontWeight(650),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                song.artist?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.row_unknown_artist),
                color = colors.onSurfaceVariant,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            Column(
                Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                for (change in song.changes) ChangeLine(change)
            }
        }
    }
}

@Composable
private fun Tick(on: Boolean) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(9.dp)
    Box(
        Modifier.padding(top = 4.dp)
            .size(28.dp)
            .then(
                if (on) Modifier.background(colors.primary, shape)
                else Modifier.border(2.5.dp, colors.outline, shape),
            ),
        Alignment.Center,
    ) {
        if (on) {
            Icon(
                painterResource(R.drawable.ic_check),
                contentDescription = null,
                Modifier.size(18.dp),
                tint = colors.onPrimary,
            )
        }
    }
}

@Composable
private fun ChangeLine(change: LineChange) {
    val colors = MaterialTheme.colorScheme
    val after = change.after
    val spoken =
        if (after == null) stringResource(R.string.clean_up_line_goes, change.before)
        else stringResource(R.string.clean_up_line_changes, change.before, after)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            painterResource(
                if (after == null) R.drawable.ic_line_goes else R.drawable.ic_line_changes,
            ),
            contentDescription = null,
            Modifier.padding(top = 3.dp).size(14.dp),
            tint = if (after == null) colors.error else colors.primary,
        )
        Text(
            if (after == null) change.before else spoken,
            Modifier.semantics { contentDescription = spoken },
            color = colors.onSurface,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
}

/** How far the clean-up is, as the list's card shows the alignment. */
@Composable
private fun Progress(run: CleanUpState.Running, onStop: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val sentence = pluralStringResource(R.plurals.clean_up_progress, run.total, run.n, run.total)
    Column(
        Modifier.padding(top = 8.dp, bottom = 14.dp)
            .fillMaxWidth()
            .background(colors.primary, RoundedCornerShape(36.dp))
            .padding(start = 22.dp, end = 20.dp, top = 20.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            stringResource(R.string.list_progress_count, run.n, run.total),
            Modifier.semantics { contentDescription = sentence },
            color = colors.onPrimary,
            fontSize = 56.sp,
            lineHeight = 58.sp,
            fontWeight = FontWeight(850),
            letterSpacing = (-2).sp,
            maxLines = 1,
        )
        Column {
            Text(
                stringResource(R.string.clean_up_running),
                color = colors.onPrimary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight(650),
            )
            Text(
                run.title,
                color = colors.onPrimary,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight(750),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val stroke = with(LocalDensity.current) { Stroke(6.dp.toPx(), cap = StrokeCap.Round) }
        LinearWavyProgressIndicator(
            // The song at hand is not done yet.
            progress = { (run.n - 1).toFloat() / run.total },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = sentence },
            color = colors.onPrimary,
            trackColor = colors.onPrimary.copy(alpha = TRACK_ALPHA),
            stroke = stroke,
            trackStroke = stroke,
        )
        if (run.stopping) {
            Text(
                stringResource(R.string.clean_up_stopping),
                Modifier.heightIn(min = 48.dp).padding(top = 13.dp),
                color = colors.onPrimary,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight(650),
            )
        } else {
            Button(
                onClick = onStop,
                Modifier.heightIn(min = 48.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                    ),
                contentPadding = PaddingValues(horizontal = 24.dp),
            ) {
                Text(
                    stringResource(R.string.clean_up_stop),
                    fontSize = 15.sp,
                    fontWeight = FontWeight(650),
                )
            }
        }
    }
    Text(
        stringResource(R.string.clean_up_leave_hint),
        Modifier.padding(horizontal = 8.dp),
        color = colors.onSurfaceVariant,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    )
}

/** What became of the clean-up, and how to take it back. */
@Composable
private fun Result(done: CleanUpState.Done) {
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    Column(
        Modifier.padding(top = 8.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(36.dp))
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 22.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            pluralStringResource(R.plurals.clean_up_done, done.cleaned, done.cleaned),
            Modifier.semantics { heading() },
            color = color,
            fontSize = 28.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight(780),
        )
        for ((why, count) in done.not) {
            Text(
                pluralStringResource(
                    R.plurals.clean_up_left_out,
                    count,
                    count,
                    stringResource(why.why),
                ),
                color = color,
                fontSize = 16.sp,
                lineHeight = 23.sp,
            )
        }
        if (done.cleaned > 0) {
            Text(
                stringResource(R.string.clean_up_take_back),
                color = color,
                fontSize = 16.sp,
                lineHeight = 23.sp,
            )
        }
    }
}

@Composable
private fun Busy() =
    Text(
        stringResource(R.string.song_undo_busy),
        Modifier.padding(horizontal = 8.dp, vertical = 8.dp).semantics {
            liveRegion = LiveRegionMode.Polite
        },
        color = MaterialTheme.colorScheme.error,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    )

@Composable
private fun Looking() =
    Box(Modifier.fillMaxWidth().padding(top = 80.dp), Alignment.Center) {
        TiggidyLoading(stringResource(R.string.clean_up_looking))
    }

/** No song has anything to clean up. */
@Composable
private fun Nothing() {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        Box(Modifier.size(148.dp).background(colors.primary, CookieShape()), Alignment.Center) {
            Icon(
                painterResource(R.drawable.ic_check),
                contentDescription = null,
                Modifier.size(72.dp),
                tint = colors.onPrimary,
            )
        }
        Text(
            stringResource(R.string.clean_up_empty_title),
            Modifier.semantics { heading() },
            color = colors.onBackground,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight(720),
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.clean_up_empty_text),
            color = colors.onSurfaceVariant,
            fontSize = 16.sp,
            lineHeight = 23.sp,
            textAlign = TextAlign.Center,
        )
    }
}

private const val TRACK_ALPHA = 0.35f
