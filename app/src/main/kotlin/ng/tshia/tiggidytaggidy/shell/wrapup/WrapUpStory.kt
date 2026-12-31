package ng.tshia.tiggidytaggidy.shell.wrapup

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber

/** The tag of the pages, for tests. */
const val WRAP_UP_TAG = "wrap-up"

/** What the pages ask of whoever shows them. */
class WrapUpTaps(
    val onClose: () -> Unit = {},
    /** A picture of the page on screen is asked for. */
    val onShare: () -> Unit = {},
    val onRelease: (ReleaseNumber) -> Unit = {},
    /** Another page came on screen. */
    val onPage: (WrapPage) -> Unit = {},
)

/** How the pages go on: with movement, and by themselves. */
data class WrapUpPace(
    /** False with the system's "Remove animations". */
    val moves: Boolean = true,
    /** False while a screen reader is on. */
    val byItself: Boolean = true,
    /** The app is in the background, or something lies over the pages. */
    val stopped: Boolean = false,
)

/**
 * The pages of [up], one at a time over the whole screen (SPEC-wrap-up 7, 10; the drawing is
 * `docs/drawings/release15/wrap-up.html`). They go on by themselves; a finger held on them stops
 * them, a tap goes on or back. [insets] keeps their texts clear of the system's bars.
 */
@Composable
internal fun WrapUpStory(
    up: WrapUp,
    stops: List<TourStop>,
    words: WrapWords,
    pace: WrapUpPace,
    taps: WrapUpTaps,
    moodWord: @Composable (String) -> String,
    modifier: Modifier = Modifier,
    insets: Modifier = Modifier,
    first: Int = 0,
) {
    val pages = up.pages
    var index by rememberSaveable { mutableIntStateOf(first) }
    val at = index.coerceIn(pages.indices)
    val clock = remember(pace.moves) { StoryClock(pace.moves) }
    var held by remember { mutableStateOf(false) }
    val now by rememberUpdatedState(taps)
    fun go(to: Int) {
        if (to !in pages.indices || to == at) return
        index = to
        clock.turned()
    }
    val goOn by rememberUpdatedState { go(at + 1) }
    val goBack by rememberUpdatedState { go(at - 1) }
    val byItself = pace.byItself && at < pages.lastIndex
    LaunchedEffect(pages[at]) { now.onPage(pages[at]) }
    LaunchedEffect(clock, pace, held, at) {
        if (!clock.moves || pace.stopped || held) return@LaunchedEffect
        var last = -1L
        while (true) {
            withInfiniteAnimationFrameNanos { frame ->
                val ms = frame / NANOS_A_MS
                if (last >= 0) clock.tick(ms - last)
                last = ms
            }
            if (byItself && clock.over) goOn()
        }
    }
    val look = lookOf(pages[at])
    val place = stringResource(R.string.wrap_page_of, at + 1, pages.size)
    val next = stringResource(R.string.wrap_next)
    val previous = stringResource(R.string.wrap_previous)
    Box(
        modifier
            .fillMaxSize()
            .testTag(WRAP_UP_TAG)
            .wrapGround(look, clock)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        held = true
                        tryAwaitRelease()
                        held = false
                    },
                    // A long press only holds.
                    onLongPress = {},
                    onTap = { if (it.x < size.width * BACK_PART) goBack() else goOn() },
                )
            }
            .semantics {
                paneTitle = place
                isTraversalGroup = true
                customActions = buildList {
                    if (at < pages.lastIndex) {
                        add(CustomAccessibilityAction(next) { goOn().let { true } })
                    }
                    if (at > 0) {
                        add(CustomAccessibilityAction(previous) { goBack().let { true } })
                    }
                }
            }
            .then(insets),
        contentAlignment = Alignment.TopCenter,
    ) {
        PictureSize {
            key(at) {
                Page(pages[at], up, stops, WrapScene(clock, words, look), taps, moodWord)
            }
            Progress(at, pages.size, look, clock, byItself)
        }
        // Not in the picture: a finger does not get smaller on a low screen.
        val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
        Buttons(look, taps, Modifier.align(Alignment.TopEnd).windowInsetsPadding(sides))
    }
}

/**
 * A page is one picture, drawn for a screen of 412 by [TALL] dp: on a lower or a narrower one all
 * of it is smaller, and its letters grow with the phone's setting only so far (SPEC-wrap-up 11).
 */
