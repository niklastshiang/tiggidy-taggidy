package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.URLEncoder
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.cover.ArchiveNote
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.shell.parts.CookieShape
import ng.tshia.tiggidytaggidy.shell.parts.TiggidyLoading
import ng.tshia.tiggidytaggidy.shell.parts.motionAllowed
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
 * The pager over the cover: before the first swipe the file's cover and a page that loads, then one
 * page per candidate; after them the end ([EndSheet]).
 */
@Composable
internal fun rememberCoverPager(swipe: SwipeView?): PagerState {
    val pages by rememberUpdatedState(swipe)
    return rememberPagerState { pages.end + 1 }
}

/** The index of the pager's last page, the end with the two ways by hand. */
internal val SwipeView?.end: Int
    get() = this?.pages?.size ?: 2

/**
 * What the pager knows page [index] by: a page that moves when others come in stays the one shown.
 */
internal fun SwipeView?.keyOf(index: Int): Any =
    when {
        index == end -> "end"
        this?.pages?.getOrNull(index)?.candidate is Candidate.OwnPicture -> "own"
        else -> index
    }

/** The page that loads before the candidates are there; the first of them takes its place. */
internal const val LOADING_PAGE = 1

/**
 * Asks for the candidates at the first swipe and reports each page the owner chose by going to it.
 * [offered] says that the cover on [LOADING_PAGE] came in by itself: it is not chosen until the
 * owner taps it or comes back to it (SPEC-cover 13). [searching] turns true when the candidates are
 * asked for; the view keeps it, so that a rotation during the search keeps its sign.
 */
@Composable
internal fun SwipeEffects(
    pager: PagerState,
    swipe: SwipeView?,
    actions: SwipeActions,
    offered: MutableState<Boolean>,
    searching: MutableState<Boolean> = remember { mutableStateOf(false) },
) {
    val shown by rememberUpdatedState(swipe)
    LaunchedEffect(pager) {
        snapshotFlow { pager.isScrollInProgress }.first { it }
        searching.value = true
        actions.start()
    }
    LaunchedEffect(pager) {
        // Once the pager rests elsewhere, the owner's next way to that page is a choice.
        snapshotFlow {
            when {
                shown == null -> true
                !pager.isScrollInProgress && pager.settledPage != LOADING_PAGE -> false
                else -> null
            }
        }
            .filterNotNull()
            .collect { offered.value = it }
    }
    LaunchedEffect(pager) {
        // The end and a cover that came in by itself choose nothing: the file's cover stays.
        snapshotFlow {
            shown?.let {
                val page = pager.settledPage
                if (page >= it.end || page == LOADING_PAGE && offered.value) 0 else page
            }
        }
            .distinctUntilChanged()
            .collect { page -> if (page != null) actions.settle(page) }
    }
    // A picked picture is shown at once: in the frame it comes in, so that no frame shows the page
    // before with the new page's dots. Saved, so that the view built again (a rotation, back from
    // the
    // browser) does not go to it once more; a controller that knows no pick starts over.
    var followed by rememberSaveable { mutableIntStateOf(0) }
    SideEffect {
        val picks = swipe?.picks ?: 0
        if (swipe != null && picks > followed) {
            pager.requestScrollToPage(swipe.pages.lastIndex)
            offered.value = false
        }
        followed = picks
    }
}

/**
 * A page after the first: a candidate's picture, or the page that loads. [onChoose] is the tap on a
 * cover that is not chosen yet, null when there is nothing to choose.
 */
