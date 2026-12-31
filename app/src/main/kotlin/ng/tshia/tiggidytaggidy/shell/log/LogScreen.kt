package ng.tshia.tiggidytaggidy.shell.log

import android.net.Uri
import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Date
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.duplicates.Whereabouts
import ng.tshia.tiggidytaggidy.shell.BarCounts
import ng.tshia.tiggidytaggidy.shell.BarRoom
import ng.tshia.tiggidytaggidy.shell.ComesToFrontEffect
import ng.tshia.tiggidytaggidy.shell.Place
import ng.tshia.tiggidytaggidy.shell.PlacesBar
import ng.tshia.tiggidytaggidy.shell.list.ThumbnailLoader
import ng.tshia.tiggidytaggidy.shell.list.text
import ng.tshia.tiggidytaggidy.shell.parts.AppButton
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.CardBody
import ng.tshia.tiggidytaggidy.shell.parts.CardItem
import ng.tshia.tiggidytaggidy.shell.parts.CardSide
import ng.tshia.tiggidytaggidy.shell.parts.HeroText
import ng.tshia.tiggidytaggidy.shell.parts.UndoCardTexts
import ng.tshia.tiggidytaggidy.shell.parts.asLabel
import ng.tshia.tiggidytaggidy.shell.parts.screenLocale
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape
import ng.tshia.tiggidytaggidy.shell.wrapup.WrapUpCard
import ng.tshia.tiggidytaggidy.shell.wrapup.WrapUpOffer

/** The tag of one entry of the log, for tests. */
const val LOG_ENTRY_TAG = "log-entry"

/**
 * The log as the app shows it: read each time it comes to the front, and at the end of a run while
 * it is [onTop] (SPEC-settings-tiles 18).
 */
@Composable
fun LogRoute(
    controller: LogController,
    thumbnails: ThumbnailLoader,
    onOpenSong: (Uri) -> Unit,
    onTop: Boolean,
    counts: BarCounts,
    onPlace: (Place) -> Unit,
    onBringBack: (Uri) -> Unit = {},
    bringBackFailed: Boolean = false,
    /** The card of the Wrap-Up; null: there is none. */
    wrapUp: WrapUpOffer? = null,
) {
    ComesToFrontEffect(onTop) { controller.reload() }
    LaunchedEffect(controller, onTop) { if (onTop) controller.follow() }
    val state by controller.state.collectAsState()
    LogScreen(
        state,
        thumbnails,
        onOpenSong,
        counts,
        onPlace,
        onTop,
        onBringBack,
        bringBackFailed,
        wrapUp,
    )
}

/**
 * What the app changed, by day, newest first (SPEC-settings-tiles 15; `docs/drawings/release9/`).
 * [state] null: not read yet, only the title and the bar are drawn.
 */
@Composable
fun LogScreen(
    state: LogState?,
    thumbnails: ThumbnailLoader,
    onOpenSong: (Uri) -> Unit,
    counts: BarCounts = BarCounts(),
    onPlace: (Place) -> Unit = {},
    onTop: Boolean = true,
    onBringBack: (Uri) -> Unit = {},
    bringBackFailed: Boolean = false,
    wrapUp: WrapUpOffer? = null,
) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = BarRoom)) {
            item(key = "head") { Head() }
            wrapUp?.let { item(key = "wrap-up") { WrapUpCard(it) } }
            if (state == null) return@LazyColumn
            if (bringBackFailed) {
                item(key = "failed") { Note(stringResource(R.string.duplicates_failed)) }
            }
            if (state.unreadable) {
                item(key = "unreadable") { Note(stringResource(R.string.log_unreadable)) }
            } else if (state.days.isEmpty()) {
                item(key = "none") { Note(stringResource(R.string.log_none)) }
            }
            for (day in state.days) {
                item(key = "day:${day.label}") { DayHeader(day) }
                val rows = day.rows
                itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
                    val shape = segmentedShape(index, rows.size)
                    when (row) {
                        is LogRow.Change -> Entry(row.entry, thumbnails, shape, onOpenSong)
                        is LogRow.Trash -> TrashedEntry(row.file, shape, onBringBack)
                    }
                }
            }
            if (state.more) {
                item(key = "more") {
                    Note(pluralStringResource(R.plurals.log_more, LOG_LIMIT, LOG_LIMIT))
                }
            }
        }
        PlacesBar(Place.LOG, counts, onPlace, onTop)
    }
}

@Composable
private fun Head() {
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp)) {
        HeroText(stringResource(R.string.place_log))
        Text(
            stringResource(R.string.log_sub),
            Modifier.padding(top = 6.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 15.sp,
            lineHeight = 21.sp,
        )
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    )
}

