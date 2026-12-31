package ng.tshia.tiggidytaggidy.shell.parts

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasProgressBarRangeInfo
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/** What a screen reader is told by every sign of work of unknown length. */
internal val isWaiting = hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)

/**
 * A picture of the record, read off its pixels (SPEC-record 1 and 2). The record is [side] pixels
 * wide in the picture's middle, drawn in [ink]; lengths are in parts of its drawing, 48 a side.
 */
internal class RecordLook(private val image: Bitmap, side: Float, private val ink: Int) {
    private val part = side / 48

    private fun pixel(radius: Float, degrees: Int): Int {
        val angle = degrees * PI / 180
        val x = image.width / 2f + radius * part * cos(angle).toFloat()
        val y = image.height / 2f + radius * part * sin(angle).toFloat()
        return image.getPixel(
            x.roundToInt().coerceIn(0, image.width - 1),
            y.roundToInt().coerceIn(0, image.height - 1),
        )
    }

    /** What shows through the hole. */
    val inTheHole: Int
        get() = pixel(0f, 0)

    /** How much of the round at [radius] is drawn, 0 to 1. */
    fun drawn(radius: Float): Float = (0 until 360).count { same(pixel(radius, it), ink) } / 360f

    /** Where the middle of the two grooves at [radius] is, in degrees clockwise, 0 to 180. */
    fun groove(radius: Float): Float {
        // Two opposite grooves: every angle counts twice, so that both say the same.
        val open = (0 until 360).filter { !same(pixel(radius, it), ink) }.map { 2 * it * PI / 180 }
        val middle = atan2(open.sumOf { sin(it) }, open.sumOf { cos(it) }) * 180 / PI / 2
        return ((middle + 180) % 180).toFloat()
    }

    /** A whole rim, grooves on a part of the round only, a hole. */
    fun assertRecord(groove: Float) {
        assertEquals("the rim is whole", 1f, drawn(20f), 0.01f)
        val part = drawn(groove)
        assertTrue("grooves on a part of the round: $part drawn", part in 0.4f..0.8f)
        assertTrue("a hole in the middle", !same(inTheHole, ink))
    }

    companion object {
        /** The radius of the outer groove, and of the only one of a small record. */
        const val LARGE = 17.6f
        const val SMALL = 14.5f

        fun same(one: Int, other: Int): Boolean =
            abs(Color.red(one) - Color.red(other)) < NEAR &&
                abs(Color.green(one) - Color.green(other)) < NEAR &&
                abs(Color.blue(one) - Color.blue(other)) < NEAR

        private const val NEAR = 40
    }
}

/** The look of this node, a record of [side] pixels in [ink]. */
internal fun SemanticsNodeInteraction.record(side: Float, ink: androidx.compose.ui.graphics.Color) =
    RecordLook(captureToImage().asAndroidBitmap(), side, ink.toArgb())
