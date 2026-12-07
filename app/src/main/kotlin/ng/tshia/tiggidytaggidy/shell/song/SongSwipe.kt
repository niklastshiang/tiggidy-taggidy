package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.URLEncoder
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.cover.ArchiveNote
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.Pictures
import ng.tshia.tiggidytaggidy.shell.parts.TiggidyLoading
import ng.tshia.tiggidytaggidy.shell.theme.LocalTiggidyColors

/** What the cover swipe reports; the real ones are the [SongController]'s and the route's. */
class SwipeActions(
    /** The owner began to swipe: the candidates are loaded now (SPEC-cover 12). */
    val start: () -> Unit = {},
    /** The pager settled on a page, once the candidates are there. */
    val settle: (Int) -> Unit = {},
    /** The button "Picture from file". */
    val pick: () -> Unit = {},
    /** The button "Search on COV", with its address. */
    val openCov: (String) -> Unit = {},
)

/**
 * The pager over the cover: before the first swipe the file's cover and a page that loads; then one
 * page per candidate.
 */
@Composable
internal fun rememberCoverPager(swipe: SwipeView?): PagerState {
    val pages by rememberUpdatedState(swipe)
    return rememberPagerState { pages?.pages?.size ?: 2 }
}

/**
 * What the pager knows page [index] by: a page that moves when others come in stays the one shown.
 */
internal fun SwipeView?.keyOf(index: Int): Any =
    when (this?.pages?.getOrNull(index)?.candidate) {
        is Candidate.OwnPicture -> "own"
        else -> index
    }

/** Asks for the candidates at the first swipe and reports each page the pager settles on. */
@Composable
internal fun SwipeEffects(pager: PagerState, swipe: SwipeView?, actions: SwipeActions) {
    val loaded by rememberUpdatedState(swipe != null)
    LaunchedEffect(pager) {
        snapshotFlow { pager.isScrollInProgress }.first { it }
        actions.start()
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage to loaded }
            .distinctUntilChanged()
            .collect { (page, there) -> if (there) actions.settle(page) }
    }
    // A picked picture is shown at once: in the frame it comes in, so that no frame shows the page
    // before with the new page's dots. Saved, so that the view built again (a rotation, back from
    // the
    // browser) does not go to it once more; a controller that knows no pick starts over.
    var followed by rememberSaveable { mutableIntStateOf(0) }
    SideEffect {
        val picks = swipe?.picks ?: 0
        if (swipe != null && picks > followed) pager.requestScrollToPage(swipe.pages.lastIndex)
        followed = picks
    }
}

/** A page after the first: a candidate's picture, or the page that loads. */
@Composable
internal fun SwipeSheet(page: SwipePage?) {
    Box(
        Modifier.fillMaxSize()
            .clip(RoundedCornerShape(bottomStart = CoverCorner, bottomEnd = CoverCorner))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (page == null) TiggidyLoading(stringResource(R.string.song_swipe_loading))
        else
            page.image?.let {
                Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
    }
}

/**
 * Under the cover: where the page shown is from and its size, one line each so that what follows
 * stays in its place, and the pager's dots when there is more than one page.
 */
@Composable
internal fun SwipeLabel(state: SongState, swipe: SwipeView?, current: Int) {
    val (from, size) = labelOf(state, swipe?.pages?.getOrNull(current), current)
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                from,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight(650),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                size.orEmpty(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        swipe?.pages?.size?.takeIf { it > 1 }?.let { Dots(it, current) }
    }
}

/** The two ways to a cover by hand: a picture from a file, and COV in the browser (12). */
@Composable
internal fun CoverButtons(tags: SongTagsView, actions: SwipeActions) {
    Row(
        Modifier.fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 12.dp)
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val place = Modifier.weight(1f).fillMaxHeight()
        CoverButton(
            R.drawable.ic_swipe_picture,
            stringResource(R.string.song_swipe_pick),
            actions.pick,
            place,
        )
        CoverButton(
            R.drawable.ic_swipe_search,
            stringResource(R.string.song_swipe_cov),
            { actions.openCov(covAddress(tags.artist, tags.album)) },
            place,
            leavesApp = true,
        )
    }
}

