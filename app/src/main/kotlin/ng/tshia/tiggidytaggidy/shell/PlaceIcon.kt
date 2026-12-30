package ng.tshia.tiggidytaggidy.shell

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import ng.tshia.tiggidytaggidy.R

/**
 * The icon of [place] in the bar. When its place is chosen it moves once, as far as [nod] says, 0
 * to 1 (SPEC-lively-look 6): the note swings, the stars grow, the clock's hand goes round, the
 * sliders slide. At 0 and at 1 it is the icon at rest, so nothing jumps when a movement begins.
 */
@Composable
internal fun PlaceIcon(place: Place, tint: Color, nod: () -> Float, modifier: Modifier) {
    Box(modifier.size(24.dp)) {
        when (place) {
            Place.SONGS -> Part(place.icon, tint) { rotationZ = swing(nod()) }
            Place.SUGGESTIONS -> {
                Part(R.drawable.ic_suggest_star, tint) {
                    val size = popped(nod())
                    scaleX = size
                    scaleY = size
                    rotationZ = -12f * there(nod())
                    transformOrigin = TransformOrigin(0.5f, 10f / 24f)
                }
                Part(R.drawable.ic_suggest_spark, tint) { alpha = 1f - 0.7f * there(nod()) }
            }
            Place.LOG -> {
                Part(R.drawable.ic_place_log_face, tint) {}
                Part(R.drawable.ic_place_log_hand, tint) { rotationZ = -360f * eased(nod()) }
            }
            Place.SETTINGS -> Sliders(tint) { there(nod()) }
        }
    }
}

@Composable
private fun Part(
    @DrawableRes drawing: Int,
    tint: Color,
    move: GraphicsLayerScope.() -> Unit,
) {
    Icon(
        painterResource(drawing),
        contentDescription = null,
        Modifier.size(24.dp).graphicsLayer(move),
        tint = tint,
    )
}

/** `ic_settings`, whose two knobs are [away] from their places, 0 to 1. */
@Composable
private fun Sliders(tint: Color, away: () -> Float) {
    Canvas(Modifier.size(24.dp)) {
        val unit = size.width / 24f
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(
                tint,
                Offset(x1 * unit, y1 * unit),
                Offset(x2 * unit, y2 * unit),
                2f * unit,
                StrokeCap.Round,
            )
        for ((y, knob) in listOf(7f to 16f - 5f * away(), 17f to 8f + 5f * away())) {
            line(4f, y, knob - 3f, y)
            line(knob + 3f, y, 20f, y)
            line(knob, y - 2.5f, knob, y + 2.5f)
        }
    }
}

private fun eased(progress: Float): Float = FastOutSlowInEasing.transform(progress.coerceIn(0f, 1f))

/** Away from rest and back again: 0, 1 in the middle, 0. */
private fun there(progress: Float): Float = sin(PI * progress.coerceIn(0f, 1f)).toFloat()

/** One swing to each side that dies away, in degrees. */
internal fun swing(progress: Float): Float =
    -12f * sin(2 * PI * progress).toFloat() * (1f - progress)

/** A little larger and back to the size itself. */
internal fun popped(progress: Float): Float = 1f + 0.15f * there(progress)
