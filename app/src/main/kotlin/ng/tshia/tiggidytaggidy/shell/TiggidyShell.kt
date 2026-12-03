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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What the back handler needs to remember between two gestures; never read in composition. */
private class BackJobs {
    var settling: Job? = null
    var committing = false
}

/**
 * The frame of the four destinations: the system's back gesture (predictive back) pops
 * [navigator]'s stack, and every destination sits inside the safe area, so nothing is drawn under
 * the status bar, the navigation bar, the display cutout or the keyboard.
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
 * draws the setup, [list] the list, [song] a song and [settings] the settings; each is given
 * whether it is on top.
 */
@Composable
fun TiggidyShell(
    navigator: Navigator,
    setup: @Composable (onTop: Boolean) -> Unit,
    list: @Composable (onTop: Boolean) -> Unit,
    song: @Composable (Destination.Song, onTop: Boolean) -> Unit,
    settings: @Composable (onTop: Boolean) -> Unit,
) {
    val motion = remember { BackMotion() }
    val jobs = remember { BackJobs() }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    PredictiveBackHandler(enabled = navigator.canGoBack) { events ->
        if (jobs.committing) {
            events.collect {}
            return@PredictiveBackHandler
        }
        jobs.settling?.cancel()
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
        try {
            motion.commit()
            navigator.back()
            motion.reset()
        } finally {
            jobs.committing = false
        }
    }

    val states = rememberSaveableStateHolder()
    val entries = navigator.entries
    val keys = entries.mapIndexed { index, destination -> "$index:$destination" }
    val known = remember { mutableSetOf<String>() }
    SideEffect {
        (known - keys.toSet()).forEach(states::removeState)
        known.clear()
        known.addAll(keys)
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            for (index in maxOf(0, entries.lastIndex - 1)..entries.lastIndex) {
                key(keys[index]) {
                    val onTop = index == entries.lastIndex
                    Layer(motion, onTop, underStatusBar = entries[index] is Destination.Song) {
                        states.SaveableStateProvider(keys[index]) {
                            when (val destination = entries[index]) {
                                Destination.Setup -> setup(onTop)
                                Destination.List -> list(onTop)
                                is Destination.Song -> song(destination, onTop)
                                Destination.Settings -> settings(onTop)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * One screen of the stack inside the safe area. The modifier chain is the same for the screen on
 * top and the one below it, except for the semantics of the one below (it is swapped when the
 * screens change roles, never during a gesture): the layer ([onTop] picks its motion), the draw
 * that skips a hidden screen and paints the scrim over a previous one, the background and the input
 * block. The screen below is never interactive and cleared from the semantics tree; the one on top
 * gets no input while a back is running.
 */
@Composable
private fun Layer(
    motion: BackMotion,
    onTop: Boolean,
    underStatusBar: Boolean,
    content: @Composable () -> Unit,
) {
    // A song's cover reaches under the status bar: that screen gets the top inset to deal with
    // itself, every other screen stays inside the safe area.
    val safe =
        if (underStatusBar) {
            Modifier.windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                ),
            )
        } else {
            Modifier.safeDrawingPadding()
        }
    val running by remember(motion) { derivedStateOf { motion.running } }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { if (onTop) leavingLayer(motion) else previousLayer(motion) }
            .drawWithContent {
                if (onTop || motion.running) {
                    drawContent()
                    if (!onTop) {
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
