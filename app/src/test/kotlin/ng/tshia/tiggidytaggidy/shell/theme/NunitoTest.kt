package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import java.io.File
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.HeroText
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
        assertEquals(Nunito, plain.fontFamily)
        for (style in styles) assertEquals(Nunito, style.fontFamily)
        assertEquals(Nunito, familyOf("A row"))
        assertEquals(Nunito, familyOf("A title"))
    }

    /**
     * The file's own default is its thinnest weight, 200, and that is what is drawn when a font
     * does not name its place on the axis, whatever weight it is listed under. Nunito's letters
     * grow wider with their weight, so the widths tell which one is drawn. The size is large
     * because a letter's width is rounded to whole pixels.
     */
    @Test
    fun everyWeightIsDrawnInItsOwnThickness() {
        compose.setContent {
            Column {
                val sample = "Hamburgefonstiv"
                val style = TextStyle(fontSize = 600.sp)
                val file = FontFamily(Font(R.font.nunito))
                Text(sample, Modifier.testTag("file"), style = style, fontFamily = file)
                for (weight in NunitoWeights) {
                    val font = style.copy(fontFamily = Nunito, fontWeight = FontWeight(weight))
                    Text(sample, Modifier.testTag("$weight"), style = font, softWrap = false)
                }
            }
        }
        compose.waitForIdle()
        val widths =
            (listOf("file") + NunitoWeights.map { "$it" }).map { tag ->
                tag to layoutOf(compose.onNodeWithTag(tag)).multiParagraph.maxIntrinsicWidth
            }
        for ((thinner, thicker) in widths.zipWithNext()) {
            assertTrue("$thicker is no wider than $thinner", thicker.second > thinner.second)
        }
    }

    /** A weight that is not listed is drawn as its neighbour, and nobody is told. */
    @Test
    fun everyWeightInTheSourcesIsInTheFamily() {
        val number = Regex("""(?:FontWeight\(|weight(?:: Int)? = )(\d{3})\b""")
        val used =
            File("src/main/kotlin")
                .walk()
                .filter { it.extension == "kt" }
                .flatMap { file ->
                    number.findAll(file.readText()).map { it.groupValues[1].toInt() }
                }
                .toSet()
        assertTrue("no weight found in the sources", used.size > 5)
        assertEquals(emptySet<Int>(), used - NunitoWeights.toSet())
    }
}
