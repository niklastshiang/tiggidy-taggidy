package ng.tshia.tiggidytaggidy.shell.parts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.shell.list.SongCardView
import ng.tshia.tiggidytaggidy.shell.list.SongRow
import ng.tshia.tiggidytaggidy.shell.list.SongRowView
import ng.tshia.tiggidytaggidy.shell.list.ThumbnailLoader
import ng.tshia.tiggidytaggidy.shell.list.row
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

/** The "E" behind the title (SPEC-explicit 3). Native graphics, because real widths decide. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class ExplicitMarkTest {
    @get:Rule val compose = createComposeRule()

    private val long = "A title that is far too long for one line of a phone held upright"

    private fun show(width: Int = 412, content: @Composable () -> Unit) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) { Box(Modifier.width(width.dp)) { content() } }
        }
    }

    private fun mark(): Rect =
        compose
            .onNodeWithTag(EXPLICIT_MARK, useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot

    private fun marks() =
        compose
            .onAllNodes(
                hasTestTag(EXPLICIT_MARK),
                useUnmergedTree = true,
            )
            .fetchSemanticsNodes()
            .size

    private val Int.px
        get() = this * 2f

    private val loader = ThumbnailLoader { null }

    @Composable
    private fun Compact(row: SongRow) = SongRowView(row, loader, {}, {}, RowCorners(6.dp, 6.dp))

    @Composable private fun Large(row: SongRow) = SongCardView(row, loader, {}, {})

    @Test
    fun theMarkStandsRightBehindAShortTitle() {
        show { Compact(row(1, "Short").copy(explicit = true)) }
        val title = compose.onNodeWithText("Short", useUnmergedTree = true).fetchSemanticsNode()
        assertEquals(6.px + title.boundsInRoot.right, mark().left, 1f)
        assertEquals(16.px, mark().width, 1f)
        assertEquals(title.boundsInRoot.center.y, mark().center.y, 2f)
    }

    @Test
    fun aLongTitleIsCutBeforeTheMarkInARow() {
        show { Compact(row(1, long).copy(explicit = true)) }
        assertCutBeforeTheMark(right = 412 - 12 - 14, size = 16)
    }

    @Test
    fun aLongTitleIsCutBeforeTheMarkInALargeCardWithItsCookie() {
        show { Large(row(1, long).copy(explicit = true)) }
        // The cookie of a song that meets the bar stands behind it.
        assertCutBeforeTheMark(right = 412 - 12 - 14 - 8 - 28, size = 20)
    }

    private fun assertCutBeforeTheMark(right: Int, size: Int) {
        val title = compose.onNodeWithText(long, useUnmergedTree = true).fetchSemanticsNode()
        assertTrue("${title.boundsInRoot} ${mark()}", title.boundsInRoot.right <= mark().left)
        assertEquals(size.px, mark().width, 1f)
        assertTrue("${mark()}", mark().right <= right.px + 1f)
        assertTrue(layoutOf(title.config[SemanticsActions.GetTextLayoutResult].action!!).cut())
    }

    private fun TextLayoutResult.cut() = isLineEllipsized(lineCount - 1)

    private fun layoutOf(action: (MutableList<TextLayoutResult>) -> Boolean): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        assertTrue(action(results))
        return results.single()
    }

    @Test
    fun aSongWithoutTheMarkHasNone() {
        show {
            Compact(row(1, "Short"))
            Large(row(2, "Other"))
            HeroText("Title")
        }
        assertEquals(0, marks())
    }

    @Test
    fun aScreenReaderHearsItAfterTheTitle() {
        show { Compact(row(1, "Short", "Band").copy(explicit = true)) }
        assertEquals(listOf("Short", "explicit", "Band"), spokenOfTheRow())
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun aScreenReaderHearsItInGerman() {
        show { Large(row(1, "Kurz", "Band").copy(explicit = true)) }
        assertEquals(listOf("Kurz", "explizit", "Band"), spokenOfTheRow())
    }

    private fun spokenOfTheRow() =
        compose
            .onNode(hasClickAction() and hasText("Band"))
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .map { it.text }

    private fun heading() = compose.onNode(isHeading(), useUnmergedTree = true).fetchSemanticsNode()

    private fun headingText() =
        heading().config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text }

    @Test
    fun theSongViewsTitleHasItBehindItsLastWord() {
        show(width = 372) { HeroText("Concrete Summer", explicit = true) }
        assertEquals("Concrete Summer explicit", headingText())
        // Said once, by the title.
        assertEquals(
            1,
            compose
                .onAllNodes(hasText("explicit", substring = true), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .size,
        )
        val layout = layoutOf(heading().config[SemanticsActions.GetTextLayoutResult].action!!)
        assertEquals(45.sp, layout.layoutInput.style.fontSize)
        assertFalse(layout.cut())
        val place = checkNotNull(layout.placeholderRects.single())
        assertEquals(mark().left, heading().boundsInRoot.left + place.left, 1f)
        // Two thirds of the title's size.
        assertEquals(30.px, mark().width, 2f)
    }

    @Test
    fun theMarkNeverStandsAloneOnALine() {
        // At each of these widths the last word and the mark are on one line.
        val widths = (200..372 step 4).toList()
        val shown = mutableIntStateOf(widths.first())
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                Box(Modifier.width(shown.intValue.dp)) { HeroText("Long Summer", explicit = true) }
            }
        }
        for (width in widths) {
            shown.intValue = width
            compose.waitForIdle()
            val layout = layoutOf(heading().config[SemanticsActions.GetTextLayoutResult].action!!)
            val text = layout.layoutInput.text.text
            assertEquals(
                "$width",
                layout.getLineForOffset(text.indexOf("mmer")),
                layout.getLineForOffset(text.lastIndex),
            )
        }
    }

    @Test
    fun aTitleThatFitsNowhereIsCutBeforeTheMarkAndStillReadWhole() {
        show(width = 300) { HeroText("$long and goes on after it", explicit = true) }
        assertEquals(
            listOf("$long and goes on after it explicit"),
            heading().config[SemanticsProperties.ContentDescription],
        )
        assertTrue(headingText(), headingText().endsWith("… explicit"))
        val bounds = heading().boundsInRoot
        assertEquals(1, marks())
        assertTrue("${mark()} in $bounds", mark().right <= bounds.right + 1f)
        assertTrue("${mark()} in $bounds", mark().bottom <= bounds.bottom + 1f)
        // It is on the second line, and the title fills the place before it.
        assertTrue("${mark()} in $bounds", mark().top > bounds.center.y - 1f)
        assertTrue("${mark()} in $bounds", mark().left > bounds.left + 100.px)
    }

    @Test
    fun aTextIsCutToTheLongestStartThatFits() {
        fun cut(text: String, room: Int) = cutToFit(text) { it.length <= room }
        assertEquals("abc…", cut("abcdef", 4))
        assertEquals("ab…", cut("ab cdef", 4))
        assertEquals("…", cut("abcdef", 1))
        assertEquals("…", cut("abcdef", 0))
        // Not between the two halves of one character.
        assertEquals("a…", cut("a🎵b", 3))
        assertEquals("a🎵…", cut("a🎵b", 4))
    }
}
