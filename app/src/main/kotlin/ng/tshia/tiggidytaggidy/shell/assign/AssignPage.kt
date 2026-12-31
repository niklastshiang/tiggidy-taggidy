package ng.tshia.tiggidytaggidy.shell.assign

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.AssignMatch
import ng.tshia.tiggidytaggidy.shell.parts.NameAndLine
import ng.tshia.tiggidytaggidy.shell.parts.ScreenTop
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape
import ng.tshia.tiggidytaggidy.shell.song.formatDuration

/** What the owner does on the page. The first two get what is typed: title and artist. */
class AssignActions(
    val search: (String, String) -> Unit,
    val useName: (String, String) -> Unit,
    val pick: (AssignMatch) -> Unit,
    val unpick: () -> Unit,
    val tick: (AssignItem, Boolean) -> Unit,
    val use: () -> Unit,
    val back: () -> Unit,
)

/** The page "Assign song" on [controller]; it closes itself once something is used. */
@Composable
fun AssignRoute(
    controller: AssignController,
    onBack: () -> Unit,
    onUsed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState()
    BackHandler(state?.picked != null, controller::unpick)
    AssignPage(
        state,
        AssignActions(
            search = controller::search,
            useName = { title, artist -> if (controller.useName(title, artist)) onUsed() },
            pick = controller::pick,
            unpick = controller::unpick,
            tick = controller::tick,
            use = { if (controller.use()) onUsed() },
            back = onBack,
        ),
        modifier,
    )
}

/** The tag of the page's list, for tests. */
const val ASSIGN_TAG = "assign"

/**
 * The page on which the owner says which song it is (SPEC-assign; `docs/drawings/release9/`): title
 * and artist to search with, the matches and "Use only the name", or, for a picked match, what
 * would be written, with a tick each.
 */
@Composable
fun AssignPage(state: AssignState?, actions: AssignActions, modifier: Modifier = Modifier) {
    val start = state?.start
    var title by rememberSaveable(start?.title) { mutableStateOf(start?.title.orEmpty()) }
    var artist by rememberSaveable(start?.artist) { mutableStateOf(start?.artist.orEmpty()) }
    val picked = state?.picked
    Column(modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).testTag(ASSIGN_TAG),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            item { ScreenTop(stringResource(R.string.assign_title), actions.back) }
            if (state != null && picked != null) {
                chosen(state, picked, actions)
            } else if (state != null) {
                item {
                    Fields(title, artist, { title = it }, { artist = it }) {
                        actions.search(title, artist)
                    }
                }
                found(state, actions)
                if (state.search is AssignSearch.Answer || state.search is AssignSearch.Failed) {
                    item {
                        OnlyTheName(title.isNotBlank() && artist.isNotBlank()) {
                            actions.useName(title, artist)
                        }
                    }
                }
            }
        }
        if (picked != null) Foot(state.changes.any { it.ticked }, actions)
    }
}

@Composable
private fun Fields(
    title: String,
    artist: String,
    onTitle: (String) -> Unit,
    onArtist: (String) -> Unit,
    onSearch: () -> Unit,
) {
    val focus = LocalFocusManager.current
    val search = {
        if (title.isNotBlank()) {
            focus.clearFocus()
            onSearch()
        }
    }
    val keys = KeyboardOptions(imeAction = ImeAction.Search)
    val pressed = KeyboardActions(onSearch = { search() })
    Column(
        Modifier.padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            title,
            onTitle,
            Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.assign_field_title)) },
            singleLine = true,
            keyboardOptions = keys,
            keyboardActions = pressed,
        )
        OutlinedTextField(
            artist,
            onArtist,
            Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.assign_field_artist)) },
            singleLine = true,
            keyboardOptions = keys,
            keyboardActions = pressed,
        )
        Button(
            search,
            Modifier.align(Alignment.End).heightIn(min = 48.dp),
            enabled = title.isNotBlank(),
        ) {
            Icon(painterResource(R.drawable.ic_search), null, Modifier.size(20.dp))
            ButtonText(stringResource(R.string.assign_search), Modifier.padding(start = 8.dp))
        }
    }
}

