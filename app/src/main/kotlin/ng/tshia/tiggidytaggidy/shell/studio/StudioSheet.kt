package ng.tshia.tiggidytaggidy.shell.studio

import android.net.Uri
import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Date
import kotlinx.coroutines.delay
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.pipeline.AligningKind
import ng.tshia.tiggidytaggidy.pipeline.StepState
import ng.tshia.tiggidytaggidy.pipeline.WorkStep
import ng.tshia.tiggidytaggidy.shell.FollowWhile
import ng.tshia.tiggidytaggidy.shell.list.ProgressCard
import ng.tshia.tiggidytaggidy.shell.list.ThumbnailLoader
import ng.tshia.tiggidytaggidy.shell.list.changedWords
import ng.tshia.tiggidytaggidy.shell.log.SmallCover
import ng.tshia.tiggidytaggidy.shell.parts.TiggidyLoading
import ng.tshia.tiggidytaggidy.shell.parts.TiggidySheet
import ng.tshia.tiggidytaggidy.shell.parts.asLabel
import ng.tshia.tiggidytaggidy.shell.parts.screenLocale
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape
import ng.tshia.tiggidytaggidy.shell.status.OpensArrow
import ng.tshia.tiggidytaggidy.shell.status.StatusButton
import ng.tshia.tiggidytaggidy.shell.status.StatusCardState
import ng.tshia.tiggidytaggidy.shell.status.StatusText
import ng.tshia.tiggidytaggidy.shell.status.WorkingBar
import ng.tshia.tiggidytaggidy.shell.status.statusText

/** The view behind the status card as the list gets it: whether it is [open] and what it shows. */
class StudioView(
    val open: Boolean,
    val state: StudioState?,
    val onOpen: () -> Unit,
    val onClosed: () -> Unit,
    /** Opens the page "What is running" of the settings. */
    val onDetails: () -> Unit,
)

/**
 * The view on [controller]'s readings, which are made only while it is open: at once, then every
 * second (SPEC-studio-view 7). It stays open across a turn of the screen.
 */
@Composable
fun rememberStudioView(
    controller: StudioController,
    onTop: Boolean,
    onDetails: () -> Unit,
): StudioView {
    var open by rememberSaveable { mutableStateOf(false) }
    val state by controller.state.collectAsState()
    LaunchedEffect(open, onTop) { if (open && onTop) controller.follow() }
    FollowWhile(open && onTop, action = controller::follow)
    return StudioView(
        open && onTop,
        state,
        onOpen = {
            controller.open()
            open = true
        },
        onClosed = { open = false },
        onDetails,
    )
}

/** What the status card says now, with the service's [progress] for the states it says itself. */
class StudioCard(val state: StatusCardState?, val progress: ProgressCard?)

/** What the taps in the view do; each but [onCancel] closes the view first. */
class StudioTaps(
    val onClosed: () -> Unit,
    val onSong: (Uri) -> Unit,
    val onDetails: () -> Unit,
    val onWorkNow: () -> Unit,
    val onLookThrough: () -> Unit,
    val onTryAgain: () -> Unit,
    val onCancel: () -> Unit,
)

/** The view as a sheet from the bottom edge (SPEC-studio-view 2). */
@Composable
fun StudioSheet(
    card: StudioCard,
    studio: StudioState?,
    thumbnails: ThumbnailLoader,
    taps: StudioTaps,
) {
    var then by remember { mutableStateOf<(() -> Unit)?>(null) }
    val window = LocalWindowInfo.current.containerSize.height
    val lowest = with(LocalDensity.current) { (window * LOWEST_SHARE).toDp() }
    val kept = remember { KeptHeight() }
    TiggidySheet(
        onClosed = {
            taps.onClosed()
            then?.invoke()
        },
    ) { close ->
        val first = { action: () -> Unit ->
            then = action
            close()
        }
        Column(
            Modifier.heightIn(min = lowest)
                .verticalScroll(rememberScrollState())
                .keeps(kept)
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            StudioBody(
                card,
                studio,
                thumbnails,
                StudioTaps(
                    onClosed = taps.onClosed,
                    onSong = { uri -> first { taps.onSong(uri) } },
                    onDetails = { first(taps.onDetails) },
                    onWorkNow = { first(taps.onWorkNow) },
                    onLookThrough = { first(taps.onLookThrough) },
                    onTryAgain = { first(taps.onTryAgain) },
                    onCancel = taps.onCancel,
                ),
            )
        }
    }
}

/**
 * The sheet's least share of the window: more than the half it opens to, so that a reading that
 * makes it higher does not send it to another place (SPEC-studio-view 8).
 */
private const val LOWEST_SHARE = 0.6f

