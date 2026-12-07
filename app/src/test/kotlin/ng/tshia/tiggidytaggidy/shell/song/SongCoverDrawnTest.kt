package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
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

    private fun assertWhole(vararg texts: String) {
        val state = songState(teardrop())
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SongScreen(state, cover = null, onBack = {}, onRetry = {})
            }
        }
        val tops = texts.map { text ->
            val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            val results = mutableListOf<TextLayoutResult>()
            val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!(results)
            val paragraph = results.single().multiParagraph
            assertEquals("$text lines", 1, paragraph.lineCount)
            assertTrue(
                "$text needs ${paragraph.maxIntrinsicWidth} px of ${paragraph.width}",
                paragraph.maxIntrinsicWidth <= paragraph.width,
            )
            node.positionInRoot.y
        }
        assertEquals("one row", 1, tops.distinct().size)
    }

    @Test fun englishTextsAreWhole() = assertWhole("Picture from file", "Search on COV")

    @Test
    @Config(qualifiers = "de-w412dp-h3200dp-xhdpi")
    fun germanTextsAreWhole() = assertWhole("Bild aus Datei", "Auf COV suchen")

    @Test
    fun aLongNameDoesNotMoveTheButtons() {
        val archive = { title: String ->
            val candidate = Candidate.FromArchive(byteArrayOf(3), "release/r", title, 1999, true)
            val pages = listOf(SwipePage(null, null, null), SwipePage(candidate, null, null))
            SwipeView(pages, null, picks = 1)
        }
        val swipe = mutableStateOf(archive("Short"))
        val state = songState(teardrop())
        compose.setContent {
            TiggidyTheme(darkTheme = false) { SongScreen(state, null, {}, {}, swipe = swipe.value) }
        }
        fun top() =
            compose.onNodeWithText("Picture from file").fetchSemanticsNode().positionInRoot.y
        compose.onNodeWithText("Short · 1999 · compilation").assertExists()
        val before = top()
        val long = "A very long album title ".repeat(6).trim()
        swipe.value = archive(long)
        compose.onNodeWithText("$long · 1999 · compilation").assertExists()
        assertEquals(before, top())
    }

    @Test
    fun aSwipedPictureHasTheCoversRoundCorners() {
        val red =
            Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
                .apply { eraseColor(android.graphics.Color.RED) }
                .asImageBitmap()
        val pages =
            listOf(
                SwipePage(null, red, null),
                SwipePage(Candidate.OwnPicture(byteArrayOf(7)), red, null),
            )
        val state = songState(teardrop())
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SongScreen(state, red, {}, {}, swipe = SwipeView(pages, null, picks = 1))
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