@Composable
internal fun SwipeSheet(page: SwipePage?, onChoose: (() -> Unit)?) {
    Box(
        Modifier.fillMaxSize()
            .clip(RoundedCornerShape(bottomStart = CoverCorner, bottomEnd = CoverCorner))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(
                if (onChoose == null) Modifier
                else
                    Modifier.clickable(
                        onClickLabel = stringResource(R.string.song_swipe_choose),
                        onClick = onChoose,
                    ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (page == null) TiggidyLoading(stringResource(R.string.song_swipe_loading))
        else
            page.image?.let {
                Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
    }
}

/** Lets the last cover, page [index], stop with its right quarter in view when the end comes in. */
internal fun Modifier.peeking(pager: PagerState, index: Int, end: Int): Modifier =
    if (index != end - 1) this
    else
        graphicsLayer {
            val gone = pager.currentPage - index + pager.currentPageOffsetFraction
            translationX = size.width * PEEK * gone.coerceIn(0f, 1f)
        }

/**
 * The end of the swipe: the two ways to a cover by hand, two tiles in the middle of the place
 * beside what is left of the last cover, clear of the status bar ([topInset] high).
 */
@Composable
internal fun EndSheet(tags: SongTagsView, actions: SwipeActions, topInset: Dp) {
    Row(
        Modifier.fillMaxSize().padding(top = topInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.weight(PEEK))
        Column(
            Modifier.weight(1 - PEEK).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CoverTile(
                R.drawable.ic_swipe_picture,
                stringResource(R.string.song_swipe_pick),
                actions.pick,
            )
            CoverTile(
                R.drawable.ic_swipe_search,
                stringResource(R.string.song_swipe_cov),
                { actions.openCov(covAddress(tags.artist, tags.album)) },
                leavesApp = true,
            )
        }
    }
}

/**
 * Under the cover: where the page shown is from and its size, one line each so that what follows
 * stays in its place, and the pager's signs; [searching]: the candidates are being looked for.
 */
@Composable
internal fun SwipeLabel(
    state: SongState,
    swipe: SwipeView?,
    current: Int,
    searching: Boolean = false,
) {
    val (from, size) = labelOf(state, swipe, current)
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
        Dots(swipe.signs(searching), current)
    }
}

@Composable
private fun CoverTile(
    icon: Int,
    text: String,
    onClick: () -> Unit,
    leavesApp: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Button(
        onClick,
        Modifier.fillMaxWidth().heightIn(min = 132.dp),
        shape = RoundedCornerShape(36.dp),
        colors = ButtonDefaults.buttonColors(colors.primaryContainer, colors.onPrimaryContainer),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 16.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(painterResource(icon), contentDescription = null, Modifier.size(36.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text,
                    Modifier.weight(1f, fill = false),
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight(720),
                    textAlign = TextAlign.Center,
                )
                if (leavesApp) {
                    Icon(
                        painterResource(R.drawable.ic_open_page),
                        contentDescription = null,
                        Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/**
 * Under the cover: that the one shown is used on leaving, or, while it is only [offered], how to
 * choose it; then how to go on after COV, or why the archive's covers are missing.
 */
@Composable
internal fun SwipeLines(swipe: SwipeView?, current: Int, offered: Boolean, covOpened: Boolean) {
    val colors = MaterialTheme.colorScheme
    if (swipe?.pages?.getOrNull(current)?.candidate != null) {
        if (current == LOADING_PAGE && offered) {
            Line(
                R.drawable.ic_swipe_picture,
                stringResource(R.string.song_swipe_tap),
                colors.surfaceContainerHigh,
                colors.onSurface,
            )
        } else {
            Line(
                R.drawable.ic_swipe_leave,
                stringResource(R.string.song_swipe_used),
                colors.primary,
                colors.onPrimary,
            )
        }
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
                    ArchiveNote.UNREACHABLE -> R.string.song_swipe_unreachable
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

/** What a page's sign under the cover says it is (SPEC-cover 12, from release 5 on). */
internal enum class PageSign {
    /** A cover: a dot, the long bar while it is shown. */
    COVER,

    /** The page that loads, before the first swipe: a small magnifier. */
    LOOKING,

    /** The page that loads while the candidates are looked for: the moving loading shape. */
    LOADING,

    /** The end with the two ways by hand: a "+", on a filled circle while it is shown. */
    END,
}

/**
 * One sign per page of the pager. The page that loads is there only until the candidates are
 * ([LOADING_PAGE]); then each cover found has its dot, and with none found the end follows the
 * file's cover.
 */
internal fun SwipeView?.signs(searching: Boolean): List<PageSign> =
    List(end + 1) { index ->
        when {
            index == end -> PageSign.END
            this == null && index == LOADING_PAGE ->
                if (searching) PageSign.LOADING else PageSign.LOOKING
            else -> PageSign.COVER
        }
    }

/** The pager's signs in a row 22 dp high, which a screen reader reads as one ("2 of 5"). */
@Composable
internal fun Dots(signs: List<PageSign>, current: Int) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(R.string.song_swipe_dots, current + 1, signs.size)
    val moving = motionAllowed(LocalContext.current)
    Row(
        Modifier.height(22.dp).semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        signs.forEachIndexed { i, sign ->
            val shown = i == current
            val ink = if (shown) colors.primary else colors.outline
            when (sign) {
                PageSign.COVER ->
                    Box(
                        Modifier.testTag(SIGN_COVER)
                            .width(if (shown) 22.dp else 8.dp)
                            .height(8.dp)
                            .background(ink, CircleShape),
                    )
                PageSign.LOOKING ->
                    Icon(
                        painterResource(R.drawable.ic_swipe_search),
                        contentDescription = null,
                        Modifier.testTag(SIGN_LOOKING).size(14.dp),
                        tint = ink,
                    )
                PageSign.LOADING ->
                    // With animations removed the shape stands still (SPEC-expressive-look 7).
                    if (moving) {
                        TiggidyLoading(null, Modifier.testTag(SIGN_LOADING), 18.dp, ink)
                    } else {
                        Box(Modifier.testTag(SIGN_STILL).size(14.dp).background(ink, CookieShape()))
                    }
                PageSign.END ->
                    if (shown) {
                        Box(
                            Modifier.testTag(SIGN_END_SHOWN)
                                .size(18.dp)
                                .background(colors.primary, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_swipe_more),
                                contentDescription = null,
                                Modifier.size(12.dp),
                                tint = colors.onPrimary,
                            )
                        }
                    } else {
                        Icon(
                            painterResource(R.drawable.ic_swipe_more),
                            contentDescription = null,
                            Modifier.testTag(SIGN_END).size(14.dp),
                            tint = ink,
                        )
                    }
            }
        }
    }
}

/** The page's name and its second line. */
@Composable
private fun labelOf(state: SongState, swipe: SwipeView?, current: Int): Pair<String, String?> {
    if (current == swipe.end) {
        val stays = if (state.hasCover) R.string.song_swipe_stays else R.string.song_swipe_no_cover
        return stringResource(R.string.song_swipe_end) to stringResource(stays)
    }
    val page = swipe?.pages?.getOrNull(current)
    if (current == 0) {
        return stringResource(R.string.song_swipe_in_file) to
            (state.coverSize?.let { stringResource(R.string.song_cover_size, it.width, it.height) }
                ?: if (state.hasCover) null else stringResource(R.string.song_swipe_no_cover))
    }
    val limit = swipe?.limit?.toInt()
    return when (val candidate = page?.candidate) {
        null -> stringResource(R.string.song_swipe_loading) to null
        is Candidate.BeforeApp -> stringResource(R.string.song_swipe_before) to page.size.sizeLine()
        is Candidate.OwnPicture ->
            stringResource(R.string.song_swipe_own) to
                page.size?.let {
                    val line = stringResource(R.string.song_cover_size, it.width, it.height)
                    if (limit != null && maxOf(it.width, it.height) > limit) {
                        stringResource(R.string.song_swipe_own_large, line, limit)
                    } else {
                        line
                    }
                }
        is Candidate.Earlier -> stringResource(R.string.song_swipe_earlier) to page.size.sizeLine()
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

/** The part of the last cover that stays in view at the end. */
private const val PEEK = 0.25f

private const val COV_HOST = "covers.musichoarders.xyz"

/** The test tags of the signs under the cover, one per page (SPEC-cover 12, from release 5 on). */
internal const val SIGN_COVER = "sign_cover"
internal const val SIGN_LOOKING = "sign_looking"
internal const val SIGN_LOADING = "sign_loading"
internal const val SIGN_STILL = "sign_still"
internal const val SIGN_END = "sign_end"
internal const val SIGN_END_SHOWN = "sign_end_shown"
