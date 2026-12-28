package ng.tshia.tiggidytaggidy.shell.parts

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The louder look's building blocks. Native graphics, because the hero title picks its size by real
 * glyph widths.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class LoudTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun aGroupOfRowsIsRoundOutsideAndNearlySquareBetween() {
        assertEquals(RowCorners(28.dp, 6.dp), segmentedCorners(0, 3))
        assertEquals(RowCorners(6.dp, 6.dp), segmentedCorners(1, 3))
        assertEquals(RowCorners(6.dp, 28.dp), segmentedCorners(2, 3))
        assertEquals(RowCorners(20.dp, 20.dp), segmentedCorners(0, 1, outer = 20.dp))
    }

    @Test
    fun motionIsAllowedUnlessTheSystemRemovesAnimations() {
        assertTrue(motionAllowed(context))
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        assertFalse(motionAllowed(context))
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0.5f,
        )
        assertTrue(motionAllowed(context))
    }

    private fun layoutOf(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val _ =
            compose
                .onNodeWithText(text, useUnmergedTree = true)
                .fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult]
                .action!!(results)
        return results.single()
    }

    private fun hero(text: String, width: Int = 300) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) { Box(Modifier.width(width.dp)) { HeroText(text) } }
        }
    }

    @Test
    fun aShortHeroTitleHasTheFullSize() {
        hero("Your songs")
        val layout = layoutOf("Your songs")
        assertEquals(45.sp, layout.layoutInput.style.fontSize)
        assertFalse(layout.didOverflowHeight)
        assertFalse(layout.isLineEllipsized(layout.lineCount - 1))
    }

    @Test
    fun aHeroTitleThatNeedsMoreThanTwoLinesShrinksUntilItFits() {
        // Three lines at 45 sp in 300 dp, two at 34 sp.
        val text = "Einstellungen und Einrichtung"
        hero(text, width = 260)
        val layout = layoutOf(text)
        assertTrue(layout.layoutInput.style.fontSize < 45.sp)
        assertTrue(layout.lineCount <= 2)
        assertFalse(layout.didOverflowHeight)
        assertFalse(layout.isLineEllipsized(layout.lineCount - 1))
    }

    @Test
    fun aHeroTitleShrinksBeforeItsWordIsBrokenInTwo() {
        // At 45 sp the word would go on in a second line, which two lines allow.
        hero("Einstellungen", width = 260)
        val layout = layoutOf("Einstellungen")
        assertEquals(40.sp, layout.layoutInput.style.fontSize)
        assertEquals(1, layout.lineCount)
    }

    @Test
    fun aHeroTitleThatFitsNowhereEndsWithAnEllipsisAtTheSmallestSize() {
        val text = "Donaudampfschifffahrtsgesellschaftskapitänsmützenabzeichen und noch mehr Wörter"
        hero(text, width = 260)
        val layout = layoutOf(text)
        assertEquals(34.sp, layout.layoutInput.style.fontSize)
        assertEquals(2, layout.lineCount)
        assertTrue(layout.isLineEllipsized(1))
    }

    @Test
    fun theMainButtonIs56HighAndClicks() {
        var clicks = 0
        compose.setContent {
            TiggidyTheme(darkTheme = false) { MainButton("Show all 31 lines", { clicks++ }) }
        }
        compose
            .onNodeWithText("Show all 31 lines")
            .assertHasClickAction()
            .assertHeightIsAtLeast(56.dp)
            .performClick()
        assertEquals(1, clicks)
    }
}
