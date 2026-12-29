package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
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
 * The version drawn large on the tile "About" stays inside its cookie, which is as wide as the
 * picture is high (88 dp on the tile), for a number with two parts and at font scale 2.0. Native
 * graphics, because the default mode measures text without real glyph widths.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h568dp-xhdpi")
class VersionPictureTest {
    @get:Rule val compose = createComposeRule()

    private fun assertInsideTheCookie(version: String, fontScale: Float) {
        RuntimeEnvironment.setFontScale(fontScale)
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                VersionPicture(version, Modifier.fillMaxWidth().height(88.dp))
            }
        }
        val node = compose.onNodeWithText(version).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!(results)
        val layout = results.single()
        val cookie = 88 * RuntimeEnvironment.getApplication().resources.displayMetrics.density
        val width = layout.getLineRight(0) - layout.getLineLeft(0)
        assertEquals(1, layout.lineCount)
        assertTrue("$version is $width wide in a cookie of $cookie", width <= cookie * 0.85f)
        assertFalse("$version is too high", layout.didOverflowHeight)
        assertTrue("$version is cut", width <= layout.size.width + 1)
    }

    @Test fun releaseTenFits() = assertInsideTheCookie("10.0", 1f)

    @Test fun releaseTenFitsWithTheLargestFont() = assertInsideTheCookie("10.0", 2f)

    @Test fun aLongNumberFitsWithTheLargestFont() = assertInsideTheCookie("12.34", 2f)
}
