package ng.tshia.tiggidytaggidy.shell.parts

import android.graphics.Paint
import android.graphics.Path as AndroidPath
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One round of a long-playing record: 33⅓ of them a minute (SPEC-record 3). */
internal const val ROUND_MS = 1_800

/** Up to here the fine grooves would run together (SPEC-record 2). */
private val Small = 20.dp

/** The side of the drawing the record's lengths are taken from. */
private const val DRAWING = 48f

/** The radius of the disc; around it the drawing leaves a little room. */
private const val DISC = 22f

/** How much of half its side the record reaches. */
internal const val RECORD_REACH = DISC * 2 / DRAWING

/** A groove, and the one opposite: its radius, where it begins and how far it goes in degrees. */
private class Groove(val radius: Float, val from: Float, val sweep: Float)

private val FineGrooves =
    listOf(Groove(17.6f, -75f, 62f), Groove(14.2f, -69f, 50f), Groove(10.8f, -63f, 38f))
private val BroadGroove = listOf(Groove(14.5f, -80f, 75f))

/**
 * The app's sign for work of unknown length: a record that turns, or stands still when the system
 * removes animations (SPEC-record), or where [turns] is false: each frame costs work that the place
 * may be waiting for. [description] is what a screen reader says, null where what stands around it
 * says it already.
 */
@Composable
fun TiggidyLoading(
    description: String?,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    turns: Boolean = true,
) {
    val said =
        if (description == null) Modifier
        else Modifier.semantics { contentDescription = description }
    val waiting = modifier.then(said).progressSemantics()
    if (turns && motionAllowed(LocalContext.current)) {
        val turn by
            rememberInfiniteTransition(label = "record")
                .animateFloat(
                    0f,
                    1f,
                    infiniteRepeatable(tween(ROUND_MS, easing = LinearEasing)),
                    label = "record",
                )
        Record({ turn }, size, color, waiting)
    } else {
        Record({ 0f }, size, color, waiting)
    }
}

/** The record after [turn] rounds. Only the layer turns: the drawing is made once. */
@Composable
internal fun Record(turn: () -> Float, size: Dp, color: Color, modifier: Modifier = Modifier) =
    Spacer(
        modifier
            .size(size)
            .graphicsLayer { rotationZ = turn() * 360 }
            .drawWithCache {
                val record = recordPath(this.size.minDimension, small = size <= Small)
                onDrawBehind { drawPath(record, color) }
            },
    )

/** The disc without its grooves, the ring around the label and the hole. */
private fun recordPath(side: Float, small: Boolean): Path {
    val part = side / DRAWING
    val centre = Offset(side / 2, side / 2)
    fun disc(radius: Float) = Path().apply { addOval(Rect(centre, radius * part)) }

    val lines = AndroidPath()
    for (groove in if (small) BroadGroove else FineGrooves) {
        val round = Rect(centre, groove.radius * part)
        for (start in listOf(groove.from, groove.from + 180)) {
            lines.addArc(
                round.left,
                round.top,
                round.right,
                round.bottom,
                start,
                groove.sweep,
            )
        }
    }
    val pen =
        Paint().apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = (if (small) 3.6f else 1.5f) * part
        }
    val grooves = AndroidPath()
    pen.getFillPath(lines, grooves)

    val record = disc(DISC)
    fun cut(what: Path) = record.op(record, what, PathOperation.Difference)
    cut(grooves.asComposePath())
    if (small) {
        cut(disc(5f))
    } else {
        cut(disc(7.6f))
        record.op(record, disc(5.9f), PathOperation.Union)
        cut(disc(1.7f))
    }
    return record
}
