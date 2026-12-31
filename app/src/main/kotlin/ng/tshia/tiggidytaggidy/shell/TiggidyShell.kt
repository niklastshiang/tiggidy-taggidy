package ng.tshia.tiggidytaggidy.shell

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ng.tshia.tiggidytaggidy.shell.egg.Egg
import ng.tshia.tiggidytaggidy.shell.egg.EggHost
import ng.tshia.tiggidytaggidy.shell.egg.LocalEgg
import ng.tshia.tiggidytaggidy.shell.parts.CoverFlight
import ng.tshia.tiggidytaggidy.shell.parts.CoverFlightOverlay
import ng.tshia.tiggidytaggidy.shell.parts.Flight
import ng.tshia.tiggidytaggidy.shell.parts.LocalCoverFlight
import ng.tshia.tiggidytaggidy.shell.parts.motionAllowed
import ng.tshia.tiggidytaggidy.shell.settings.LocalTileFlight
import ng.tshia.tiggidytaggidy.shell.settings.TileFlight
import ng.tshia.tiggidytaggidy.shell.settings.TileFlightOverlay

/** What the back handler needs to remember between two gestures; never read in composition. */
private class BackJobs {
    var settling: Job? = null
    var committing = false
}

/**
 * The frame of the destinations ([flight] is the cover's way between the list and a song, [tiles]
 * that of a tile of the settings into its page, [egg] the Easter egg over all of them): the
 * system's back gesture (predictive back) pops [navigator]'s stack, and every destination sits
 * inside the safe area, so nothing is drawn under the status bar, the navigation bar, the display
 * cutout or the keyboard.
 *
 * The destination below the top of the stack stays composed under the current one, each destination
 * under a saveable-state key, so its state (the list's scroll position, the fold, a dialog)
 * survives going forward and back and the first frames of a gesture have a finished screen to show.
 * While the gesture is not running that screen is not drawn, gets no pointer input and is hidden
 * from accessibility and from tests' semantics; each screen is told whether it is on top, so it can
 * do again what it does when it comes to the front.
 *
 * Everything a gesture drives (progress, edge, the touch's vertical offset) is read only inside
 * `graphicsLayer {}` and draw lambdas, so nothing recomposes while it runs. Released, the leaving
 * screen finishes leaving in [EXIT_MILLIS] and the stack is popped, with everything reset in the
 * same frame; cancelled, it settles back in [SETTLE_MILLIS]. A back that is no gesture (the back
 * button, an in-app arrow calling the activity's back dispatcher) takes the same exit. [setup]
 * draws the setup, [list] the list, [song] a song, [settings] the settings' tiles, [settingsPage]
 * the page of one of them, [log] the log and [cleanUp] the clean-up of the lyrics; each is given
 * whether it is on top. [assign] draws the page to say which song it is, [ownText] the one to paste
 * its text. [licences] and [licence] draw the list of licences and one of them, which do nothing
 * when they come to the front.
 */