@Composable
internal fun PictureSize(
    tallest: Float = TALL,
    largest: Float = 1f,
    widest: Int = WIDEST,
    content: @Composable BoxScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val density = LocalDensity.current
        val letters = density.fontScale.coerceIn(1f, LARGEST_LETTERS)
        val tall = tallest * (1 + (letters - 1) * TALLER)
        val fits = minOf(maxWidth.value / WIDE, maxHeight.value / tall, largest)
        CompositionLocalProvider(LocalDensity provides Density(density.density * fits, letters)) {
            Box(Modifier.fillMaxHeight().widthIn(max = widest.dp).fillMaxWidth()) { content() }
        }
    }
}

@Composable
internal fun Page(
    page: WrapPage,
    up: WrapUp,
    stops: List<TourStop>,
    scene: WrapScene,
    taps: WrapUpTaps,
    moodWord: @Composable (String) -> String,
) {
    when (page) {
        WrapPage.OPENING -> OpeningPage(up, scene)
        WrapPage.NEW_SONGS -> up.newSongs?.let { NewSongsPage(it, scene) }
        WrapPage.HOURS -> up.hours?.let { HoursPage(it, scene) }
        WrapPage.ACTS -> up.acts?.let { ActsPage(it, scene) }
        WrapPage.SOUND -> up.sound?.let { SoundPage(it, scene, moodWord) }
        WrapPage.PULSE -> up.pulse?.let { PulsePage(it, scene) }
        WrapPage.DECADES -> up.decades?.let { DecadesPage(it, scene) }
        WrapPage.STUDIO -> up.studio?.let { StudioPage(it, scene) }
        WrapPage.TOUR -> TourPage(stops, scene, taps.onRelease)
        WrapPage.FINALE -> FinalePage(up, scene, taps.onClose, taps.onShare)
    }
}

/** One line per page: over, running, or to come. */
@Composable
private fun Progress(at: Int, of: Int, look: WrapLook, clock: StoryClock, runs: Boolean) {
    Canvas(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp).height(4.dp)) {
        val gap = 4.dp.toPx()
        val wide = (size.width - gap * (of - 1)) / of
        val round = CornerRadius(size.height / 2)
        for (i in 0 until of) {
            val from = Offset(i * (wide + gap), 0f)
            drawRoundRect(look.ink.copy(alpha = 0.28f), from, Size(wide, size.height), round)
            val done = if (i < at || i == at && !(runs && clock.moves)) 1f else clock.share
            if (i <= at) {
                drawRoundRect(look.ink, from, Size(wide * done, size.height), round)
            }
        }
    }
}

/** Share and close, at the top of every page. */
@Composable
private fun Buttons(look: WrapLook, taps: WrapUpTaps, modifier: Modifier) =
    Row(modifier.padding(top = 28.dp, end = 10.dp)) {
        Sign(stringResource(R.string.wrap_share), taps.onShare) { share(look.ink) }
        Sign(stringResource(R.string.dialog_close), taps.onClose) {
            cross(look.ink, 8.dp.toPx(), 1)
            cross(look.ink, 8.dp.toPx(), -1)
        }
    }

@Composable
private fun Sign(spoken: String, onClick: () -> Unit, draw: DrawScope.() -> Unit) =
    Canvas(
        Modifier.size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = spoken },
        draw,
    )

/** Three dots, one joined to two, as Android's own sign for sharing. */
private fun DrawScope.share(ink: Color) {
    val from = center + Offset(-7.dp.toPx(), 0f)
    for (to in listOf(-8, 8).map { center + Offset(6.dp.toPx(), it.dp.toPx()) }) {
        drawLine(ink, from, to, 2.5.dp.toPx())
        drawCircle(ink, 4.dp.toPx(), to)
    }
    drawCircle(ink, 4.dp.toPx(), from)
}

private fun DrawScope.cross(
    ink: Color,
    arm: Float,
    way: Int,
) =
    drawLine(
        ink,
        center + Offset(-arm, -arm * way),
        center + Offset(arm, arm * way),
        3.dp.toPx(),
        StrokeCap.Round,
    )

private const val NANOS_A_MS = 1_000_000L

/** The left part of the screen whose tap goes back. */
private const val BACK_PART = 0.33f
private const val WIDE = 412f
private const val TALL = 780f

/** How much taller a page has to be for larger letters. */
private const val TALLER = 0.7f
private const val WIDEST = 520
private const val LARGEST_LETTERS = 1.3f
