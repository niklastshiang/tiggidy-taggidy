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
 * to 1 (SPEC-lively-look 6): the note swings, the stars pop, the clock's hand goes round, the
 * sliders slide. At 1 it is the icon at rest.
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
                    rotationZ = -40f * (1f - eased(nod()))
                    transformOrigin = TransformOrigin(0.5f, 10f / 24f)
                }
                Part(R.drawable.ic_suggest_spark, tint) { alpha = eased(nod() * 2 - 1f) }
            }
            Place.LOG -> {
                Part(R.drawable.ic_place_log_face, tint) {}
                Part(R.drawable.ic_place_log_hand, tint) { rotationZ = -360f * eased(nod()) }
            }
            Place.SETTINGS -> Sliders(tint) { 1f - eased(nod()) }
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

/** `ic_settings`, whose two knobs come from [away], 1 at the other end of their lines to 0. */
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
        for ((y, knob) in listOf(7f to 16f - 8f * away(), 17f to 8f + 8f * away())) {
            line(4f, y, knob - 3f, y)
            line(knob + 3f, y, 20f, y)
            line(knob, y - 2.5f, knob, y + 2.5f)
        }
    }
}

private fun eased(progress: Float): Float = FastOutSlowInEasing.transform(progress.coerceIn(0f, 1f))

/** Three swings to the sides that die away, in degrees. */
internal fun swing(progress: Float): Float =
    -18f * sin(3 * PI * progress).toFloat() * (1f - progress)

/** From half the size over a little too large to the size itself. */
internal fun popped(progress: Float): Float =
    0.5f + 0.5f * eased(progress) + 0.2f * sin(PI * progress).toFloat()
