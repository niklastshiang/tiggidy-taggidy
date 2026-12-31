package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import java.io.File
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.HeroText
import ng.tshia.tiggidytaggidy.shell.wrapup.WrapWeights
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** The app's font reaches its texts (SPEC-rounder-font). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NunitoTest {
    @get:Rule val compose = createComposeRule()

    private fun layoutOf(node: SemanticsNodeInteraction): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val config = node.fetchSemanticsNode().config
        val _ = config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single()
    }

    private fun familyOf(text: String): FontFamily? =
        layoutOf(compose.onNodeWithText(text)).layoutInput.style.fontFamily

    @Test
    fun plainTextsAndHeroTitlesAreSetInNunito() {
        var plain = TextStyle.Default
        var styles = emptyList<TextStyle>()
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                plain = LocalTextStyle.current
                val type = MaterialTheme.typography
                styles = listOf(type.headlineSmall, type.bodyMedium, type.labelLarge)
                Text("A row", fontSize = 16.sp)
                HeroText("A title")
            }
        }
        compose.waitForIdle()
        assertEquals(TextThickness.DEFAULT.family, plain.fontFamily)
        for (style in styles) assertEquals(TextThickness.DEFAULT.family, style.fontFamily)
        assertEquals(TextThickness.DEFAULT.family, familyOf("A row"))
        assertEquals(TextThickness.DEFAULT.family, familyOf("A title"))
    }

    /**
     * The file's own default is its thinnest weight, 200, and that is what is drawn when a font
     * does not name its place on the axis, whatever weight it is listed under. Nunito's letters
     * grow wider with their weight, so the widths tell which one is drawn. The size is large
     * because a letter's width is rounded to whole pixels.
     */
    @Test
    fun everyWeightIsDrawnInItsOwnThicknessInAllThreeOfThem() {
        val sample = "Hamburgefonstiv"
        val file = FontFamily(Font(R.font.nunito))
        lateinit var measurer: TextMeasurer
        compose.setContent { measurer = rememberTextMeasurer() }
        compose.waitForIdle()
        fun width(family: FontFamily, weight: Int): Float {
            val style =
                TextStyle(fontSize = 600.sp, fontFamily = family, fontWeight = FontWeight(weight))
            return measurer.measure(sample, style).multiParagraph.maxIntrinsicWidth
        }
        val thinnest = width(file, 400)
        for (thickness in TextThickness.entries) {
            val widths = NunitoWeights.map { it to width(thickness.family, it) }
            assertTrue("$thickness is the file's thinnest", widths.first().second > thinnest)
            for ((thinner, thicker) in widths.zipWithNext()) {
                assertTrue("$thickness: $thinner, $thicker", thicker.second > thinner.second)
            }
        }
        for (weight in NunitoWeights) {
            val widths = TextThickness.entries.map { width(it.family, weight) }
            assertEquals("$weight", widths.distinct().sorted(), widths)
        }
    }

    /**
     * From 400 to 500 Nunito grows by a tenth only, so "Bold" was hard to tell from "Medium"
     * (owner, 2026-12-30). The widths tell which weight is drawn, at a size where a pixel does not
     * matter.
     */
    @Test
    fun boldDrawsPlainTextTwoHundredThickerAndTheHeaviestTitleOneHundred() {
        lateinit var measurer: TextMeasurer
        compose.setContent { measurer = rememberTextMeasurer() }
        compose.waitForIdle()
        fun width(family: FontFamily, weight: Int): Float {
            val style =
                TextStyle(fontSize = 600.sp, fontFamily = family, fontWeight = FontWeight(weight))
            return measurer.measure("Hamburgefonstiv", style).multiParagraph.maxIntrinsicWidth
        }
        fun drawnAt(weight: Int) =
            FontFamily(
                Font(
                    R.font.nunito,
                    FontWeight(400),
                    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
                ),
            )
        val bold = TextThickness.BOLD.family
        assertEquals(width(drawnAt(600), 400), width(bold, 400))
        assertEquals(width(drawnAt(950), 400), width(bold, 850))
    }

    @Test
    fun theChosenThicknessReachesEveryTextAtOnce() {
        val thickness = mutableStateOf(TextThickness.DEFAULT)
        compose.setContent {
            TiggidyTheme(darkTheme = false, thickness = thickness.value) {
                Text("A row", fontSize = 16.sp)
                HeroText("A title")
            }
        }
        for (chosen in listOf(TextThickness.MEDIUM, TextThickness.BOLD, TextThickness.LIGHT)) {
            thickness.value = chosen
            compose.waitForIdle()
            assertEquals(chosen.family, familyOf("A row"))
            assertEquals(chosen.family, familyOf("A title"))
        }
    }

    /** A weight that is not listed is drawn as its neighbour, and nobody is told. */
    @Test
    fun everyWeightInTheSourcesIsInTheFamily() {
        val number = Regex("""(?:FontWeight\(|weight(?:: Int)? = )(\d{3})\b""")
        // The pages of the Wrap-Up have a family of their own, its cards have the app's.
        val (pages, app) =
            File("src/main/kotlin")
                .walk()
                .filter { it.extension == "kt" }
                .partition { "WrapFamily" in it.readText() }
        fun used(files: List<File>) =
            files
                .flatMap { file ->
                    number.findAll(file.readText()).map { it.groupValues[1].toInt() }
                }
                .toSet()
        assertTrue("no weight found in the sources", used(app).size > 5)
        assertEquals(emptySet<Int>(), used(app) - NunitoWeights.toSet())
        assertTrue("no weight found in the pages", used(pages).isNotEmpty())
        assertEquals(emptySet<Int>(), used(pages) - WrapWeights.toSet())
    }
}