/**
 * The greatest height a place has had at its width: with [keeps], what stands below it does not
 * move when there is less to show (SPEC-studio-view 9).
 */
private class KeptHeight {
    private var width = 0
    private var height = 0

    fun with(width: Int, height: Int): Int {
        this.height = if (width == this.width) maxOf(this.height, height) else height
        this.width = width
        return this.height
    }
}

private fun Modifier.keeps(kept: KeptHeight): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val height = kept.with(constraints.maxWidth, placeable.height)
    layout(placeable.width, constraints.constrainHeight(height)) { placeable.place(0, 0) }
}

/** What stands in the view, by the state the card has now (SPEC-studio-view 2 to 6). */
@Composable
fun StudioBody(
    card: StudioCard,
    studio: StudioState?,
    thumbnails: ThumbnailLoader,
    taps: StudioTaps,
) {
    val state = card.state
    val service =
        card.progress?.takeIf {
            state == StatusCardState.Timing || state == StatusCardState.Listening
        }
    val atWork = state is StatusCardState.Working || service != null
    val waitsForCharger = state as? StatusCardState.WaitingForCharger
    val waitsForNetwork =
        (state as? StatusCardState.WaitingForNetwork)
            ?: studio?.recent?.network?.takeIf { waitsForCharger != null }
    val words = state?.let { wordsOf(it) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val waits = waitsForCharger != null || waitsForNetwork != null
        Title(
            when {
                atWork -> stringResource(R.string.studio_title)
                waits || words == null -> stringResource(R.string.tile_running_none)
                else -> words.title
            },
        )
        if (service != null) {
            Sentence(service.sentence())
        } else if (!waits && words != null) {
            Sentence(words.sentence)
        }
        if (state is StatusCardState.Working) {
            WorkingBar(state, MaterialTheme.colorScheme.primary)
        }
        if (service != null && service.total > 0) {
            val share = StatusCardState.Working(service.done, service.total)
            WorkingBar(share, MaterialTheme.colorScheme.primary)
        }
        if (atWork) {
            if (studio == null) Reading() else InHand(studio.work, thumbnails, taps.onSong)
        }
        if (service != null) CancelButton(taps.onCancel)
        if (waits) {
            Missing(waitsForNetwork, waitsForCharger)
        }
        words?.button?.let { WaitButton(it, taps) }
        if (studio == null && !atWork) Reading()
        Recent(studio?.recent, thumbnails, taps.onSong)
        Details(taps.onDetails)
    }
}

/** The card's own words for [state]. */
@Composable
private fun wordsOf(state: StatusCardState): StatusText? {
    val context = LocalContext.current
    return statusText(LocalResources.current, state) { at ->
        DateFormat.getTimeFormat(context).format(Date(at))
    }
}

@Composable
private fun ProgressCard.sentence() =
    stringResource(
        if (kind == AligningKind.HEARING) R.string.list_hearing_title
        else R.string.list_progress_title,
        n,
        m,
    )

@Composable
private fun Title(text: String) {
    Text(
        text,
        Modifier.semantics { heading() },
        color = MaterialTheme.colorScheme.primary,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight(800),
    )
}

@Composable
private fun Sentence(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    )
}

@Composable
private fun Heading(@StringRes text: Int) {
    Text(
        stringResource(text),
        Modifier.padding(top = 10.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.primary,
        fontSize = 17.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight(720),
    )
}

/** The place of what is still read; a reading that takes long shows the record. */
@Composable
private fun Reading() {
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LATE_MS)
        late = true
    }
    Box(Modifier.fillMaxWidth().height(320.dp), Alignment.Center) { if (late) TiggidyLoading(null) }
}

/** From here on a reading is long: a record that only flashes up would be a jump of its own. */
private const val LATE_MS = 300L

/** The song in hand with its steps, and what comes next. */
@Composable
private fun InHand(work: StudioWork, thumbnails: ThumbnailLoader, onSong: (Uri) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val kept = remember { KeptHeight() }
    work.current?.let { now ->
        Column(
            Modifier.padding(top = 6.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.primaryContainer)
                .animateContentSize()
                .keeps(kept),
        ) {
            SongLine(
                now.song,
                line = null,
                thumbnails,
                onClick = { onSong(now.song.uri) },
                color = colors.onPrimaryContainer,
                cover = 64.dp,
            )
            if (now.steps.isNotEmpty()) {
                Column(
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((step, how) in now.steps) StepLine(step, how)
                }
            }
        }
    }
    val more =
        if (work.more > 0) pluralStringResource(R.plurals.studio_more, work.more, work.more)
        else null
    if (work.next.isEmpty() && more == null) return
    Heading(R.string.studio_next)
    SongList(work.next.map { it to null }, thumbnails, onSong, more = more)
}

