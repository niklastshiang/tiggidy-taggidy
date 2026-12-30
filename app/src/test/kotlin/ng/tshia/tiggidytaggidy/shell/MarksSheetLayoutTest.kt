package ng.tshia.tiggidytaggidy.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import ng.tshia.tiggidytaggidy.shell.list.marks
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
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
 * The marks sheet at its full height in German, with every item of the bar: whatever the screen and
 * the font scale, the last line of the legend can be reached and lays out whole, and the button
 * stays on screen. Native graphics, because the default mode measures text without real glyph
 * widths. Found on the Pixel 6, 2026-12-15: the legend's last line was cut off.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h915dp-xxhdpi")
class MarksSheetLayoutTest {
    @get:Rule val compose = createComposeRule()

    private val last = "Fehlt. Die App hat es versucht und kann es bei dieser Datei nicht ergänzen."

    private fun show(fontScale: Float) {
        RuntimeEnvironment.setFontScale(fontScale)
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    MarksPanel("A rather long title of a song that wraps", marks("mxgmxgmxgmx"), {})
                }
            }
        }
        compose.waitForIdle()
    }

    private fun assertLastLineWhole() {
        val line = compose.onAllNodesWithText(last, useUnmergedTree = true).onLast()
        // To the very end: scrolling the line into view only moves it to the edge.
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) {
            assertTrue(it(0f, 1_000_000f))
        }
        compose.waitForIdle()
        val results = mutableListOf<TextLayoutResult>()
        val read = line.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action
        assertTrue(read?.invoke(results) == true)
        assertFalse("the line is cut off", results.single().didOverflowHeight)
        val bounds = line.fetchSemanticsNode().boundsInWindow
        // The last line does not touch the lower edge of what scrolls: there it looks cut off.
        val viewport = compose.onNode(hasScrollAction()).fetchSemanticsNode().boundsInWindow
        val room = RuntimeEnvironment.getApplication().resources.displayMetrics.density * 8
        assertTrue(
            "room under the last line: $bounds in $viewport",
            viewport.bottom - bounds.bottom >= room,
        )
        val screen = RuntimeEnvironment.getApplication().resources.displayMetrics.heightPixels
        assertTrue("above the screen's bottom: $bounds in $screen", bounds.bottom <= screen)
        val close = compose.onNodeWithText("Schließen").fetchSemanticsNode().boundsInWindow
        assertTrue(
            "the last line ends above the button: $bounds, $close",
            bounds.bottom <= close.top,
        )
        assertTrue("the button is on the screen: $close in $screen", close.bottom <= screen)
    }

    @Test
    fun theLastLineOfTheLegendIsWholeAtTheNormalFontSize() {
        show(1.0f)
        assertLastLineWhole()
    }

    @Test
    fun theLastLineOfTheLegendIsWholeAtFontScale1Point3() {
        show(1.3f)
        assertLastLineWhole()
    }

    @Test
    fun theLastLineOfTheLegendIsWholeAtFontScale2() {
        show(2.0f)
        assertLastLineWhole()
    }

    @Test
    @Config(qualifiers = "de-w320dp-h480dp-mdpi")
    fun theLastLineOfTheLegendIsWholeOnASmallScreen() {
        show(1.0f)
        assertLastLineWhole()
    }

    @Test
    @Config(qualifiers = "de-w320dp-h480dp-mdpi")
    fun theLastLineOfTheLegendIsWholeOnASmallScreenWithFontScale2() {
        show(2.0f)
        assertLastLineWhole()
    }
}
