package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import ng.tshia.tiggidytaggidy.shell.hasClickLabel
import ng.tshia.tiggidytaggidy.shell.parts.DONE_MARK
import ng.tshia.tiggidytaggidy.shell.settings.Grouping
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The header of a complete group, with real glyph widths (SPEC-long-list 6 and 15). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class ListFoldTest {
    @get:Rule val compose = createComposeRule()

    private val toggled = mutableListOf<GroupId>()
    private val week = groupId(false, Grouping.WEEK, LocalDate.of(2026, 11, 18))
    private val label = GroupLabel.Week(47, 2026)

    private fun complete(folded: Boolean, total: Int = 12) =
        SongGroup(
            label,
            if (folded) emptyList() else List(total) { row(it, "Song $it") },
            total,
            fold = GroupFold.Complete(week, folded),
        )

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
                onToggleGroup = { toggled += it },
            )
        }
    }

    private fun new(vararg groups: SongGroup) =
        mainState().copy(progress = null, newSongs = groups.toList(), existing = emptyExisting)

    @Test
    fun aFoldedGroupIsItsHeaderWhichSaysSoAndUnfoldsIt() {
        show(new(complete(folded = true)))
        compose
            .onNodeWithText("Week 47 · 2026")
            .assertIsDisplayed()
            .assert(isHeading())
            .assert(hasStateDescription("Folded"))
            .assert(hasClickLabel("Show the songs"))
            .assertHeightIsAtLeast(64.dp)
            .performClick()
        compose.onNodeWithText("12 songs").assertExists()
        // The mark says it to the eye, the words to a screen reader (SPEC-song-status 2).
        compose.onNodeWithContentDescription("12 songs · all meet the bar").assertExists()
        compose.onNodeWithTag(DONE_MARK, useUnmergedTree = true).assertExists()
        assertEquals(listOf(week), toggled)
    }

    @Test
    fun anUnfoldedGroupHasItsRowsAndCanBeFoldedAgain() {
        show(new(complete(folded = false, total = 1)))
        compose.onNodeWithText("Song 0").assertIsDisplayed()
        compose
            .onNodeWithContentDescription("1 song · meets the bar")
            .assert(hasStateDescription("Open"))
            .assert(hasClickLabel("Hide the songs"))
            .performClick()
        assertEquals(listOf(week), toggled)
    }

    @Test
    fun aGroupWithAGapHasAPlainHeadingWithoutATap() {
        show(new(SongGroup(label, listOf(row(1, "A", letters = "xmmmmmmmmmm")))))
        val node = compose.onNodeWithText("Week 47 · 2026").assert(isHeading()).fetchSemanticsNode()
        assertFalse(SemanticsActions.OnClick in node.config)
        assertFalse(SemanticsProperties.StateDescription in node.config)
    }

    @Test
    fun aFoldedGroupOfExistingSongsUnfoldsToo() {
        val group = complete(folded = true)
        show(
            mainState()
                .copy(
                    newSongs = emptyList(),
                    existing = ExistingPart(false, ExistingSummary(12, 12, null), listOf(group)),
                ),
        )
        compose.onNodeWithContentDescription("12 songs · all meet the bar").performClick()
        assertEquals(listOf(week), toggled)
    }

    private fun theHeaderIsWhole(text: String) {
        show(new(complete(folded = true, total = 128)))
        val results = mutableListOf<TextLayoutResult>()
        val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!(results)
        assertEquals("the line is whole", 1, results.single().lineCount)
    }

    @Test fun theEnglishHeaderIsWhole() = theHeaderIsWhole("128 songs")

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun theGermanHeaderIsWhole() = theHeaderIsWhole("128 Songs")
}
