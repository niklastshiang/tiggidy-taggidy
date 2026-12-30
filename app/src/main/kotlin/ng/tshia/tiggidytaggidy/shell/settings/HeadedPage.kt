package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.ScreenTop

/** The tag of the picture at a page's head, for tests. */
const val PAGE_PICTURE_TAG = "page-picture"

/** The head's height at the top of its page, and how small it gets. */
private val HeadHeight = 200.dp
internal val SmallHeadHeight = 84.dp

/** In a window lower than this the small head would take the room the settings need. */
private val LowWindow = 480.dp
private val HeadPadding = 12.dp
private val SmallHeadPadding = 6.dp

/** More room for the bar, whose segments run a wave beyond its height. */
private val SmallBarPadding = 16.dp
private val EdgeFade = 16.dp

/** What is left of the name in the head when this share of the way is behind it: nothing. */
private const val NAME_GONE = 0.5f

/**
 * How far the head of a page is folded (SPEC-lively-look 4a). [scrolled] is how far the page's
 * content is scrolled, in px; the first [room] px of it fold the head, the rest scrolls below it.
 */
@Stable
internal class HeadFold(private val scrolled: () -> Int) {
    /** What the head can fold away; known once the head is measured. */
    var room by mutableIntStateOf(0)

    /** 0 with the head at its full height, 1 when it is as small as it gets. */
    val share: Float
        get() = if (room <= 0) 0f else (scrolled().toFloat() / room).coerceIn(0f, 1f)

    /** How far the content is scrolled below the small head, in px. */
    val under: Int
        get() = (scrolled() - room).coerceAtLeast(0)
}

/** The empty room at the top of a page's content, over which the head lies while it is large. */
internal fun Modifier.headRoom(fold: HeadFold): Modifier = layout { measurable, constraints ->
    val placed = measurable.measure(Constraints.fixed(constraints.minWidth, fold.room))
    layout(placed.width, placed.height) { placed.place(0, 0) }
}

/**
 * A page of the settings with the way back, the name of [place] and its [drawing] at the top. They
 * stay there; when [content] is scrolled, the head shrinks first, as far as the content comes up,
 * and the content then leaves below it. [content] scrolls with [scroll], fills its room and begins
 * with a [headRoom]. The head can be dragged as well.
 */
@Composable
internal fun HeadedPage(
    place: SettingsPlace,
    onBack: () -> Unit,
    drawing: Drawing,
    seen: Seen,
    scroll: ScrollableState,
    fold: HeadFold,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val background = MaterialTheme.colorScheme.background
    val density = LocalDensity.current
    val low = LocalWindowInfo.current.containerSize.height < with(density) { LowWindow.toPx() }
    val least = with(density) { if (low) 0 else SmallHeadHeight.roundToPx() }
    val drags = Modifier.scrollable(scroll, Orientation.Vertical, reverseDirection = true)
    Layout(
        content = {
            Box(
                Modifier.drawWithContent {
                    drawContent()
                    val fade = EdgeFade.toPx()
                    val strength = (fold.under / fade).coerceAtMost(1f)
                    if (strength > 0f) {
                        val edge = background.copy(alpha = strength)
                        drawRect(
                            Brush.verticalGradient(
                                listOf(edge, background.copy(alpha = 0f)),
                                endY = fade,
                            ),
                            size = size.copy(height = fade),
                        )
                    }
                },
            ) {
                content()
            }
            Box(drags.padding(horizontal = 12.dp)) {
                ScreenTop(stringResource(place.title), onBack, PageTitleSteps)
            }
            PageHead(
                place,
                drawing,
                seen,
                fold,
                least,
                Modifier.padding(horizontal = 12.dp).then(drags),
            )
        },
        modifier.fillMaxSize(),
    ) { (rows, bar, head), constraints ->
        val wide = Constraints.fixedWidth(constraints.maxWidth)
        val top = bar.measure(wide)
        // Before the content: it says how much room the content leaves for it.
        val picture = head.measure(wide)
        val from = top.height + least
        val below = (constraints.maxHeight - from).coerceAtLeast(0)
        val list = rows.measure(Constraints.fixed(constraints.maxWidth, below))
        layout(constraints.maxWidth, constraints.maxHeight) {
            list.place(0, from)
            top.place(0, 0)
            picture.place(0, top.height)
        }
    }
}

