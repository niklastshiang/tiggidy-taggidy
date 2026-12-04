package ng.tshia.tiggidytaggidy.shell.theme

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * Colours from the cover (SPEC-expressive-look, 15): which hue a cover names, when it names none,
 * and the theme the song view gets from it. Native graphics, because one test scales a picture.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CoverHueTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun colour(l: Double, c: Double, h: Double) = fromOklch(l, c, h).toArgb()

    private val grey = colour(0.6, 0.0, 0.0)

    /** [shares] of a hundred pixels each, in the colours given. */
    private fun cover(vararg shares: Pair<Int, Int>): IntArray =
        shares.flatMap { (colour, pixels) -> List(pixels) { colour } }.toIntArray()

    @Test
    fun theColourThereIsMostOfNamesTheHue() {
        val pixels =
            cover(colour(0.5, 0.12, 250.0) to 60, colour(0.8, 0.12, 100.0) to 15, grey to 25)
        assertEquals(250.0, coverHue(pixels)!!.toDouble(), 2.0)
    }

    @Test
    fun aStrongColourCountsForMoreThanAWeakOneOfTheSameSize() {
        val pixels = cover(colour(0.6, 0.05, 250.0) to 50, colour(0.6, 0.2, 30.0) to 50)
        assertEquals(30.0, coverHue(pixels)!!.toDouble(), 2.0)
    }

    @Test
    fun neighbouringHuesAreOneColourAndTheirMeanIsTheHue() {
        // Two reds 14 degrees apart, in two bins, against one blue that is more than either.
        val pixels =
            cover(
                colour(0.55, 0.15, 22.0) to 30,
                colour(0.55, 0.15, 36.0) to 30,
                colour(0.55, 0.15, 250.0) to 40,
            )
        assertEquals(29.0, coverHue(pixels)!!.toDouble(), 2.0)
    }

    @Test
    fun huesOnBothSidesOfZeroMeetAtZeroNotOpposite() {
        val pixels = cover(colour(0.6, 0.15, 355.0) to 50, colour(0.6, 0.15, 5.0) to 50)
        val hue = coverHue(pixels)!!
        assertTrue("hue $hue", hue >= 358 || hue <= 2)
    }

    @Test
    fun aCoverWithoutColourNamesNone() {
        assertNull(coverHue(cover(grey to 50, 0xFF000000.toInt() to 30, 0xFFFFFFFF.toInt() to 20)))
        // Nearly black and nearly white pixels have a hue only as noise.
        assertNull(coverHue(cover(colour(0.1, 0.05, 30.0) to 50, colour(0.98, 0.05, 30.0) to 50)))
        assertNull(coverHue(IntArray(0)))
    }

    @Test
    fun aHundredthOfThePixelsIsEnoughToNameAHueAndLessIsNot() {
        val green = colour(0.6, 0.18, 140.0)
        assertEquals(140.0, coverHue(cover(green to 2, grey to 98))!!.toDouble(), 2.0)
        assertNull(coverHue(cover(green to 1, grey to 199)))
    }

    @Test
    fun aPicturesPixelsAreReadAtASmallSize() {
        val bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(colour(0.6, 0.15, 250.0))
        val pixels = coverPixels(bitmap.asImageBitmap())
        assertEquals(112 * 112, pixels.size)
        assertEquals(250.0, coverHue(pixels)!!.toDouble(), 2.0)
        // With the hue, both of its schemes are made.
        assertEquals(coverHue(pixels), coverHueOf(bitmap.asImageBitmap()))
    }

    private fun schemeInside(hue: Int?, dark: Boolean): Pair<ColorScheme, TiggidyColors> {
        lateinit var seen: Pair<ColorScheme, TiggidyColors>
        compose.setContent {
            TiggidyTheme(darkTheme = dark) {
                CoverTheme(hue) { seen = MaterialTheme.colorScheme to LocalTiggidyColors.current }
            }
        }
        compose.waitForIdle()
        return seen
    }

    @Test
    fun theSongViewTakesTheSchemeOfTheCoversHueInTheLightTheme() {
        val (scheme, extra) = schemeInside(140, dark = false)
        assertSame(schemeFor(140.0, dark = false), scheme)
        assertEquals(derivedTiggidyColors(LightTiggidyColors, scheme), extra)
    }

    @Test
    fun theSongViewTakesTheSchemeOfTheCoversHueInTheDarkTheme() {
        val (scheme, extra) = schemeInside(140, dark = true)
        assertSame(schemeFor(140.0, dark = true), scheme)
        assertEquals(derivedTiggidyColors(DarkTiggidyColors, scheme), extra)
    }

    @Test
    fun withoutAHueTheAppsSchemeStays() {
        val (scheme, extra) = schemeInside(null, dark = false)
        assertEquals(LightColorScheme.primary, scheme.primary)
        assertEquals(LightTiggidyColors, extra)
    }
}
