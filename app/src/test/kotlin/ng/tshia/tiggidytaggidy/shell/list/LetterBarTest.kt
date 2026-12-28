package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The bar of letters in A–Z (SPEC-long-list 12 and 15). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class LetterBarTest {
    @get:Rule val compose = createComposeRule()

    private val opened = mutableListOf<Uri>()

    /** Eight songs under each of [names]. */
    private fun letters(names: String) = names.mapIndexed { i, letter ->
        LetterGroup(letter, List(8) { row(100 * i + it, "$letter song $it", "Artist") })
    }

    private fun state(names: String) =
        mainState()
            .copy(
                notices = listOf(notice(SetupStep.BATTERY)),
                newSongs = emptyList(),
                existing = emptyExisting,
                letters = letters(names),
                songs = letters(names).flatMap { it.rows }.map { ListedSong(it, "song") },
            )

    private fun show(state: ListState) = compose.setContent {
        TiggidyTheme(darkTheme = false) {
            ListScreen(
                state,
                { null },
                onOpenSong = { opened += it },
                onOpenSettings = {},
                onToggleFilter = {},
                onToggleExisting = {},
                onFix = {},
                onCancel = {},
                onStartSync = {},
            )
        }
    }

    private val all = "ABCDEFGHIJKLMNOPQRSTUVWXYZ#"

    private fun bar() = compose.onNodeWithContentDescription("Letter")

    /** The middle of letter [index] of [count]. */
    private fun TouchInjectionScope.letter(index: Int, count: Int) =
        Offset(centerX, height * (index + 0.5f) / count)

    private fun SemanticsNodeInteraction.says() =
        fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    private fun listTop() = compose.onNode(hasScrollToIndexAction()).getBoundsInRoot().top

    private fun theHeaderIsOnTop(letter: String) =
        assertEquals(listTop(), compose.onNodeWithText(letter).getBoundsInRoot().top - 14.dp)

    @Test
    fun aTapGoesToTheLettersHeaderAndShowsNoLargeLetter() {
        show(state(all))
        assertEquals("A", bar().says())
        bar().performTouchInput {
            down(letter(12, 27))
            // A finger never lies quite still.
            moveBy(Offset(0f, 2f))
        }
        compose.onNodeWithTag(LETTER_BUBBLE).assertDoesNotExist()
        bar().performTouchInput { up() }
        theHeaderIsOnTop("M")
        assertEquals("M", bar().says())
        assertEquals(emptyList<Uri>(), opened)
    }

    @Test
    fun aDragFollowsTheFingerAndShowsTheLetterLargeUntilItEnds() {
        show(state(all))
        bar().performTouchInput {
            down(letter(1, 27))
            moveTo(letter(6, 27))
        }
        compose.onNodeWithTag(LETTER_BUBBLE).assertIsDisplayed()
        theHeaderIsOnTop("G")
        bar().performTouchInput { moveTo(letter(19, 27)) }
        theHeaderIsOnTop("T")
        val bubble = compose.onNodeWithTag(LETTER_BUBBLE).getBoundsInRoot()
        val bar = bar().getBoundsInRoot()
        assertTrue("$bubble is beside $bar", bubble.right <= bar.left)
        val finger = bar.top + (bar.bottom - bar.top) * (19.5f / 27)
        assertTrue("$bubble is at the finger, $finger", finger in bubble.top..bubble.bottom)
        // Beyond the bar's ends it stays at the last and the first letter.
        bar().performTouchInput { moveTo(Offset(centerX, height + 300f)) }
        assertEquals("Digits, signs and other scripts", bar().says())
        bar().performTouchInput { moveTo(Offset(centerX, -300f)) }
        theHeaderIsOnTop("A")
        assertTrue(compose.onNodeWithTag(LETTER_BUBBLE).getBoundsInRoot().top >= listTop())
        bar().performTouchInput { up() }
        compose.onNodeWithTag(LETTER_BUBBLE).assertDoesNotExist()
    }

    @Test
    fun scrollingTheListMovesTheBarsLetter() {
        show(state(all))
        bar().performTouchInput { click(letter(26, 27)) }
        // The last header cannot reach the top; the bar still says where the owner went.
        assertEquals("Digits, signs and other scripts", bar().says())
        compose.onNode(hasScrollToIndexAction()).performTouchInput {
            down(Offset(width * 0.3f, height * 0.2f))
            moveBy(Offset(0f, height * 0.7f))
            up()
        }
        val letter = bar().says()!!
        assertTrue("$letter is the list's", letter.length == 1 && letter != "A")
        val rows = (0..7).map { compose.onAllNodesWithText("$letter song $it") }
        assertTrue(rows.any { it.fetchSemanticsNodes().isNotEmpty() })
    }

    @Test
    fun theBarIsWideEnoughAndNothingToTapLiesUnderIt() {
        show(state(all))
        bar().assertWidthIsAtLeast(48.dp)
        val (left, _, _, bottom) = bar().getBoundsInRoot()
        val top = listTop()
        for (node in compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()) {
            val bounds = node.boundsInRoot
            with(compose.density) {
                // The bar of the places floats below the letters, across the whole width.
                if (bounds.top.toDp() in top..<bottom) {
                    assertTrue("$bounds reaches under the bar", bounds.right.toDp() <= left)
                }
            }
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun inALowWindowEveryLetterCanStillBeReached() {
        show(state(all))
        val bar = bar().getBoundsInRoot()
        assertTrue("$bar is on the screen", bar.bottom <= 360.dp && bar.top >= 0.dp)
        for (index in all.indices) {
            bar().performTouchInput { click(letter(index, 27)) }
            val expected = if (index == 26) "Digits, signs and other scripts" else "${all[index]}"
            assertEquals(expected, bar().says())
        }
    }

    @Test
    fun aScreenReaderGoesToTheNextAndThePreviousLetter() {
        show(state("ABC"))
        fun ask(target: Float) =
            bar().performSemanticsAction(SemanticsActions.SetProgress) {
                val _ = it(target)
            }
        val range = bar().fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(0f..2f, range.range)
        ask(1f)
        assertEquals("B", bar().says())
        ask(2f)
        assertEquals("C", bar().says())
        // Less than a whole letter still goes on by one; beyond the ends nothing happens.
        ask(1.9f)
        assertEquals("B", bar().says())
        ask(1.1f)
        assertEquals("C", bar().says())
        ask(3f)
        assertEquals("C", bar().says())
        ask(0f)
        assertEquals("A", bar().says())
    }

    @Test
    fun withOneLetterThereIsNothingToGoTo() {
        show(state("K"))
        assertEquals("K", bar().says())
        assertFalse(SemanticsActions.SetProgress in bar().fetchSemanticsNode().config)
        bar().performTouchInput { click() }
        theHeaderIsOnTop("K")
    }

    @Test
    fun thereIsNoBarByTimeWhileSearchingAndWithoutASong() {
        show(state("AB"))
        compose.onNodeWithContentDescription("Search").performClick()
        bar().assertExists()
        compose.onNodeWithContentDescription("Title, artist or album").performTextInput("song")
        bar().assertDoesNotExist()
    }

    @Test
    fun byTimeThereIsNoBar() {
        show(mainState())
        bar().assertDoesNotExist()
    }

    @Test
    fun withoutASongThereIsNoBar() {
        show(state(""))
        bar().assertDoesNotExist()
    }

    @Test
    fun theHeadersAreFoundBetweenTheRows() {
        val groups =
            listOf(
                LetterGroup('A', List(3) { row(it, "a") }),
                LetterGroup('B', List(1) { row(it, "b") }),
                LetterGroup('C', List(2) { row(it, "c") }),
            )
        val headers = headerPositions(groups)
        assertEquals(listOf(1, 5, 7), headers)
        assertEquals(listOf(0, 0, 0, 0, 0, 1, 1, 2, 2, 2), (0..9).map { letterAt(it, headers) })
    }

    @Test
    fun lettersWithoutRoomAreDotsButNeverTheLastOrTheCurrentOne() {
        fun drawn(count: Int, step: Int, current: Int = 0) =
            (0 until count).joinToString("") {
                when (entryAt(it, count, step, current)) {
                    Entry.LETTER -> "x"
                    Entry.DOT -> "."
                    Entry.NOTHING -> " "
                }
            }
        assertEquals("xxxxx", drawn(5, 1))
        assertEquals("x x.x.x", drawn(7, 2))
        assertEquals("x x.x. x", drawn(8, 2))
        assertEquals("x.x x x.x", drawn(9, 2, current = 4))
        assertEquals("x. x .x.x", drawn(9, 2, current = 3))
        assertEquals("x   x . x", drawn(9, 4))
        assertEquals("x", drawn(1, 4))
    }

    @Test
    fun aDotKeepsHalfALettersHeightFromTheLettersBesideIt() {
        for (slot in 1..40) {
            val step = letterStep(18.dp, slot.dp)
            assertTrue("$slot", step == 1 || step % 2 == 0)
            assertTrue("$slot", step * slot >= 18)
            assertTrue("$slot", step <= 2 || (step - 2) * slot < 18)
        }
        assertEquals(1, letterStep(18.dp, 18.dp))
        assertEquals(2, letterStep(18.dp, 17.dp))
        assertEquals(4, letterStep(18.dp, 8.dp))
    }
}