/**
 * The head of the page of [place]: its picture, [drawing], larger than on the tile it grew from.
 * That of "About" also names the app and its version. It is as high as [fold] says, down to [least]
 * px; the picture shrinks with it, the name fades.
 */
@Composable
private fun PageHead(
    place: SettingsPlace,
    drawing: Drawing,
    seen: Seen,
    fold: HeadFold,
    least: Int,
    modifier: Modifier = Modifier,
) {
    val landing = Modifier.tilePictureLanding(place).then(seen.place)
    Layout(
        content = {
            when (place) {
                SettingsPlace.BAR -> Picture(drawing, landing.fillMaxWidth().height(80.dp))
                SettingsPlace.ABOUT -> {
                    Picture(drawing, landing.size(320.dp, 124.dp))
                    AppName()
                }
                else -> Picture(drawing, landing.size(320.dp, 160.dp))
            }
        },
        modifier
            .tileLanding(place, drawing)
            .clip(RoundedCornerShape(HeadCorner))
            .background(place.container(MaterialTheme.colorScheme))
            .testTag(PAGE_PICTURE_TAG)
            .padding(horizontal = 18.dp),
    ) { parts, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placed = parts.map { it.measure(loose) }
        val inner = placed.sumOf { it.height }
        val full = maxOf(HeadHeight.roundToPx(), inner + 2 * HeadPadding.roundToPx())
        fold.room = (full - least).coerceAtLeast(0)
        val height = lerp(full, minOf(least, full), fold.share)
        layout(constraints.maxWidth, height) {
            val picture = placed.first()
            val share = fold.share
            val edge = if (place == SettingsPlace.BAR) SmallBarPadding else SmallHeadPadding
            val small = (least - 2 * edge.roundToPx()).coerceAtLeast(0)
            val scale = lerp(1f, minOf(1f, small / picture.height.toFloat()), share)
            val top = (full - inner) / 2
            // The picture goes from its place above the name to the middle of the small head.
            val middle = lerp(top + picture.height / 2f, least / 2f, share)
            picture.placeWithLayer(0, 0) {
                translationX = (constraints.maxWidth - picture.width) / 2f
                translationY = middle - picture.height / 2f
                scaleX = scale
                scaleY = scale
            }
            placed.getOrNull(1)?.let { name ->
                name.placeWithLayer(
                    (constraints.maxWidth - name.width) / 2,
                    top + picture.height,
                ) {
                    alpha = 1f - (share / NAME_GONE).coerceAtMost(1f)
                }
            }
        }
    }
}

/**
 * The picture of [place] as large as at the head of its page, for a screen that is not that page:
 * it neither folds nor grows from a tile. It moves while the screen is [onTop].
 */
@Composable
internal fun StandingHead(
    place: SettingsPlace,
    onTop: Boolean,
    drawing: @Composable (beat: () -> Beat) -> Drawing,
) {
    val seen = rememberSeen(rememberBeats(onTop))
    Box(
        Modifier.fillMaxWidth()
            .height(HeadHeight)
            .clip(RoundedCornerShape(HeadCorner))
            .background(place.container(MaterialTheme.colorScheme))
            .testTag(PAGE_PICTURE_TAG),
        Alignment.Center,
    ) {
        Picture(drawing(seen.beat), seen.place.size(320.dp, 160.dp))
    }
}

/** The app's name and version; they come in when the tile has landed. */
@Composable
private fun AppName() {
    val flight = LocalTileFlight.current
    val seen by
        animateFloatAsState(
            if (flight?.hides(SettingsPlace.ABOUT) == true) 0f else 1f,
            MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "name",
        )
    Column(
        Modifier.padding(top = 6.dp).graphicsLayer { alpha = seen },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.app_name),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 20.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            stringResource(R.string.tile_about_version, BuildConfig.VERSION_NAME),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
    }
}

/** The head's room as the first part of a page's content. */
@Composable internal fun HeadRoom(fold: HeadFold) = Spacer(Modifier.headRoom(fold))

@Composable
internal fun rememberHeadFold(scrolled: () -> Int): HeadFold = remember { HeadFold(scrolled) }