@Composable
fun TiggidyShell(
    navigator: Navigator,
    setup: @Composable (onTop: Boolean) -> Unit,
    list: @Composable (onTop: Boolean) -> Unit,
    song: @Composable (Destination.Song, onTop: Boolean) -> Unit,
    settings: @Composable (onTop: Boolean) -> Unit,
    settingsPage: @Composable (Destination.SettingsPage, onTop: Boolean) -> Unit = { _, _ -> },
    log: @Composable (onTop: Boolean) -> Unit = {},
    flight: CoverFlight = remember { CoverFlight() },
    tiles: TileFlight = remember { TileFlight() },
    egg: Egg = remember { Egg() },
    /** A song's view is left by back (not by the app going to the background, SPEC-cover 13). */
    onLeave: (Destination.Song) -> Unit = {},
    cleanUp: @Composable (onTop: Boolean) -> Unit = {},
    licences: @Composable () -> Unit = {},
    licence: @Composable (Destination.Licence) -> Unit = {},
    assign: @Composable (Destination.Assign) -> Unit = {},
    /** The page to say which song it is was left by back. */
    onLeaveAssign: () -> Unit = {},
    /** The page to paste a text for a song (SPEC-own-lyrics 2). */
    ownText: @Composable (Destination.OwnText) -> Unit = {},
    onLeaveOwnText: () -> Unit = {},
    /** The songs that are there twice, and the files of one of them (SPEC-duplicates 13, 14). */
    duplicates: @Composable (onTop: Boolean) -> Unit = {},
    whichStays: @Composable (Destination.WhichStays, onTop: Boolean) -> Unit = { _, _ -> },
    /** The pages of the Wrap-Up, over the whole screen (SPEC-wrap-up). */
    wrapUp: @Composable (onTop: Boolean) -> Unit = {},
) {
    val motion = remember { BackMotion() }
    val jobs = remember { BackJobs() }
    // One pill for the bars of every place, so that it moves on from where it was.
    val glide = remember { BarGlide() }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    val context = LocalContext.current
    // A tap on a row sends its cover to the song view (SPEC-expressive-look, 21): the place with
    // the slow spatial spring of a full screen, the view's alpha with the effects spring.
    val spatial = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    LaunchedEffect(flight.departures) { flight.open(spatial, effects) }
    LaunchedEffect(tiles.departures) { tiles.open(spatial, effects) }
    val flights = remember(flight, tiles) { listOf(flight, tiles) }
    PredictiveBackHandler(enabled = navigator.canGoBack) { events ->
        if (jobs.committing) {
            events.collect {}
            return@PredictiveBackHandler
        }
        jobs.settling?.cancel()
        flights.forEach { it.settle() }
        val insets = view.rootWindowInsets
        val fallback = with(density) { FALLBACK_CORNER_DP.dp.toPx() }
        motion.begin(
            RoundedCornerShape(displayCornerRadius({ insets?.getRoundedCorner(it) }, fallback)),
        )
        var first = true
        try {
            events.collect {
                motion.track(it, first)
                first = false
            }
        } catch (cancelled: CancellationException) {
            jobs.settling = scope.launch { motion.settle() }
            throw cancelled
        }
        jobs.committing = true
        val screen = navigator.current
        val leaving = screen as? Destination.Song
        val page = screen as? Destination.SettingsPage
        try {
            // The song's cover goes back into its row with the exit, as one movement.
            leaving?.let { flight.startReturn(it.uri, motionAllowed(context)) }
            page?.let { tiles.startReturn(it.place, motionAllowed(context)) }
            motion.commit()
            leaving?.let(onLeave)
            if (navigator.current is Destination.Assign) onLeaveAssign()
            if (navigator.current is Destination.OwnText) onLeaveOwnText()
            navigator.back()
            motion.reset()
        } finally {
            jobs.committing = false
            if (leaving != null) flight.clear()
            if (page != null) tiles.clear()
        }
    }

    val states = rememberSaveableStateHolder()
    val keys = navigator.entries.mapIndexed { index, destination -> "$index:$destination" }
    val known = remember { mutableSetOf<String>() }
    SideEffect {
        (known - keys.toSet()).forEach(states::removeState)
        known.clear()
        known.addAll(keys)
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        CompositionLocalProvider(
            LocalCoverFlight provides flight,
            LocalTileFlight provides tiles,
            LocalEgg provides egg,
            LocalBarGlide provides glide,
        ) {
            EggHost(egg) {
                Screens(navigator, motion, flights, states, keys) { destination, onTop ->
                    when (destination) {
                        Destination.Setup -> setup(onTop)
                        Destination.List -> list(onTop)
                        is Destination.Song -> song(destination, onTop)
                        is Destination.Assign -> assign(destination)
                        is Destination.OwnText -> ownText(destination)
                        Destination.Settings -> settings(onTop)
                        is Destination.SettingsPage -> settingsPage(destination, onTop)
                        Destination.Log -> log(onTop)
                        Destination.CleanUp -> cleanUp(onTop)
                        Destination.Duplicates -> duplicates(onTop)
                        is Destination.WhichStays -> whichStays(destination, onTop)
                        Destination.WrapUp -> wrapUp(onTop)
                        Destination.Licences -> licences()
                        is Destination.Licence -> licence(destination)
                    }
                }
            }
        }
    }
}

/** The two topmost screens of the stack, and over them the cover or the tile on its way. */
@Composable
private fun Screens(
    navigator: Navigator,
    motion: BackMotion,
    flights: List<Flight<*, *>>,
    states: SaveableStateHolder,
    keys: List<String>,
    screen: @Composable (Destination, onTop: Boolean) -> Unit,
) {
    val entries = navigator.entries
    Box(Modifier.fillMaxSize()) {
        for (index in maxOf(0, entries.lastIndex - 1)..entries.lastIndex) {
            key(keys[index]) {
                val onTop = index == entries.lastIndex
                val room =
                    when (entries[index]) {
                        is Destination.Song -> LayerRoom.BETWEEN_THE_SIDES
                        Destination.WrapUp -> LayerRoom.WHOLE_SCREEN
                        else -> LayerRoom.SAFE_AREA
                    }
                Layer(motion, flights, onTop, room) {
                    states.SaveableStateProvider(keys[index]) {
                        screen(entries[index], onTop)
                    }
                }
            }
        }
        for (flight in flights) {
            when (flight) {
                is CoverFlight -> CoverFlightOverlay(flight) { motion.exit }
                is TileFlight -> TileFlightOverlay(flight) { motion.exit }
            }
        }
    }
}