@Composable
private fun CoverButton(
    icon: Int,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    leavesApp: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Button(
        onClick,
        modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(24.dp),
        colors = ButtonDefaults.buttonColors(colors.primaryContainer, colors.onPrimaryContainer),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp))
        Text(
            text,
            Modifier.weight(1f, fill = false).padding(horizontal = 8.dp),
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight(650),
        )
        if (leavesApp) {
            Icon(
                painterResource(R.drawable.ic_open_page),
                contentDescription = null,
                Modifier.size(16.dp),
            )
        }
    }
}

/**
 * Under the buttons: that the cover shown is used on leaving; then how to go on after COV, or why
 * the archive's covers are missing.
 */
@Composable
internal fun SwipeLines(swipe: SwipeView?, current: Int, covOpened: Boolean) {
    val colors = MaterialTheme.colorScheme
    if (swipe?.pages?.getOrNull(current)?.candidate != null) {
        Line(
            R.drawable.ic_swipe_leave,
            stringResource(R.string.song_swipe_used),
            colors.primary,
            colors.onPrimary,
        )
    }
    if (covOpened) {
        Line(
            R.drawable.ic_swipe_return,
            stringResource(R.string.song_swipe_cov_back),
            colors.surfaceContainerHigh,
            colors.onSurface,
        )
        return
    }
    swipe?.note?.let { note ->
        val tiggidy = LocalTiggidyColors.current
        Line(
            R.drawable.ic_fact_none,
            stringResource(
                when (note) {
                    ArchiveNote.OFFLINE -> R.string.song_swipe_offline
                    ArchiveNote.NOT_RECOGNISED -> R.string.song_swipe_not_recognised
                },
            ),
            tiggidy.gapContainer,
            tiggidy.onGapContainer,
        )
    }
}

@Composable
private fun Line(icon: Int, text: String, ground: Color, ink: Color) {
    Row(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)
            .fillMaxWidth()
            .background(ground, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp), tint = ink)
        Text(
            text,
            color = ink,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight(600),
        )
    }
}

@Composable
private fun Dots(count: Int, current: Int) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(R.string.song_swipe_dots, current + 1, count)
    Row(
        Modifier.height(22.dp).semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            Box(
                Modifier.width(if (i == current) 22.dp else 8.dp)
                    .height(8.dp)
                    .background(if (i == current) colors.primary else colors.outline, CircleShape),
            )
        }
    }
}

/** The page's name and its second line. */
@Composable
private fun labelOf(state: SongState, page: SwipePage?, current: Int): Pair<String, String?> {
    if (current == 0) {
        return stringResource(R.string.song_swipe_in_file) to
            (state.coverSize?.let { stringResource(R.string.song_cover_size, it.width, it.height) }
                ?: if (state.hasCover) null else stringResource(R.string.song_swipe_no_cover))
    }
    return when (val candidate = page?.candidate) {
        null -> stringResource(R.string.song_swipe_loading) to null
        is Candidate.BeforeApp -> stringResource(R.string.song_swipe_before) to page.size.sizeLine()
        is Candidate.OwnPicture ->
            stringResource(R.string.song_swipe_own) to
                page.size?.let {
                    val line = stringResource(R.string.song_cover_size, it.width, it.height)
                    if (maxOf(it.width, it.height) > Pictures.MAX_SIDE) {
                        stringResource(R.string.song_swipe_own_large, line)
                    } else {
                        line
                    }
                }
        is Candidate.FromArchive -> {
            val name =
                listOfNotNull(candidate.title, candidate.year?.toString()).joinToString(" · ")
            (if (candidate.compilation) stringResource(R.string.song_swipe_compilation, name)
            else name) to stringResource(R.string.song_swipe_archive)
        }
        is Candidate.InFile -> stringResource(R.string.song_swipe_in_file) to page.size.sizeLine()
    }
}

@Composable
private fun CoverSize?.sizeLine(): String? =
    this?.let { stringResource(R.string.song_cover_size, it.width, it.height) }

/** COV's address with the artist and the album filled in (its query parameters, 2026-12-06). */
internal fun covAddress(artist: String?, album: String?): String {
    val fields =
        listOf("artist" to artist, "album" to album).filterNot { it.second.isNullOrBlank() }
    val query =
        fields.joinToString("&") { (name, value) ->
            "$name=${URLEncoder.encode(value, Charsets.UTF_8)}"
        }
    return "https://$COV_HOST/" + if (query.isEmpty()) "" else "?$query"
}

private const val COV_HOST = "covers.musichoarders.xyz"
