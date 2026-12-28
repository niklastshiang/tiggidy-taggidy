package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import kotlin.math.PI
import kotlin.math.sin
import ng.tshia.tiggidytaggidy.shell.parts.motionAllowed

/**
 * One moment of the settings' moving pictures (SPEC-lively-look 4), in ms of the frame clock, or
 * [Rest]. All pictures read the same clock, so a tile and the head of its page are always at the
 * same point of the movement.
 */
@JvmInline
internal value class Beat(private val ms: Long) {
    /** False for a picture that stands still. */
    val moves: Boolean
        get() = ms >= 0

    /** How far a movement of [period] ms is that starts [later] than others, 0 to 1; 0 at rest. */
    fun at(period: Int, later: Int = 0): Float =
        if (moves) Math.floorMod(ms - later, period.toLong()).toFloat() / period else 0f

    /** How often a movement of [period] ms has been over. */
    fun round(period: Int): Int = if (moves) (ms / period % ROUNDS).toInt() else 0

    companion object {
        val Rest = Beat(-1)

        /** Divides by the small numbers a picture counts in, so that nothing jumps at its end. */
        private const val ROUNDS = 27_720L
    }
}

/** Up from 0 to 1 and down again while [now] goes from [from] to [to]; 0 before and after. */
internal fun hump(now: Float, from: Float, to: Float): Float {
    if (now <= from || now >= to) return 0f
    val half = sin(PI * (now - from) / (to - from)).toFloat()
    return half * half
}

/** The clock of the pictures on one screen, and which of them read it. */
internal class Beats(private val now: () -> Long) {
    /** The time for a picture that is on screen, else [Beat.Rest]. */
    fun beat(seen: Boolean): Beat = if (seen) Beat(now()) else Beat.Rest
}

/**
 * The clock for a screen's pictures. It runs only while the screen is [onTop] (and, by the frame
 * clock itself, only while the app is seen), and never when the system removes animations.
 */
@Composable
internal fun rememberBeats(onTop: Boolean): Beats {
    val runs = motionAllowed(LocalContext.current)
    var now by remember { mutableLongStateOf(-1L) }
    LaunchedEffect(onTop, runs) {
        if (!runs) now = -1L
        while (onTop && runs) {
            withInfiniteAnimationFrameNanos { frame ->
                val ms = frame / 1_000_000
                // Slow movements: a screen of 120 pictures a second gets every second one.
                if (ms - now >= FRAME_MS) now = ms
            }
        }
    }
    return remember { Beats { now } }
}

/** A picture's side of the clock: the time while [place]d where it can be seen. */
internal class Seen(private val beats: Beats) {
    private var visible by mutableStateOf(true)

    val beat: () -> Beat = { beats.beat(visible) }

    val place: Modifier = Modifier.onGloballyPositioned {
        val bounds = it.boundsInWindow()
        visible = bounds.height > 0f && bounds.width > 0f
    }
}

/** Follows whether a picture is on screen, so that one that is scrolled away costs nothing. */
@Composable internal fun rememberSeen(beats: Beats): Seen = remember(beats) { Seen(beats) }

private const val FRAME_MS = 14L
