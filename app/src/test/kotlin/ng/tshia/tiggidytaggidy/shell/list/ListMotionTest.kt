package ng.tshia.tiggidytaggidy.shell.list

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import ng.tshia.tiggidytaggidy.shell.parts.DONE_MARK
import ng.tshia.tiggidytaggidy.shell.parts.Highlighted
import ng.tshia.tiggidytaggidy.shell.parts.StripFill
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The list's motion (SPEC-expressive-look, 7 and 12 to 14), with the test clock: what moves when a
 * song becomes done, when a row is pressed and when the owner changes what is listed, and that a
 * rebuild from the background, a list that is not on top and "remove animations" move nothing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class ListMotionTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context = RuntimeEnvironment.getApplication()

    /** This week: an unfinished song and a finished one. Last week: two rows. */
    private fun state(first: String = "mmmmmmmmxgm", week: List<SongRow>? = null) =
        ListState(
            notices = emptyList(),
            progress = null,
            onlyMissing = false,
            newSongs =
                listOf(
                    SongGroup(
                        GroupLabel.ThisWeek,
                        large = true,
                        rows =
                            week ?: listOf(row(1, "Becoming", letters = first), row(2, "Was done")),
                    ),
                    SongGroup(
                        GroupLabel.LastWeek,
                        listOf(row(4, "Older", letters = "mmmmmmmmxgm"), row(5, "Oldest")),
                    ),
                ),
            existing = emptyExisting,
        )

    private val done = "mmmmmmmmmmm"

    private fun show(
        first: ListState,
        onTop: Boolean = true,
        onFilter: ((ListState) -> Unit) -> Unit = {},
    ): (ListState) -> Unit {
        var state by mutableStateOf(first)
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                ListScreen(
                    state,
                    { null },
                    onOpenSong = {},
                    onOpenSettings = {},
                    onToggleFilter = { onFilter { state = it } },
                    onToggleExisting = {},
                    onFix = {},
                    onCancel = {},
                    onStartSync = {},
                    onTop = onTop,
                )
            }
        }
        return { next ->
            compose.runOnUiThread { state = next }
            compose.waitForIdle()
        }
    }

    private fun strips(): List<SemanticsNode> =
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(StripFill)).fetchSemanticsNodes()

    private fun fills() = strips().map { it.config[StripFill] }

    private fun highlighted() =
        compose.onAllNodes(SemanticsMatcher.expectValue(Highlighted, true)).fetchSemanticsNodes()

    private fun frames(n: Int) = repeat(n) { compose.mainClock.advanceTimeByFrame() }

    @Test
    fun aSongBecomingDoneFillsItsNewSegmentsAndIsHighlightedForFourSeconds() {
        val change = show(state())
        compose.mainClock.autoAdvance = false
        change(state(first = done))
        frames(3)
        assertTrue("fills ${fills()}", fills().first() < 1f)
        // Only the song that became done.
        assertEquals(listOf(1f, 1f, 1f), fills().drop(1))
        assertEquals(1, highlighted().size)
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(1f, fills().first())
        assertEquals(1, highlighted().size)
        compose.mainClock.advanceTimeBy(3_000)
        assertEquals(0, highlighted().size)
        // Both songs of this week meet the bar now, and one of the older group does in its row.
        compose.onAllNodesWithTag(DONE_MARK, useUnmergedTree = true).assertCountEquals(3)
    }

    @Test
    fun aSongThatWasDoneWhenTheListOpenedHasItsMarkAndNothingMoves() {
        compose.mainClock.autoAdvance = false
        show(state())
        frames(3)
        compose.onAllNodesWithTag(DONE_MARK, useUnmergedTree = true).assertCountEquals(2)
        assertEquals(listOf(1f, 1f, 1f, 1f), fills())
        assertEquals(0, highlighted().size)
    }

    @Test
    fun aRebuildThatChangesNothingAboutASongMovesNothing() {
        val change = show(state())
        compose.mainClock.autoAdvance = false
        change(state().copy(progress = ProgressCard("Becoming", 1, 1, 1, 4)))
        frames(3)
        assertEquals(listOf(1f, 1f, 1f, 1f), fills())
        assertEquals(0, highlighted().size)
    }

    @Test
    fun aSongBecomingDoneWhileTheListIsNotOnTopMovesNothing() {
        val change = show(state(), onTop = false)
        compose.mainClock.autoAdvance = false
        change(state(first = done))
        frames(3)
        assertEquals(listOf(1f, 1f, 1f, 1f), fills())
        assertEquals(0, highlighted().size)
    }

    @Test
    fun withAnimationsRemovedTheEndStateIsThereInTheFirstFrame() {
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        val change = show(state())
        compose.mainClock.autoAdvance = false
        change(state(first = done))
        frames(2)
        assertEquals(listOf(1f, 1f, 1f, 1f), fills())
        assertEquals(0, highlighted().size)
        compose.onAllNodesWithTag(DONE_MARK, useUnmergedTree = true).assertCountEquals(3)
    }

    private fun width(text: String) =
        compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.width

    @Test
    fun aPressedCardAndAPressedRowShrinkALittle() {
        show(state())
        for (title in listOf("Becoming", "Older")) {
            val rest = width(title)
            compose.mainClock.autoAdvance = false
            compose.onNodeWithText(title).performTouchInput { down(center.copy(y = 8f)) }
            compose.mainClock.advanceTimeBy(600)
            val pressed = width(title)
            assertTrue("$title: $pressed of $rest", pressed < rest && pressed > rest * 0.97f)
            compose.onNodeWithText(title).performTouchInput { cancel() }
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
        }
    }

    private fun top(text: String) =
        compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top

    /** This week with one song only: everything below moves up. */
    private fun shorter() = state(week = listOf(row(1, "Becoming", letters = "mmmmmmmmxgm")))

    @Test
    fun rowsMoveToTheirNewPlaceWhenTheOwnerTogglesTheFilter() {
        show(state(), onFilter = { set -> set(shorter().copy(onlyMissing = true)) })
        val before = top("Older")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Only songs with gaps").performClick()
        frames(4)
        val moving = top("Older")
        compose.mainClock.advanceTimeBy(3_000)
        val after = top("Older")
        assertTrue(
            "before $before, moving $moving, after $after",
            after < moving && moving < before,
        )
    }

    @Test
    fun rowsAreQuicklyAtTheirNewPlaceAndDoNotGoBeyondIt() {
        show(state(), onFilter = { set -> set(shorter().copy(onlyMissing = true)) })
        val before = top("Older")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Only songs with gaps").performClick()
        val tops =
            List(60) {
                frames(1)
                top("Older")
            }
        val after = tops.last()
        val way = before - after
        assertTrue("way $way", way > 0)
        assertTrue("beyond $after: $tops", tops.all { it >= after })
        // 12 frames are 192 ms.
        assertTrue("after 12 frames $tops", tops[11] - after < way * 0.08f)
    }

    @Test
    fun rowsAreJustPlacedWhenTheListChangesFromTheBackground() {
        val change = show(state())
        val before = top("Older")
        compose.mainClock.autoAdvance = false
        change(shorter())
        frames(4)
        val now = top("Older")
        compose.mainClock.advanceTimeBy(3_000)
        assertTrue(now < before)
        assertEquals(top("Older"), now)
    }
}
