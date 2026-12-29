package ng.tshia.tiggidytaggidy.shell.setup

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The setup's last step with the models' licences (app-shell-20) at the Pixel 6's size, 412 dp by
 * 915 dp: the licence sentence shows whole, above the state line and the buttons, without
 * scrolling. Native graphics, because the default mode measures text without real glyph widths.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class SetupModelsLayoutTest {
    @get:Rule val compose = createComposeRule()

    private fun assertLicencesFit(
        licences: String,
        stateLine: String,
        step: SetupStep = SetupStep.MODELS,
    ) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SetupStepScreen(stepState(step), onFix = {}, onAdvance = {})
            }
        }
        val node = compose.onNodeWithText(licences, useUnmergedTree = true)
        val results = mutableListOf<TextLayoutResult>()
        val _ =
            node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        val layout = results.single()
        assertFalse("licences are ellipsised", layout.isLineEllipsized(layout.lineCount - 1))
        assertEquals("all of the text is laid out", licences.length, layout.layoutInput.text.length)

        val bounds = node.getBoundsInRoot()
        val state = compose.onNodeWithText(stateLine).getBoundsInRoot()
        assertTrue(
            "licences end at $bounds, the state line starts at $state",
            bounds.bottom <= state.top,
        )
        assertTrue("licences start inside the screen: $bounds", bounds.top.value >= 0f)
    }

    @Test
    fun theEnglishLicencesShowWholeAboveTheStateLine() {
        assertLicencesFit(
            "MMS: CC BY-NC 4.0, non-commercial. HTD_16k by KTibow: declared MIT, but published " +
                "without a licence text. The licences of the models it learned from are unclear, " +
                "possibly non-commercial.",
            "Not downloaded",
        )
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun theGermanLicencesShowWholeAboveTheStateLine() {
        assertLicencesFit(
            "MMS: CC BY-NC 4.0, nicht kommerziell. HTD_16k von KTibow: als MIT angegeben, aber " +
                "ohne Lizenztext. Die Lizenzen der Modelle, von denen es gelernt hat, sind " +
                "ungeklärt, möglicherweise nicht kommerziell.",
            "Nicht heruntergeladen",
        )
    }

    @Test
    fun theEnglishGenreMoodLicencesShowWholeAboveTheStateLine() {
        assertLicencesFit(
            "By the Music Technology Group, Barcelona; free for non-commercial use " +
                "(CC BY-NC-ND 4.0, CC BY-NC-SA 4.0).",
            "Not downloaded",
            SetupStep.GENRE_MOOD_MODELS,
        )
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun theGermanGenreMoodLicencesShowWholeAboveTheStateLine() {
        assertLicencesFit(
            "Von der Music Technology Group, Barcelona; frei für nicht-kommerzielle Nutzung " +
                "(CC BY-NC-ND 4.0, CC BY-NC-SA 4.0).",
            "Nicht heruntergeladen",
            SetupStep.GENRE_MOOD_MODELS,
        )
    }
}
