package ng.tshia.tiggidytaggidy.shell.wrapup

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min

const val WRAP_UP_RECORDS_TAG = "wrap-up-records"

/** Where the middle of a record is and how large it is, in the measure of the field. */
internal data class RecordPlace(val x: Float, val y: Float, val side: Float)

/** Places for [songs] records in rows, as large as the field allows (SPEC-wrap-up 17). */
internal fun recordPlaces(songs: Int, wide: Float, high: Float): List<RecordPlace> {
    val records = min(songs, MOST_RECORDS)
    val side = { across: Int -> min(wide / across, high / ((records - 1) / across + 1)) }
    val across = (1..max(1, records)).maxBy(side)
    val top = (high - side(across) * ((records - 1) / across + 1)) / 2
    return List(records) { i ->
        val row = i / across
        val inRow = min(across, records - row * across)
        RecordPlace(
            wide / 2 + side(across) * (i % across - (inRow - 1) / 2f),
            top + side(across) * (row + 0.5f),
            side(across),
        )
    }
}

/** A record for each of the first new songs, while there are no months to draw. */
@Composable
internal fun Records(songs: Int, clock: StoryClock, modifier: Modifier) =
    Canvas(modifier.clearAndSetSemantics { testTag = WRAP_UP_RECORDS_TAG }) {
        val turn = clock.round(6_000) * 360
        for ((i, place) in recordPlaces(songs, size.width, size.height).withIndex()) {
            val came = clock.entered(i, step = 45).coerceAtLeast(0f)
            val at = Offset(place.x, place.y)
            val r = min(place.side * 0.46f, 120.dp.toPx())
            // One after the other they turn on, so that they do not look like one picture.
            scale(came, at) { rotate(turn + i * 47, at) { record(at, r, Labels[i % Labels.size]) } }
        }
    }

private fun DrawScope.record(at: Offset, r: Float, label: Color) {
    drawCircle(Black, r, at)
    drawCircle(
        Brush.sweepGradient(
            0f to Black,
            0.07f to Shine,
            0.16f to Black,
            0.5f to Black,
            0.57f to Shine,
            0.66f to Black,
            1f to Black,
            center = at,
        ),
        r,
        at,
    )
    drawCircle(label, r * 0.4f, at)
    drawCircle(Black, r * 0.07f, at)
}

private val Black = Color(0xFF1B1026)
private val Shine = Color(0xFF4B3A63)
private val Labels =
    listOf(Color(0xFFFF3D81), Gold, Color(0xFF4FC9E8), Color(0xFF9D8BFF), Color(0xFF8FF0D0))
private const val MOST_RECORDS = 40
