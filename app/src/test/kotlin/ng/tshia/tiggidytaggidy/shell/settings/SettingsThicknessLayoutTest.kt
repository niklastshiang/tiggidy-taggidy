package ng.tshia.tiggidytaggidy.shell.settings

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.abs
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TextThickness
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The buttons of the text thickness (SPEC-rounder-font 6) in native graphics, because the letters
 * have to be drawn to tell their weight: each shows "Aa" and its name in its own thickness,
 * whichever one is chosen, and no name is cut. The pictures go to
 * `app/build/pictures/app-shell-240/`.
 */
abstract class SettingsThicknessLayoutBase(private val lang: String) {
    @get:Rule val compose = createComposeRule()

    private val names =
        if (lang == "de") listOf("Fein", "Mittel", "Kräftig") else listOf("Light", "Medium", "Bold")

    private fun state(thickness: TextThickness) =
        SettingsState(
            bar = BarItem.entries.map { BarSwitch(it, true) },
            grouping = Grouping.WEEK,
            coverQuality = CoverQuality.NICE,
            colours = ColourSource.ORIGINAL,
            colourBlock = ColourBlocks.VIOLET,
            textThickness = thickness,
            workOnExisting = true,
            checkLyrics = false,
            interval = CheckInterval.HOUR_1,
            models = emptyList(),
            modelsConsented = true,
            modelBytes = 0L,
            modelsOnDisk = false,
            requirements = emptyList(),
        )

    private fun assertNameIn(thickness: TextThickness, name: String) {
        val node = compose.onNodeWithText(name, useUnmergedTree = true)
        val results = mutableListOf<TextLayoutResult>()
        val _ =
            node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        val layout = results.single()
        assertEquals(name, thickness.family, layout.layoutInput.style.fontFamily)
        // A name too long for its button goes on in a second line, which is not drawn.
        assertFalse("\"$name\" is cut", layout.didOverflowHeight)
        val bounds = node.getBoundsInRoot()
        assertTrue("\"$name\" is outside the screen: $bounds", bounds.left >= 0.dp)
        assertTrue("\"$name\" is outside the screen: $bounds", bounds.right <= 412.dp)
    }

    /**
     * How much of its picture a text fills, in pixels, whatever its colours. The width of a text
     * this small does not tell its weight: it is rounded to whole pixels, and "Aa" came out as wide
     * in medium as in bold. The steps are not even: Nunito's own axis adds about a quarter from 300
     * to 400 and a tenth from 400 to 500, and drawn this small the second one is 5 %.
     */
    private fun ink(node: SemanticsNodeInteraction): Float {
        val pixels = node.captureToImage().toPixelMap()
        val ground = pixels[0, 0].green
        val contrasts =
            (0 until pixels.height).flatMap { y ->
                (0 until pixels.width).map { x -> abs(pixels[x, y].green - ground) }
            }
        return contrasts.sum() / contrasts.max()
    }

    private fun check(scale: Float, dark: Boolean = false) {
        RuntimeEnvironment.setFontScale(scale)
        val chosen = mutableStateOf(TextThickness.MEDIUM)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                TiggidyTheme(darkTheme = dark, thickness = chosen.value) {
                    SettingsPage(SettingsPlace.LOOK, state(chosen.value), PageActions(), {})
                }
            }
        }
        for (thickness in TextThickness.entries) {
            chosen.value = thickness
            compose.waitForIdle()
            TextThickness.entries.forEachIndexed { i, own -> assertNameIn(own, names[i]) }
            val samples = compose.onAllNodesWithTag("thickness-sample", useUnmergedTree = true)
            samples.assertCountEquals(TextThickness.entries.size)
            val inks = TextThickness.entries.indices.map { ink(samples[it]) }
            for ((thinner, thicker) in inks.zipWithNext()) {
                assertTrue("$thickness: $inks", thicker > thinner * 1.02f)
            }
            // A picture of the letters: a screen reader reads the name only.
            compose.onAllNodesWithText("Aa").assertCountEquals(0)
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            val dir = File("build/pictures/app-shell-240").apply { mkdirs() }
            val look = if (dark) "dark" else "light"
            File(dir, "$lang-$thickness-$look-scale${scale.toInt()}.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test fun atFontScaleOne() = check(1f)

    @Test fun atFontScaleOneInTheDark() = check(1f, dark = true)

    @Test fun atFontScaleTwo() = check(2f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2000dp-xxhdpi")
class SettingsThicknessLayoutEnglishTest : SettingsThicknessLayoutBase("en")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h2000dp-xxhdpi")
class SettingsThicknessLayoutGermanTest : SettingsThicknessLayoutBase("de")
