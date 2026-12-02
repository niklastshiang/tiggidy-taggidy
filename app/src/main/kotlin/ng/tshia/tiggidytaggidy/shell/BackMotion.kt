package ng.tshia.tiggidytaggidy.shell

import android.view.RoundedCorner
import androidx.activity.BackEventCompat
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import kotlin.math.abs
import kotlin.math.sign

/** How much smaller both screens get at the end of the gesture. */
internal const val SHRINK = 0.1f

/** The length of the exit animation of a committed back, in milliseconds. */
internal const val EXIT_MILLIS = 200

/** The length of the settle animation of a cancelled gesture, in milliseconds. */
internal const val SETTLE_MILLIS = 100

/** The alpha of the black scrim over the previous screen while the gesture is in progress. */
internal const val SCRIM_ALPHA = 0.5f

/** The corner radius, in dp, when the display reports no rounded corners. */
internal const val FALLBACK_CORNER_DP = 28f

/** The four corners the window insets can report. */
private val CORNERS: List<Int> =
    listOf(
        RoundedCorner.POSITION_TOP_LEFT,
        RoundedCorner.POSITION_TOP_RIGHT,
        RoundedCorner.POSITION_BOTTOM_RIGHT,
        RoundedCorner.POSITION_BOTTOM_LEFT,
    )

/** The progress of the gesture as it is shown: eased with a cubic bezier (0, 0, 0, 1). */
internal fun easedProgress(raw: Float): Float = ProgressEasing.transform(raw)

private val ProgressEasing = CubicBezierEasing(0f, 0f, 0f, 1f)

/**
 * The touch's vertical distance from where the gesture started, as a share of half the [height],
 * clamped to [-1, 1] and eased out (decelerate), keeping its sign.
 */
internal fun easedOffset(touchY: Float, startY: Float, height: Float): Float {
    if (height <= 0f) return 0f
    val share = ((touchY - startY) / (height / 2f)).coerceIn(-1f, 1f)
    return sign(share) * LinearOutSlowInEasing.transform(abs(share))
}

/** The leaving screen's horizontal shift, away from the swiped edge ([side] is 1 or -1). */
internal fun leavingShiftX(progress: Float, side: Float, width: Float, margin: Float): Float =
    side * (width / 20f - margin) * progress

/** The vertical shift of both screens, following the touch's [offset]. */
internal fun shiftY(progress: Float, offset: Float, height: Float, margin: Float): Float =
    (height / 20f - margin) * offset * progress

/** The scale of both screens at [progress]. */
internal fun scaleAt(progress: Float): Float = 1f - SHRINK * progress

/** The side the leaving screen moves to: away from the swiped edge, so right edge is negative. */
internal fun sideOf(edge: Int): Float = if (edge == BackEventCompat.EDGE_RIGHT) -1f else 1f

/**
 * The smallest radius of the four display corners [corner] reports, or [fallback] when it reports
 * none (a display with square corners, or insets not yet attached).
 */
internal fun displayCornerRadius(corner: (Int) -> RoundedCorner?, fallback: Float): Float =
    CORNERS.mapNotNull { corner(it)?.radius?.toFloat() }.minOrNull() ?: fallback

/**
 * Everything the back gesture drives. The shell reads these only inside `graphicsLayer {}` and draw
 * lambdas, so a progress event invalidates a layer and a draw, never a composition; only [running]
 * is read in composition, and it changes twice per back (start, end).
 */
internal class BackMotion {
    /** True from the gesture's start (or a button's back) until everything is reset. */
    var running by mutableStateOf(false)
        private set

    /** The gesture's progress as the system reports it, 0 to 1. */
    var progress by mutableFloatStateOf(0f)
        private set

    /** The commit animation, 0 at rest, 1 when the leaving screen is gone. */
    var exit by mutableFloatStateOf(0f)
        private set

    /** The swiped edge, a [BackEventCompat] edge constant. */
    var edge by mutableIntStateOf(BackEventCompat.EDGE_LEFT)
        private set

    /** The vertical position of the touch now. */
    var touchY by mutableFloatStateOf(0f)
        private set

    /** The vertical position of the touch when the gesture started. */
    var startY by mutableFloatStateOf(0f)
        private set

    /** The shape both screens are clipped to while [running]. */
    var shape: Shape by mutableStateOf(RectangleShape)
        private set

    /** Starts a back; the screens now get their corners, [shape] being the display's. */
    fun begin(shape: Shape) {
        this.shape = shape
        progress = 0f
        exit = 0f
        touchY = 0f
        startY = 0f
        running = true
    }

    /** Takes one event of the gesture. */
    fun track(event: BackEventCompat, first: Boolean) {
        if (first) startY = event.touchY
        edge = event.swipeEdge
        touchY = event.touchY
        progress = event.progress
    }

    /** Runs the commit animation: the leaving screen moves on and fades out. */
    suspend fun commit() {
        animate(0f, 1f, animationSpec = tween(EXIT_MILLIS, easing = LinearOutSlowInEasing)) {
            value,
            _ ->
            exit = value
        }
    }

    /** Runs the settle animation of a cancelled gesture, then resets. */
    suspend fun settle() {
        animate(
            progress,
            0f,
            animationSpec = tween(SETTLE_MILLIS, easing = LinearOutSlowInEasing),
        ) { value, _ ->
            progress = value
        }
        reset()
    }

    /** Back to rest, all at once. */
    fun reset() {
        progress = 0f
        exit = 0f
        running = false
    }
}