/** Stops the service, as the button of its card does. */
@Composable
private fun CancelButton(onCancel: () -> Unit) {
    OutlinedButton(
        onClick = onCancel,
        Modifier.padding(top = 4.dp).fillMaxWidth().heightIn(min = 52.dp),
    ) {
        Text(
            stringResource(R.string.list_cancel),
            fontSize = 16.sp,
            fontWeight = FontWeight(650),
        )
    }
}

/** The way to the page that says all of it. */
@Composable
private fun Details(onDetails: () -> Unit) {
    val color = MaterialTheme.colorScheme.primary
    Row(
        Modifier.padding(top = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onDetails)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.studio_details),
            Modifier.weight(1f),
            color = color,
            fontSize = 16.sp,
            fontWeight = FontWeight(700),
        )
        OpensArrow(color)
    }
}

/** One step of the song in hand: a sign and what it says in words. */
@Composable
private fun StepLine(step: WorkStep, state: StepState) {
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    val stands = state == StepState.RUNNING || state == StepState.FOUND
    Row(
        Modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StepSign(state)
        Text(
            stepWords(step, state),
            color = if (stands) color else color.copy(alpha = QUIET),
            fontSize = 15.sp,
            lineHeight = 21.sp,
            fontWeight = if (state == StepState.RUNNING) FontWeight(700) else null,
        )
    }
}

/**
 * A tick on a disc for what was found, a turning record for what runs, an empty ring for the rest.
 */
@Composable
internal fun StepSign(state: StepState) {
    val colors = MaterialTheme.colorScheme
    val size = Modifier.size(20.dp)
    when (state) {
        StepState.RUNNING -> TiggidyLoading(null, size = 20.dp)
        StepState.FOUND ->
            Box(size.background(colors.primary, CircleShape), Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    Modifier.size(14.dp),
                    tint = colors.onPrimary,
                )
            }
        StepState.PLANNED,
        StepState.NOTHING,
        StepState.LATER,
        StepState.NO_NETWORK ->
            Box(size.border(1.5.dp, colors.primary.copy(alpha = QUIET), CircleShape))
    }
}

/** How strong a step is drawn that did not bring anything, or not yet. */
private const val QUIET = 0.75f

@Composable
private fun stepWords(step: WorkStep, state: StepState): String =
    when (state) {
        StepState.PLANNED -> stepName(step)
        StepState.RUNNING -> stringResource(runningWords(step), stepName(step))
        StepState.FOUND -> stringResource(foundWords(step), stepName(step))
        StepState.NOTHING -> stringResource(R.string.studio_step_nothing, stepName(step))
        StepState.LATER -> stringResource(R.string.studio_step_later, stepName(step))
        StepState.NO_NETWORK -> stringResource(R.string.studio_step_network, stepName(step))
    }

@Composable
private fun stepName(step: WorkStep): String =
    asLabel(
        stringResource(
            when (step) {
                WorkStep.QUALITY -> R.string.bar_item_quality
                WorkStep.BPM -> R.string.bar_item_bpm
                WorkStep.LOUDNESS -> R.string.bar_item_loudness
                WorkStep.MOOD -> R.string.bar_item_mood
                WorkStep.LYRICS -> R.string.studio_lyrics
                WorkStep.TAGS -> R.string.studio_tags
                WorkStep.COVER -> R.string.bar_item_cover
                WorkStep.GENRE -> R.string.bar_item_subgenre
                WorkStep.SAVE -> R.string.studio_save_now
            },
        ),
        screenLocale,
    )

/** What is said while [step] runs; the measurements share one text that names them. */
@StringRes
private fun runningWords(step: WorkStep): Int =
    when (step) {
        WorkStep.QUALITY,
        WorkStep.BPM,
        WorkStep.LOUDNESS -> R.string.studio_measuring
        WorkStep.MOOD -> R.string.studio_mood_now
        WorkStep.LYRICS -> R.string.studio_lyrics_now
        WorkStep.TAGS -> R.string.studio_tags_now
        WorkStep.COVER -> R.string.studio_cover_now
        WorkStep.GENRE -> R.string.studio_genre_now
        WorkStep.SAVE -> R.string.studio_save_now
    }

@StringRes
private fun foundWords(step: WorkStep): Int =
    when (step) {
        WorkStep.QUALITY,
        WorkStep.BPM,
        WorkStep.LOUDNESS -> R.string.studio_measured
        WorkStep.MOOD -> R.string.studio_mood_done
        WorkStep.LYRICS -> R.string.studio_lyrics_done
        WorkStep.TAGS -> R.string.studio_tags_done
        WorkStep.COVER -> R.string.studio_cover_done
        WorkStep.GENRE -> R.string.studio_genre_done
        WorkStep.SAVE -> R.string.studio_save_now
    }