/** How far a screen reaches; what it does not keep clear of here it deals with itself. */
private enum class LayerRoom {
    SAFE_AREA,

    /** A song's cover reaches under the status bar, and its colours down to the screen's edge. */
    BETWEEN_THE_SIDES,

    /** The pages of the Wrap-Up have grounds of their own on every side. */
    WHOLE_SCREEN,
}

/**
 * One screen of the stack in its [room]. The modifier chain is the same for the screen on top and
 * the one below it, except for the semantics of the one below (it is swapped when the screens
 * change roles, never during a gesture): the layer ([onTop] picks its motion), the draw that skips
 * a hidden screen and paints the scrim over a previous one, the background and the input block. The
 * screen below is never interactive and cleared from the semantics tree; the one on top gets no
 * input while a back is running.
 */
@Composable
private fun Layer(
    motion: BackMotion,
    flights: List<Flight<*, *>>,
    onTop: Boolean,
    room: LayerRoom,
    content: @Composable () -> Unit,
) {
    val safe =
        when (room) {
            LayerRoom.WHOLE_SCREEN -> Modifier
            LayerRoom.BETWEEN_THE_SIDES ->
                Modifier.windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
                )
            LayerRoom.SAFE_AREA -> Modifier.safeDrawingPadding()
        }
    val running by remember(motion) { derivedStateOf { motion.running } }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer {
                if (onTop) {
                    leavingLayer(motion)
                    for (flight in flights) alpha *= flight.screenAlpha
                } else if (motion.running) {
                    previousLayer(motion)
                }
            }
            .drawWithContent {
                // The screen below is drawn during a back, and while what was opened from it comes
                // in over it (then at rest and without the scrim).
                if (onTop || motion.running || flights.any { it.opening }) {
                    drawContent()
                    if (!onTop && motion.running) {
                        drawRect(Color.Black, alpha = SCRIM_ALPHA * (1f - motion.exit))
                    }
                }
            }
            .background(MaterialTheme.colorScheme.background)
            .then(
                if (onTop) Modifier else Modifier.clearAndSetSemantics { hideFromAccessibility() },
            )
            .blockInput(!onTop || running)
            .then(safe),
    ) {
        content()
    }
}

/**
 * Keeps pointer events from the screen's content while [blocked] (it consumes them before the
 * content sees them). The node is there while not blocked, too: a layer with a pointer-input node
 * is hit wherever it is, so an event never falls through to the layer below it.
 */
private fun Modifier.blockInput(blocked: Boolean): Modifier =
    pointerInput(blocked) {
        if (blocked) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            }
        }
    }

/** The leaving screen: shrinks and moves away from the swiped edge, then moves on and fades. */
private fun GraphicsLayerScope.leavingLayer(motion: BackMotion) {
    val progress = easedProgress(motion.progress)
    val margin = 8.dp.toPx()
    val side = sideOf(motion.edge)
    val offset = easedOffset(motion.touchY, motion.startY, size.height)
    scaleX = scaleAt(progress)
    scaleY = scaleAt(progress)
    translationX =
        leavingShiftX(progress, side, size.width, margin) + side * size.width / 5f * motion.exit
    translationY = shiftY(progress, offset, size.height, margin)
    alpha = 1f - motion.exit
    clip = motion.running
    shape = motion.shape
}

/** The previous screen: a fifth of the width to the left, then it goes to its rest values. */
private fun GraphicsLayerScope.previousLayer(motion: BackMotion) {
    val progress = easedProgress(motion.progress)
    val exit = motion.exit
    val offset = easedOffset(motion.touchY, motion.startY, size.height)
    val scale = lerp(scaleAt(progress), 1f, exit)
    scaleX = scale
    scaleY = scale
    translationX = lerp(-size.width / 5f, 0f, exit)
    translationY = lerp(shiftY(progress, offset, size.height, 8.dp.toPx()), 0f, exit)
    alpha = 1f
    clip = motion.running
    shape = motion.shape
}