/** What stands where the matches will be while they are looked for. */
@Composable
internal fun SearchRuns() =
    Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() }

/** What the search came to: the matches, or why there are none. */
private fun LazyListScope.found(state: AssignState, actions: AssignActions) {
    when (val search = state.search) {
        AssignSearch.None -> Unit
        AssignSearch.Running -> item { SearchRuns() }
        AssignSearch.Failed -> item { Said(stringResource(R.string.assign_failed), loud = true) }
        is AssignSearch.Answer -> {
            val matches = search.matches
            item {
                Said(
                    if (matches.isEmpty()) stringResource(R.string.assign_none)
                    else pluralStringResource(R.plurals.assign_found, matches.size, matches.size),
                )
            }
            itemsIndexed(matches) { index, match ->
                Match(state, match, segmentedShape(index, matches.size)) { actions.pick(match) }
            }
        }
    }
}

@Composable
private fun Match(state: AssignState, match: AssignMatch, shape: Shape, onPick: () -> Unit) {
    val apart = match.secondsLonger(state.song.durationMs)
    // With large letters the title needs the room beside the front for itself.
    val beside = LocalDensity.current.fontScale <= 1.3f
    Line(shape, Modifier.clickable(role = Role.Button, onClick = onPick)) {
        Front(state.coverOf(match)?.picture, 56.dp)
        Column(Modifier.weight(1f)) {
            NameAndLine(match.identity.title, match.identity.artist)
            match.album()?.let { Small(it) }
            if (!beside) Length(match, apart, TextAlign.Start)
        }
        if (beside)
            Column(horizontalAlignment = Alignment.End) { Length(match, apart, TextAlign.End) }
    }
}

/** How long the match is, and under it how it differs from the file ([apart], in seconds). */
@Composable
private fun Length(match: AssignMatch, apart: Int?, align: TextAlign) {
    val colors = MaterialTheme.colorScheme
    val length = match.lengthMs ?: return
    Small(formatDuration(length.toLong()), align = align)
    if (apart != null) {
        val color = if (apart == 0) colors.primary else colors.onSurfaceVariant
        Small(apart.lengthText(), color, align)
    }
}

/** The match's album and year; null when MusicBrainz has no release for it. */
private fun AssignMatch.album(): String? =
    identity.release?.let { listOfNotNull(it.title, it.year?.toString()).joinToString(" · ") }

/** "Same length", or how much longer or shorter than the file. */
@Composable
private fun Int.lengthText(): String =
    when {
        this == 0 -> stringResource(R.string.assign_same_length)
        this > 0 -> stringResource(R.string.assign_longer, this)
        else -> stringResource(R.string.assign_shorter, abs(this))
    }

@Composable
private fun OnlyTheName(works: Boolean, onUse: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.padding(top = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(colors.surfaceContainer)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        NameAndLine(
            stringResource(R.string.assign_name_title),
            stringResource(R.string.assign_name_text),
        )
        OutlinedButton(onUse, Modifier.heightIn(min = 48.dp), enabled = works) {
            ButtonText(stringResource(R.string.assign_name_use))
        }
    }
}

