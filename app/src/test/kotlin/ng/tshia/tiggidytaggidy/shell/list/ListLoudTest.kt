package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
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
        compose.onNodeWithContentDescription("Letzten Lauf zurücknehmen").assertExists()
        assertEquals(
            without,
            compose.onNodeWithText("Deine Songs").fetchSemanticsNode().boundsInRoot,
        )
    }
}