/** What has to be there before the app goes on, each in the words of its card. */
@Composable
private fun Missing(
    network: StatusCardState.WaitingForNetwork?,
    charger: StatusCardState.WaitingForCharger?,
) {
    Heading(R.string.studio_missing)
    val rows = listOfNotNull(network, charger)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { index, wait ->
            MissingLine(
                if (wait === charger) R.drawable.ic_setup_battery else R.drawable.ic_setup_network,
                stringResource(
                    when {
                        wait === charger -> R.string.status_details_charger
                        network?.offline == true -> R.string.studio_internet
                        else -> R.string.studio_wifi
                    },
                ),
                wordsOf(wait)?.sentence.orEmpty(),
                segmentedShape(index, rows.size, outer = 24.dp),
            )
        }
    }
}

@Composable
private fun MissingLine(@DrawableRes sign: Int, name: String, line: String, shape: Shape) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceContainerHigh)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.size(44.dp).background(colors.primaryContainer, CircleShape),
            Alignment.Center,
        ) {
            Icon(
                painterResource(sign),
                contentDescription = null,
                Modifier.size(22.dp),
                tint = colors.onPrimaryContainer,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                name,
                color = colors.onSurface,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight(650),
            )
            Text(
                line,
                color = colors.onSurfaceVariant,
                fontSize = 14.sp,
                lineHeight = 19.sp,
            )
        }
    }
}

/** The card's own button, with the same words. */
@Composable
private fun WaitButton(button: StatusButton, taps: StudioTaps) {
    Button(
        onClick =
            when (button) {
                StatusButton.WORK_NOW -> taps.onWorkNow
                StatusButton.LOOK_THROUGH -> taps.onLookThrough
                StatusButton.TRY_AGAIN -> taps.onTryAgain
            },
        Modifier.padding(top = 4.dp).fillMaxWidth().heightIn(min = 52.dp),
    ) {
        Text(
            stringResource(
                when (button) {
                    StatusButton.WORK_NOW -> R.string.status_work_now
                    StatusButton.LOOK_THROUGH -> R.string.list_sugg_look
                    StatusButton.TRY_AGAIN -> R.string.list_grants_try_again
                },
            ),
            fontSize = 16.sp,
            fontWeight = FontWeight(650),
        )
    }
}

/** The songs that were in hand last and what became of them. */
@Composable
private fun Recent(recent: StudioRecent?, thumbnails: ThumbnailLoader, onSong: (Uri) -> Unit) {
    if (recent == null || recent.songs.isEmpty()) return
    Heading(if (recent.justNow) R.string.studio_finished else R.string.studio_changed_last)
    SongList(recent.songs.map { it.song to it.result.words() }, thumbnails, onSong, arrow = true)
}

@Composable
private fun StudioResult.words(): String =
    when (this) {
        is StudioResult.Changed -> changedWords(body)
        StudioResult.Unchanged -> stringResource(R.string.studio_unchanged)
        StudioResult.Suggested -> stringResource(R.string.studio_suggested)
    }

/** The [songs] as one block; [more] is its last row: how many there are behind them. */
@Composable
private fun SongList(
    songs: List<Pair<StudioSong, String?>>,
    thumbnails: ThumbnailLoader,
    onSong: (Uri) -> Unit,
    more: String? = null,
    arrow: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val rows = songs.size + if (more == null) 0 else 1
    val row = { index: Int ->
        Modifier.fillMaxWidth()
            .clip(segmentedShape(index, rows, outer = 24.dp))
            .background(colors.surfaceContainerHigh)
    }
    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        songs.forEachIndexed { index, (song, line) ->
            Box(row(index)) {
                SongLine(song, line, thumbnails, onClick = { onSong(song.uri) }, arrow = arrow)
            }
        }
        if (more != null) {
            Text(
                more,
                row(rows - 1).padding(horizontal = 16.dp, vertical = 16.dp),
                color = colors.onSurface,
                fontSize = 15.sp,
                lineHeight = 21.sp,
            )
        }
    }
}

/** A song that a tap opens: its cover, its name, its artist and a [line] of its own. */
@Composable
private fun SongLine(
    song: StudioSong,
    line: String?,
    thumbnails: ThumbnailLoader,
    onClick: () -> Unit,
    color: Color = MaterialTheme.colorScheme.onSurface,
    cover: Dp = 44.dp,
    arrow: Boolean = false,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SmallCover(song.thumbnail, thumbnails, size = cover)
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                color = color,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight(650),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            for (text in listOfNotNull(song.artist, line)) {
                Text(
                    text,
                    color = color.copy(alpha = QUIET),
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (arrow) OpensArrow(color)
    }
}
