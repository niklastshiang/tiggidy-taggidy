package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OklchTest {
    /** Ottosson's published values (bottosson.github.io/posts/oklab), as OKLab. */
    private fun lab(color: Color): Triple<Double, Double, Double> {
        val lch = color.toOklch()
        val h = Math.toRadians(lch.h)
        return Triple(lch.l, lch.c * cos(h), lch.c * sin(h))
    }

    private fun assertLab(color: Color, l: Double, a: Double, b: Double) {
        val (gl, ga, gb) = lab(color)
        assertEquals(l, gl, 0.002)
        assertEquals(a, ga, 0.002)
        assertEquals(b, gb, 0.002)
    }

    @Test
    fun theKnownColoursConvertToTheirPublishedOklabValues() {
        assertLab(Color(0xFFFFFFFF), 1.0, 0.0, 0.0)
        assertLab(Color(0xFF000000), 0.0, 0.0, 0.0)
        assertLab(Color(0xFFFF0000), 0.62796, 0.22486, 0.12585)
        assertLab(Color(0xFF00FF00), 0.86644, -0.23389, 0.17943)
        assertLab(Color(0xFF0000FF), 0.45201, -0.03246, -0.31153)
    }

    @Test
    fun redHasTheHueOfRed() {
        val red = Color(0xFFFF0000).toOklch()
        assertEquals(29.23, red.h, 0.05)
        assertEquals(0.2577, red.c, 0.001)
    }

    @Test
    fun theAppsVioletHasTheSeedsHue() {
        assertEquals(285.5, Color(0xFF5B4AB8).toOklch().h, 0.5)
    }

    @Test
    fun aRoundTripGivesBackTheSameEightBitColour() {
        for (value in
            listOf(
                0xFF5B4AB8,
                0xFFC6BFFF,
                0xFFFCF8FF,
                0xFF141318,
                0xFFBA1A1A,
                0xFF79767F,
                0xFF00FF00,
            )) {
            val color = Color(value)
            val lch = color.toOklch()
            assertEquals(color, fromOklch(lch.l, lch.c, lch.h))
        }
    }

    @Test
    fun aGreyHasNoChromaAndAnyHueGivesTheSameGrey() {
        val grey = Color(0xFF808080)
        assertEquals(0.0, grey.toOklch().c, 0.001)
        assertEquals(grey, fromOklch(grey.toOklch().l, 0.0, 123.0))
    }

    @Test
    fun aColourOutsideSrgbLosesChromaAndKeepsLightnessAndHue() {
        val fitted = fromOklch(0.6, 0.4, 142.0)
        val lch = fitted.toOklch()
        assertEquals(0.6, lch.l, 0.01)
        assertEquals(142.0, lch.h, 2.0)
        assertTrue(lch.c < 0.4)
        assertTrue(lch.c > 0.1)
    }

    @Test
    fun contrastIsTheWcagRatio() {
        assertEquals(21.0, contrastRatio(Color.Black, Color.White), 0.001)
        assertEquals(1.0, contrastRatio(Color.White, Color.White), 0.001)
        assertEquals(
            contrastRatio(Color.White, Color(0xFF5B4AB8)),
            contrastRatio(Color(0xFF5B4AB8), Color.White),
            0.0,
        )
        // #777777 on white is the textbook 4.48:1.
        assertTrue(abs(contrastRatio(Color(0xFF777777), Color.White) - 4.48) < 0.02)
    }
}
