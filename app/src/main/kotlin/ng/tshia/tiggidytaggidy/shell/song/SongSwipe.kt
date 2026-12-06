package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
    /** The tile "Pick a picture from a file". */
    val pick: () -> Unit = {},
    /** The tile "Search covers on COV", with its address. */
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
}

/** A page after the first: a candidate's picture, a tile, or the page that loads. */
@Composable
internal fun SwipeSheet(page: SwipePage?, actions: SwipeActions) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxSize()
            .background(
                colors.surfaceContainerHigh,
                RoundedCornerShape(bottomStart = CoverCorner, bottomEnd = CoverCorner),
            ),
        contentAlignment = Alignment.Center,
    ) {
        val candidate = page?.candidate
        when {
            page == null -> {
                val looking = stringResource(R.string.song_swipe_loading)
                TiggidyLoading(looking)
            }
            page.image != null -> Picture(page.image)
            candidate == Candidate.PickPicture ->
                Tile(
                    R.drawable.ic_swipe_picture,
                    stringResource(R.string.song_swipe_pick),
                    null,
                    RoundedCornerShape(32.dp),
                    actions.pick,
                )
            candidate is Candidate.SearchCov ->
                Tile(
                    R.drawable.ic_swipe_search,
                    stringResource(R.string.song_swipe_cov),
                    COV_HOST,
                    CircleShape,
                ) {
                    actions.openCov(covAddress(candidate))
                }
        }
    }
}

@Composable
private fun Picture(image: ImageBitmap) {
    Image(
        image,
        contentDescription = null,
        Modifier.fillMaxSize()
            .background(
                MaterialTheme.colorScheme.surfaceContainerHigh,
                RoundedCornerShape(bottomStart = CoverCorner, bottomEnd = CoverCorner),
            ),
        contentScale = ContentScale.Crop,
    )
}

@Composable
private fun Tile(
    icon: Int,
    title: String,
    host: String?,
    shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(96.dp).background(colors.primaryContainer, shape), Alignment.Center) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                Modifier.size(44.dp),
                tint = colors.onPrimaryContainer,
            )
        }
        Text(
            title,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight(750),
            textAlign = TextAlign.Center,
        )
        host?.let {
            Text(it, color = colors.onSurfaceVariant, fontSize = 15.sp, lineHeight = 20.sp)
        }
    }
}

/**
 * Under the cover: where the page shown is from and its size, and the pager's dots once the
 * candidates are there; then the line when the archive's are missing.
 */
@Composable
internal fun SwipeLabel(state: SongState, swipe: SwipeView?, current: Int) {
    val colors = MaterialTheme.colorScheme
    val page = swipe?.pages?.getOrNull(current)
    val (from, size) = labelOf(state, page, current)
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(from, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight(650))
            size?.let {
                Text(it, color = colors.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp)
            }
        }
        swipe?.let { Dots(it.pages.size, current) }
    }
    if (current != 0 && page?.candidate?.isPicture == true) {
        Row(
            Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)
                .fillMaxWidth()
                .background(colors.primary, RoundedCornerShape(20.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.ic_swipe_leave),
                contentDescription = null,
                Modifier.size(20.dp),
                tint = colors.onPrimary,
            )
            Text(
                stringResource(R.string.song_swipe_used),
                color = colors.onPrimary,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight(600),
            )
        }
    }
    swipe?.note?.let { note ->
        val tiggidy = LocalTiggidyColors.current
        Row(
            Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)
                .fillMaxWidth()
                .background(tiggidy.gapContainer, RoundedCornerShape(20.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.ic_fact_none),
                contentDescription = null,
                Modifier.size(20.dp),
                tint = tiggidy.onGapContainer,
            )
            Text(
                stringResource(
                    when (note) {
                        ArchiveNote.OFFLINE -> R.string.song_swipe_offline
                        ArchiveNote.NOT_RECOGNISED -> R.string.song_swipe_not_recognised
                    },
                ),
                color = tiggidy.onGapContainer,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight(600),
            )
        }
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
        Candidate.PickPicture ->
            stringResource(R.string.song_swipe_own) to stringResource(R.string.song_swipe_pick_text)
        is Candidate.SearchCov ->
            stringResource(R.string.song_swipe_cov_short) to
                if (candidate.artist != null && candidate.album != null) {
                    stringResource(R.string.song_swipe_cov_text, candidate.artist, candidate.album)
                } else {
                    stringResource(R.string.song_swipe_cov_text_plain)
                }
        is Candidate.InFile -> stringResource(R.string.song_swipe_in_file) to page.size.sizeLine()
    }
}

@Composable
private fun CoverSize?.sizeLine(): String? =
    this?.let { stringResource(R.string.song_cover_size, it.width, it.height) }

/** COV's address with the artist and the album filled in (its query parameters, 2026-12-06). */
internal fun covAddress(cov: Candidate.SearchCov): String {
    val fields = listOfNotNull(cov.artist?.let { "artist" to it }, cov.album?.let { "album" to it })
    val query =
        fields.joinToString("&") { (name, value) ->
            "$name=${URLEncoder.encode(value, Charsets.UTF_8)}"
        }
    return "https://$COV_HOST/" + if (query.isEmpty()) "" else "?$query"
}

private const val COV_HOST = "covers.musichoarders.xyz"
