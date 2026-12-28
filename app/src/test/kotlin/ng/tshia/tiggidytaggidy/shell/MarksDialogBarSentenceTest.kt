package ng.tshia.tiggidytaggidy.shell

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import ng.tshia.tiggidytaggidy.shell.list.marks
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The legend dialog is where the owner meets the word "bar" first: its first line says what it is
 * (docs/wording.md, concept 9; finding A3 of docs/user-view-release-8.md).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class MarksDialogBarSentenceTest {
    @get:Rule val compose = createComposeRule()

    private fun show() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                MarksDialog("Nachtschicht", marks("mxgmxgmxgmx"), {})
            }
        }
        compose.waitForIdle()
    }

    private fun assertFirstLine(sentence: String, songTitle: String, legend: String) {
        val first = compose.onNodeWithText(sentence).assertIsDisplayed().fetchSemanticsNode()
        val title = compose.onNodeWithText(songTitle).fetchSemanticsNode()
        val heading = compose.onNodeWithText(legend).fetchSemanticsNode()
        assertTrue(
            "above the song's title",
            first.boundsInWindow.bottom <= title.boundsInWindow.top,
        )
        assertTrue("above the legend", first.boundsInWindow.bottom <= heading.boundsInWindow.top)
    }

    @Test
    fun theFirstLineSaysWhatTheBarIs() {
        show()
        assertFirstLine(
            "The bar is what a song needs: the items you chose under “Your bar” in the settings. A song that has them all meets the bar.",
            "Nachtschicht",
            "Legend",
        )
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xxhdpi")
    fun theFirstLineSaysItInGerman() {
        show()
        assertFirstLine(
            "Die Messlatte ist das, was ein Song haben muss: die Punkte, die du in den Einstellungen unter „Deine Messlatte“ gewählt hast. Hat ein Song alle, erfüllt er die Messlatte.",
            "Nachtschicht",
            "Legende",
        )
    }
}
