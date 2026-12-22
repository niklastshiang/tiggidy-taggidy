package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.width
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

/** The list's top with real glyph widths (CLAUDE.md, layouts that depend on text widths). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h915dp-xhdpi")
class ListLoudTest {
    @get:Rule val compose = createComposeRule()

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val _ = fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        return results.single()
    }

    @Test
    fun theTitleKeepsItsPlaceWhenTheUndoButtonComesAndGoes() {
        // Seen on the Pixel 6, 2026-12-03: with the third button the title lost room and broke
        // into two lines, and went back to one when the button left.
        var state by mutableStateOf(mainState().copy(lastRunSongs = 0))
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                ListScreen(
                    state,
                    { null },
                    onOpenSong = {},
                    onOpenSettings = {},
                    onToggleFilter = {},
                    onToggleExisting = {},
                    onFix = {},
                    onCancel = {},
                    onStartSync = {},
                )
            }
        }
        val without = compose.onNodeWithText("Deine Songs").fetchSemanticsNode().boundsInRoot
        compose.runOnUiThread { state = mainState().copy(lastRunSongs = 2) }
        compose.onNodeWithContentDescription("Letzten Lauf rückgängig machen").assertExists()
        assertEquals(
            without,
            compose.onNodeWithText("Deine Songs").fetchSemanticsNode().boundsInRoot,
        )
    }

    private fun show(state: ListState) = compose.setContent {
        TiggidyTheme(darkTheme = false) {
            ListScreen(
                state,
                { null },
                onOpenSong = {},
                onOpenSettings = {},
                onToggleFilter = {},
                onToggleExisting = {},
                onFix = {},
                onCancel = {},
                onStartSync = {},
            )
        }
    }

    /** The title's text as laid out: every word on a line of its own at most, nothing cut. */
    private fun theTitleIsWhole(title: String) {
        show(mainState().copy(lastRunSongs = 2))
        val layout = compose.onNodeWithText(title).layout()
        assertFalse("the title is cut", layout.hasVisualOverflow)
        for (line in 0 until layout.lineCount - 1) {
            assertEquals("a word is broken", ' ', title[layout.getLineEnd(line) - 1])
        }
    }

    @Test fun theGermanTitleIsWholeNextToFourButtons() = theTitleIsWhole("Deine Songs")

    @Test
    @Config(qualifiers = "w412dp-h915dp-xhdpi")
    fun theEnglishTitleIsWholeNextToFourButtons() = theTitleIsWhole("Your songs")

    /** The hint is hidden from a screen reader, so its width is measured, not looked up. */
    private fun theHintFits(hint: String) {
        lateinit var measurer: TextMeasurer
        compose.setContent {
            measurer = rememberTextMeasurer()
            TiggidyTheme(darkTheme = false) { SearchField(TextFieldState(), false, {}) }
        }
        val room = compose.onNodeWithContentDescription(hint).getBoundsInRoot().width
        val needed =
            with(compose.density) {
                measurer.measure(hint, TextStyle(fontSize = 17.sp)).size.width.toDp()
            }
        assertTrue("$hint needs $needed and has $room", needed <= room)
    }

    @Test fun theGermanHintFits() = theHintFits("Titel, Interpret oder Album")

    @Test
    @Config(qualifiers = "w412dp-h915dp-xhdpi")
    fun theEnglishHintFits() = theHintFits("Title, artist or album")
}
