package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
 * The song view with texts that are too long, in native graphics mode: real glyph widths decide
 * what shrinks, wraps or is cut (CLAUDE.md, layouts that depend on text widths).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
class SongLoudTest {
    @get:Rule val compose = createComposeRule()

    private val longTitle = "Donaudampfschifffahrtsgesellschaftskapitän und die sehr lange Reise"
    private val longAlbum = "Die gesammelten Werke der Donaudampfschifffahrtsgesellschaft, Band 12"

    private fun show(state: SongState) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) { SongScreen(state, null, onBack = {}, onRetry = {}) }
        }
    }

    private fun layout(node: SemanticsNode): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!(results)
        return results.single()
    }

    @Test
    fun aLongTitleShrinksToTheSmallestStepAndEndsWithAnEllipsis() {
        show(songState(teardrop().copy(title = longTitle, album = "Kurz")))
        val title =
            compose
                .onAllNodesWithText(longTitle, useUnmergedTree = true)
                .fetchSemanticsNodes()
                .map {
                    layout(it)
                }
        val hero = title.single { it.layoutInput.style.fontSize == 34.sp }
        assertEquals(2, hero.lineCount)
        assertTrue(hero.isLineEllipsized(1))
        // The artist starts below the title, not on it.
        val heroNode =
            compose
                .onAllNodesWithText(longTitle, useUnmergedTree = true)
                .fetchSemanticsNodes()
                .first()
        // The artist under the title is the first of the two (the other is the tag's value).
        val artist =
            compose
                .onAllNodesWithText("Massive Attack", useUnmergedTree = true)
                .fetchSemanticsNodes()
                .minBy { it.boundsInRoot.top }
        assertTrue(artist.boundsInRoot.top >= heroNode.boundsInRoot.bottom - 1f)
    }

    @Test
    fun aLongTagValueWrapsBesideItsMarkAndStaysOnTheScreen() {
        show(songState(teardrop().copy(album = longAlbum)))
        val value = compose.onNodeWithText(longAlbum, useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(layout(value).lineCount > 1)
        assertFalse(layout(value).hasVisualOverflow)
        val marks =
            compose
                .onAllNodesWithContentDescription("Erfüllt", useUnmergedTree = true)
                .fetchSemanticsNodes()
        assertTrue(marks.isNotEmpty())
        for (mark in marks) assertFalse(mark.boundsInRoot.overlaps(value.boundsInRoot))
        val width = with(compose.density) { 412.dp.toPx() }
        assertTrue(value.boundsInRoot.right <= width)
    }
}