@Composable
private fun DayHeader(day: LogDay) {
    Text(
        day.label.text(),
        Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp).semantics {
            heading()
        },
        color = MaterialTheme.colorScheme.primary,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight(720),
    )
}

private val LogRow.key: Any
    get() =
        when (this) {
            is LogRow.Change -> entry.step.id
            is LogRow.Trash -> "trash:${file.uri}"
        }

/**
 * A duplicate file in the trash: what it was, when it went, and its way back while there is one.
 */
@Composable
private fun TrashedEntry(file: LogTrashed, shape: Shape, onBringBack: (Uri) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    Column(
        Modifier.padding(horizontal = 12.dp, vertical = 1.5.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceContainer)
            .testTag(LOG_ENTRY_TAG)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            file.title,
            color = colors.onSurface,
            fontSize = 16.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight(600),
        )
        val time = DateFormat.getTimeFormat(context).format(Date(file.at))
        Text(
            listOfNotNull(file.artist?.takeIf { it.isNotBlank() }, time).joinToString(" · "),
            color = colors.onSurfaceVariant,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
        Text(
            stringResource(R.string.log_trashed, file.path),
            color = colors.onSurface,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
        when (file.where) {
            Whereabouts.IN_TRASH -> {
                val spoken = stringResource(R.string.log_trash_back_song, file.title)
                AppButton(
                    stringResource(R.string.log_trash_back),
                    { onBringBack(file.uri) },
                    ButtonWeight.LEVEL,
                    Modifier.semantics { contentDescription = spoken },
                )
            }
            Whereabouts.GONE ->
                Text(
                    stringResource(R.string.log_trash_gone),
                    color = colors.onSurfaceVariant,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
            // Nothing is claimed of a file the system cannot tell about.
            Whereabouts.THERE,
            Whereabouts.UNKNOWN -> Unit
        }
    }
}

/** One write: the song, the time, and what became of what; a tap opens the song. */
@Composable
private fun Entry(
    entry: LogEntry,
    thumbnails: ThumbnailLoader,
    shape: Shape,
    onOpenSong: (Uri) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 1.5.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceContainer)
            .then(
                // Read as one, with or without something to open.
                if (!entry.opens) Modifier.semantics(mergeDescendants = true) {}
                else Modifier.clickable(role = Role.Button) { onOpenSong(entry.step.uri) },
            )
            .testTag(LOG_ENTRY_TAG)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SmallCover(entry.thumbnail, thumbnails)
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    entry.title ?: stringResource(R.string.last_run_row_gone),
                    Modifier.weight(1f),
                    color = if (entry.opens) colors.onSurface else colors.onSurfaceVariant,
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight(600),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    DateFormat.getTimeFormat(context).format(Date(entry.step.at)),
                    color = colors.onSurfaceVariant,
                    fontSize = 13.sp,
                    lineHeight = 21.sp,
                )
            }
            entry.artist?.let {
                Text(
                    it,
                    color = colors.onSurfaceVariant,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Changes(entry.step.body)
        }
    }
}

@Composable
private fun Changes(body: CardBody) {
    val resources = LocalResources.current
    when (body) {
        is CardBody.Items -> for (item in body.items) Change(item)
        else ->
            Text(
                UndoCardTexts.note(resources, body).orEmpty(),
                Modifier.padding(top = 5.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
    }
}

/** "Name before → after"; a side before that was not read is left out, never guessed. */
@Composable
private fun Change(item: CardItem) {
    val resources = LocalResources.current
    val after = UndoCardTexts.side(resources, item.item, item.after)
    val words =
        if (item.before == CardSide.NotRead) after
        else
            stringResource(
                R.string.log_change,
                UndoCardTexts.side(resources, item.item, item.before),
                after,
            )
    val name = asLabel(stringResource(item.name), screenLocale)
    val primary = MaterialTheme.colorScheme.primary
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = primary, fontWeight = FontWeight(650))) { append(name) }
            append(' ')
            append(words)
        },
        Modifier.padding(top = 5.dp),
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The song's cover as it is now, or a note where it has none or is gone. */
@Composable
internal fun SmallCover(
    name: String?,
    loader: ThumbnailLoader,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
) {
    val image by produceState<ImageBitmap?>(null, name) { value = name?.let { loader.load(it) } }
    val shape = RoundedCornerShape(14.dp)
    val shown = image
    if (shown != null) {
        Image(
            shown,
            contentDescription = null,
            modifier.size(size).clip(shape),
            contentScale = ContentScale.Crop,
        )
        return
    }
    val ground: Color = MaterialTheme.colorScheme.surfaceContainerHigh
    Box(modifier.size(size).background(ground, shape), Alignment.Center) {
        Icon(
            painterResource(R.drawable.ic_setup_music),
            contentDescription = null,
            Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
