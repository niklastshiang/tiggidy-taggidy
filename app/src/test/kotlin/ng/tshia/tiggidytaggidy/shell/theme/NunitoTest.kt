package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import java.io.File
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

    private fun familyOf(text: String): FontFamily? {
        val results = mutableListOf<TextLayoutResult>()
        val node = compose.onNodeWithText(text).fetchSemanticsNode()
        val _ = node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single().layoutInput.style.fontFamily
    }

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