/** The picked match and what it would write. */
private fun LazyListScope.chosen(state: AssignState, match: AssignMatch, actions: AssignActions) {
    val changes = state.changes
    item { Picked(state, match) }
    item {
        Said(
            stringResource(
                if (changes.isEmpty()) R.string.assign_nothing else R.string.assign_writes,
            ),
        )
    }
    itemsIndexed(changes, { _, change -> change.item }) { index, change ->
        Change(change, segmentedShape(index, changes.size)) { actions.tick(change.item, it) }
    }
    item {
        Text(
            stringResource(R.string.assign_hint),
            Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
}

@Composable
private fun Picked(state: AssignState, match: AssignMatch) {
    val colors = MaterialTheme.colorScheme
    val apart = match.secondsLonger(state.song.durationMs)
    val about = listOfNotNull(match.album(), apart?.lengthText()).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(colors.primaryContainer)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Front(state.coverOf(match)?.picture, 84.dp)
        Column(Modifier.weight(1f)) {
            Text(
                match.identity.title,
                color = colors.onPrimaryContainer,
                fontSize = 21.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight(650),
            )
            Text(match.identity.artist, color = colors.onPrimaryContainer, fontSize = 16.sp)
            if (about.isNotEmpty()) Small(about, colors.onPrimaryContainer)
        }
    }
}

@Composable
private fun Change(change: AssignChange, shape: Shape, onTick: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val cover = change.item == AssignItem.COVER
    val before =
        when {
            cover && change.before == null -> stringResource(R.string.assign_no_cover)
            cover -> stringResource(R.string.assign_old_cover)
            else -> change.before ?: stringResource(R.string.assign_empty)
        }
    val after = if (cover) stringResource(R.string.assign_cover_of, change.after) else change.after
    Line(
        shape,
        Modifier.toggleable(change.ticked, role = Role.Checkbox, onValueChange = onTick),
    ) {
        Checkbox(change.ticked, onCheckedChange = null)
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(change.item.label()),
                color = colors.onSurface,
                fontSize = 17.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight(550),
            )
            Text(
                buildAnnotatedString {
                    append("$before → ")
                    withStyle(SpanStyle(color = colors.onSurface)) { append(after) }
                },
                color = colors.onSurfaceVariant,
                fontSize = 14.sp,
                lineHeight = 19.sp,
            )
        }
    }
}

private fun AssignItem.label(): Int =
    when (this) {
        AssignItem.TITLE -> R.string.assign_field_title
        AssignItem.ARTIST -> R.string.assign_field_artist
        AssignItem.ALBUM -> R.string.assign_album
        AssignItem.YEAR -> R.string.assign_year
        AssignItem.TRACK -> R.string.assign_track
        AssignItem.COVER -> R.string.assign_cover
    }

@Composable
private fun Foot(works: Boolean, actions: AssignActions) {
    val room = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
    val another: @Composable (Modifier) -> Unit = { modifier ->
        OutlinedButton(actions.unpick, modifier.heightIn(min = 56.dp)) {
            ButtonText(stringResource(R.string.assign_another))
        }
    }
    val use: @Composable (Modifier) -> Unit = { modifier ->
        Button(actions.use, modifier.heightIn(min = 56.dp), enabled = works) {
            ButtonText(stringResource(R.string.assign_use))
        }
    }
    // With large letters the two names no longer fit side by side.
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(room, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            use(Modifier.fillMaxWidth())
            another(Modifier.fillMaxWidth())
        }
    } else {
        Row(room, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            another(Modifier.weight(1f))
            use(Modifier.weight(1f))
        }
    }
}

/** One row of a group on its own surface; [modifier] is what a tap on it does. */
@Composable
private fun Line(shape: Shape, modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .then(modifier)
            .heightIn(min = 66.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** A match's front; a plain tile until it is there, and when there is none. */
@Composable
private fun Front(picture: ImageBitmap?, size: Dp) {
    Box(
        Modifier.size(size)
            .clip(RoundedCornerShape(size / 4))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        if (picture != null) {
            Image(
                picture,
                contentDescription = null,
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

/** The heading over what a search or a match came to, spoken when it appears. */
@Composable
private fun Said(text: String, loud: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Text(
        text,
        Modifier.padding(start = 8.dp, end = 8.dp, top = 18.dp, bottom = 8.dp).semantics {
            liveRegion = LiveRegionMode.Polite
        },
        color = if (loud) colors.error else colors.primary,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight(650),
    )
}

@Composable
private fun Small(
    text: String,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    align: TextAlign = TextAlign.Start,
) {
    Text(text, color = color, fontSize = 13.sp, lineHeight = 18.sp, textAlign = align)
}

@Composable
private fun ButtonText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier,
        fontSize = 15.sp,
        fontWeight = FontWeight(650),
        textAlign = TextAlign.Center,
    )
}
