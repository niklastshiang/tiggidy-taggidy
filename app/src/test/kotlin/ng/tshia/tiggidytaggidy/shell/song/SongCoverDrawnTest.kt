package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.File
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.shell.theme.LightColorScheme
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * What only real drawing shows, at the Pixel 6's width (412 dp): the two buttons under the cover
 * have each text whole on one line, and a swiped picture has the cover's round corners
 * (expressive-look 16). Native graphics, because the default mode measures text without real glyph
 * widths.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class SongCoverDrawnTest {
    @get:Rule val compose = createComposeRule()

    private val red =
        Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
            .apply { eraseColor(android.graphics.Color.RED) }
            .asImageBitmap()

    /** The song view with the file's cover alone, swiped to the end. */
    private fun showEnd(topInset: Dp = 0.dp, fontScale: Float = 1f) {
        val state = songState(teardrop())
        val swipe = SwipeView(listOf(SwipePage(null, red, null)), null)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TiggidyTheme(darkTheme = false) {
                    SongScreen(state, red, {}, swipe = swipe, topInset = topInset)
                }
            }
        }
        compose.onNodeWithTag("cover").performTouchInput { swipeLeft() }
        compose.waitForIdle()
    }

    /** Each text is whole on one line: nothing wrapped, ellipsised or cut. */
    private fun assertWhole(vararg texts: String) {
        showEnd()
        for (text in texts) {
            val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            val results = mutableListOf<TextLayoutResult>()
            val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!(results)
            val layout = results.single()
            val paragraph = layout.multiParagraph
            assertEquals("$text lines", 1, paragraph.lineCount)
            assertTrue(
                "$text needs ${paragraph.maxIntrinsicWidth} px of ${paragraph.width}",
                paragraph.maxIntrinsicWidth <= paragraph.width,
            )
        }
    }

    /**
     * The end of the swipe at font scale 2.0, into `app/build/pictures/app-shell-148/` for the eye.
     */
    private fun picture(language: String) {
        showEnd(topInset = 40.dp, fontScale = 2f)
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/pictures/app-shell-148").apply { mkdirs() }
        File(dir, "$language-cover-swipe-end-scale2.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(image.width > 0 && image.height > 200)
    }

    @Test
    fun englishTextsAreWhole() =
        assertWhole(
            "Picture from file",
            "Covers on COV (browser)",
            "The cover in the file stays",
        )

    /**
     * At twice the font size the tile labels may wrap but are never cut: no line ellipsised, no
     * more than two lines, the text inside its tile and the tile inside the screen.
     */
    private fun assertNotCutAtTwiceTheFontSize(vararg texts: String) {
        showEnd(topInset = 40.dp, fontScale = 2f)
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        for (text in texts) {
            val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            val results = mutableListOf<TextLayoutResult>()
            val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!(results)
            val layout = results.single()
            assertTrue(
                "$text is ellipsised",
                (0 until layout.lineCount).none { layout.isLineEllipsized(it) },
            )
            assertTrue("$text needs more than two lines", layout.lineCount <= 2)
            assertEquals(text.length, layout.layoutInput.text.length)
            val box = node.boundsInRoot
            val tile = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
            assertTrue(
                "$text sticks out of its tile: $box in $tile",
                box.top >= tile.top - 1 &&
                    box.bottom <= tile.bottom + 1 &&
                    box.left >= tile.left - 1 &&
                    box.right <= tile.right + 1,
            )
            assertTrue(
                "$text lies outside the screen: $box in $root",
                box.top >= root.top &&
                    box.bottom <= root.bottom &&
                    box.left >= root.left &&
                    box.right <= root.right,
            )
        }
    }

    @Test
    fun theEnglishTileLabelsAreNotCutAtTwiceTheFontSize() =
        assertNotCutAtTwiceTheFontSize("Picture from file", "Covers on COV (browser)")

    @Test
    @Config(qualifiers = "de-w412dp-h3200dp-xhdpi")
    fun theGermanTileLabelsAreNotCutAtTwiceTheFontSize() =
        assertNotCutAtTwiceTheFontSize("Bild aus Datei", "Cover auf COV (Browser)")

    @Test fun theEnglishEndAtTwiceTheFontSizeIsDrawn() = picture("en")

    @Test
    @Config(qualifiers = "de-w412dp-h3200dp-xhdpi")
    fun theGermanEndAtTwiceTheFontSizeIsDrawn() = picture("de")

    @Test
    @Config(qualifiers = "de-w412dp-h3200dp-xhdpi")
    fun germanTextsAreWhole() =
        assertWhole(
            "Bild aus Datei",
            "Cover auf COV (Browser)",
            "Das Cover in der Datei bleibt",
        )

    @Test
    fun atTheEndTheRightQuarterOfTheLastCoverStaysInView() {
        showEnd()
        val drawn = compose.onNodeWithTag("cover").captureToImage().toPixelMap()
        val quarter = drawn.width / 4
        val y = drawn.height / 4
        assertEquals(Color.Red, drawn[quarter - 4, y])
        assertEquals(LightColorScheme.background, drawn[quarter + 4, y])
        // Its round corner is there, so it is the cover's right side.
        assertEquals(LightColorScheme.background, drawn[quarter - 4, drawn.height - 4])
        assertEquals(Color.Red, drawn[4, drawn.height - 4])
    }

    @Test
    fun theTwoWaysByHandAreTilesInTheMiddleOfThePlaceBesideTheCover() {
        showEnd(topInset = 40.dp)
        fun bounds(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
        val cover = compose.onNodeWithTag("cover").fetchSemanticsNode().boundsInRoot
        val pick = bounds("Picture from file")
        val cov = bounds("Covers on COV (browser)")
        val dp = cover.width / 412
        val drawn = compose.onNodeWithTag("cover").captureToImage().toPixelMap()
        assertEquals(pick.top - 40 * dp, cover.bottom - cov.bottom, 2f)
        assertEquals(132 * dp, pick.height, 1f)
        assertEquals(132 * dp, cov.height, 1f)
        assertEquals(12 * dp, cov.top - pick.bottom, 1f)
        for (tile in listOf(pick, cov)) {
            assertEquals(cover.width / 4 + 20 * dp, tile.left, 1f)
            assertEquals(cover.right - 20 * dp, tile.right, 1f)
            // Every corner is equally round: the ground shows 8 dp in from it, the tile 14 dp in.
            for ((inset, ground) in listOf(8 * dp to true, 14 * dp to false)) {
                for (x in listOf(tile.left + inset, tile.right - inset)) {
                    for (y in listOf(tile.top + inset, tile.bottom - inset)) {
                        val colour = drawn[(x - cover.left).toInt(), (y - cover.top).toInt()]
                        assertEquals("$x, $y", ground, colour == LightColorScheme.background)
                    }
                }
            }
        }
    }

    @Test
    fun aSwipedPictureHasTheCoversRoundCorners() {
        val pages =
            listOf(
                SwipePage(null, red, null),
                SwipePage(Candidate.OwnPicture(byteArrayOf(7)), red, null),
            )
        val state = songState(teardrop())
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SongScreen(state, red, {}, swipe = SwipeView(pages, null, picks = 1))
            }
        }
        compose.onNodeWithText("Your own picture").assertExists()
        val drawn = compose.onNodeWithTag("cover").captureToImage().toPixelMap()
        assertEquals(Color.Red, drawn[drawn.width / 2, drawn.height - 4])
        for (x in listOf(3, drawn.width - 4)) {
            assertEquals(LightColorScheme.background, drawn[x, drawn.height - 4])
        }
    }
}
