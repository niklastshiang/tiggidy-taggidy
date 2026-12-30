package ng.tshia.tiggidytaggidy.shell.list

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import java.io.File
import java.time.LocalDate
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.parts.segmentedCorners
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
 * The line below a row's strip in native graphics, at font scale 1.0 and 2.0, with the long German
 * lead of "nothing found, asked again on a date": the tail (more missing, low quality, declined) is
 * whole, the lead is the part that is cut (SPEC-standings 26 and 27, the twelve rows of the table).
 * The pictures go into `app/build/pictures/app-shell-105/` for the eye.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class RowNoteLayoutTest {
    @get:Rule val compose = createComposeRule()

    private val nothing = LyricsLine.NothingFound(LocalDate.of(2026, 12, 12))
    private val lyricsItem = BarItem.SYNCED_LYRICS

    /**
     * One case of the table: the row, the text of the lead (a start of it; null where the mark says
     * it, SPEC-song-status 1) and of the tail.
     */
    private class Case(val number: Int, val row: SongRow, val lead: String?, val tail: String?)

    private fun cases(de: Boolean): List<Case> {
        fun t(en: String, german: String) = if (de) german else en
        val cover = BarItem.COVER
        val mood = BarItem.MOOD
        val declined = t("1 declined", "1 abgelehnt")
        return listOf(
            Case(1, noteRow(id = 1), null, null),
            Case(2, noteRow(id = 2, declined = 1), null, declined),
            Case(
                3,
                noteRow(id = 3, missing = listOf(lyricsItem), lyrics = LyricsLine.Queued),
                t("Lyrics: queued", "Songtext: eingereiht"),
                null,
            ),
            Case(
                4,
                noteRow(
                    id = 4,
                    missing = listOf(lyricsItem, cover, mood),
                    lyrics = LyricsLine.Queued,
                    moreGaps = 2,
                ),
                t("Lyrics: queued", "Songtext: eingereiht"),
                t("2 more missing", "2 weitere fehlen"),
            ),
            Case(
                5,
                noteRow(
                    id = 5,
                    missing = listOf(lyricsItem, cover),
                    lyrics = nothing,
                    moreGaps = 1,
                ),
                t("Lyrics: nothing found", "Songtext: nichts gefunden"),
                t("1 more missing", "1 weiterer fehlt"),
            ),
            Case(
                6,
                noteRow(
                    id = 6,
                    missing = listOf(lyricsItem),
                    lyrics = LyricsLine.Failed,
                    declined = 1,
                ),
                t("Lyrics: failed", "Songtext: fehlgeschlagen"),
                declined,
            ),
            Case(
                7,
                noteRow(id = 7, missing = listOf(cover, mood)),
                t("Missing: cover, mood", "Fehlt: Cover, Stimmung"),
                null,
            ),
            Case(
                8,
                noteRow(id = 8, missing = listOf(cover), declined = 1),
                t("Missing: cover", "Fehlt: Cover"),
                declined,
            ),
            Case(
                9,
                noteRow(id = 9, lowQuality = true),
                t("Sound quality is low", "Klangqualität ist niedrig"),
                null,
            ),
            Case(
                10,
                noteRow(id = 10, missing = listOf(cover), lowQuality = true),
                t("Missing: cover", "Fehlt: Cover"),
                t("sound quality low", "Klangqualität niedrig"),
            ),
            Case(
                11,
                noteRow(
                    id = 11,
                    missing = listOf(BarItem.ALBUM, BarItem.YEAR, mood),
                    suggestions = 2,
                    manual = true,
                    moreGaps = 1,
                ),
                t("2 suggestions", "2 Vorschläge"),
                t("1 more missing", "1 weiterer fehlt"),
            ),
            Case(
                12,
                noteRow(
                    id = 12,
                    missing = listOf(BarItem.ALBUM, BarItem.YEAR),
                    suggestions = 2,
                    manual = true,
                    declined = 1,
                ),
                t("2 suggestions", "2 Vorschläge"),
                declined,
            ),
            Case(
                13,
                noteRow(id = 13, open = true, declined = 1),
                t("Sound quality not measured yet", "Klangqualität noch nicht gemessen"),
                declined,
            ),
        )
    }

    private fun inRow(number: Int, text: String): SemanticsMatcher =
        hasText(text, substring = true) and hasAnyAncestor(hasTestTag("row$number"))

    private fun layoutOf(number: Int, text: String): Pair<TextLayoutResult, Float> {
        val node = compose.onNode(inRow(number, text), useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        val _ = node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.first() to node.boundsInRoot.right
    }

    private fun check(de: Boolean, scale: Float, dark: Boolean = false, width: String = "") {
        val cases = cases(de)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                TiggidyTheme(darkTheme = dark) {
                    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.background) {
                        Column(Modifier.testTag("all")) {
                            for (case in cases) {
                                Box(Modifier.testTag("row${case.number}")) {
                                    SongRowView(
                                        case.row.copy(
                                            title =
                                                "A song with a really long title that cannot fit",
                                        ),
                                        ThumbnailLoader { null },
                                        {},
                                        {},
                                        segmentedCorners(case.number - 1, cases.size),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val rootWidth = compose.onNodeWithTag("all").fetchSemanticsNode().boundsInRoot.right
        for (case in cases) {
            if (case.lead == null) {
                // Nothing but the tail, whole, without a dot before it.
                case.tail?.let { tail ->
                    val (layout, right) = layoutOf(case.number, tail)
                    assertFalse("row ${case.number} tail is whole", layout.isLineEllipsized(0))
                    assertTrue("row ${case.number} tail is inside the row", right <= rootWidth)
                }
                compose
                    .onAllNodes(
                        hasTestTag(ROW_NOTE_DOT) and
                            hasAnyAncestor(hasTestTag("row${case.number}")),
                        useUnmergedTree = true,
                    )
                    .assertCountEquals(0)
                continue
            }
            val (lead, _) = layoutOf(case.number, case.lead)
            val leadNode = compose.onNode(inRow(case.number, case.lead), useUnmergedTree = true)
            val leadBounds = leadNode.fetchSemanticsNode().boundsInRoot
            // The lead is whole whenever two lines hold it; only then it is cut (SPEC-standings
            // 26).
            assertTrue("row ${case.number} lead has at most two lines", lead.lineCount <= 2)
            if (scale <= 1f) {
                assertFalse(
                    "row ${case.number} lead is whole",
                    lead.isLineEllipsized(lead.lineCount - 1),
                )
            }
            case.tail?.let { tail ->
                val (layout, right) = layoutOf(case.number, tail)
                assertEquals("row ${case.number} tail is one line", 1, layout.lineCount)
                assertFalse("row ${case.number} tail is whole", layout.isLineEllipsized(0))
                assertEquals(
                    "row ${case.number} tail shows every character",
                    tail.length,
                    layout.getLineEnd(0),
                )
                assertTrue("row ${case.number} tail is inside the row", right <= rootWidth)
                // Beside the lead, or under it: never over it.
                val tailBounds =
                    compose
                        .onNode(inRow(case.number, tail), useUnmergedTree = true)
                        .fetchSemanticsNode()
                        .boundsInRoot
                assertTrue(
                    "row ${case.number} tail does not cover the lead",
                    tailBounds.left >= leadBounds.right || tailBounds.top >= leadBounds.bottom - 1f,
                )
                // A tail beside the lead is joined to it by a small dot between them; a tail on a
                // line of its own begins with its first word and has no dot anywhere (review fix
                // F19: no lone "·" at the start of a line).
                val dots =
                    compose.onAllNodes(
                        hasTestTag(ROW_NOTE_DOT) and
                            hasAnyAncestor(hasTestTag("row${case.number}")),
                        useUnmergedTree = true,
                    )
                val shown =
                    compose
                        .onNode(inRow(case.number, tail), useUnmergedTree = true)
                        .fetchSemanticsNode()
                        .config[SemanticsProperties.Text]
                        .first()
                        .text
                assertEquals("row ${case.number} the tail is its words only", tail, shown)
                if (tailBounds.top >= leadBounds.bottom - 1f) {
                    dots.assertCountEquals(0)
                } else {
                    dots.assertCountEquals(1)
                    val dot = dots[0].fetchSemanticsNode().boundsInRoot
                    assertTrue(
                        "row ${case.number} the dot stands between lead and tail",
                        dot.left >= leadBounds.right && dot.right <= tailBounds.left,
                    )
                }
            }
        }
        val image = compose.onNodeWithTag("all").captureToImage().asAndroidBitmap()
        val dir = File("build/pictures/app-shell-105").apply { mkdirs() }
        val name =
            (if (de) "de" else "en") +
                (if (width.isEmpty()) "" else "-w$width") +
                (if (scale > 1f) "-scale2" else "") +
                if (dark) "-dark" else ""
        File(dir, "rows-$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    // A Pixel 6 is 411 dp wide: the width of the tester's phone (review of 2026-12-23).
    @Test
    @Config(qualifiers = "de-w411dp-h2400dp-xhdpi")
    fun germanOnAPixel6AtNormalSize() = check(de = true, scale = 1f, width = "411")

    @Test
    @Config(qualifiers = "de-w411dp-h2400dp-xhdpi")
    fun germanOnAPixel6AtTwiceTheSize() = check(de = true, scale = 2f, width = "411")

    @Test fun englishAtNormalSize() = check(de = false, scale = 1f)

    @Test fun englishAtTwiceTheSize() = check(de = false, scale = 2f)

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun germanAtNormalSize() = check(de = true, scale = 1f)

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun germanAtTwiceTheSize() = check(de = true, scale = 2f)

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun germanAtTwiceTheSizeInTheDark() = check(de = true, scale = 2f, dark = true)
}
