package ng.tshia.tiggidytaggidy.shell.wrapup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import java.util.Locale
import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** How the pages go on, are held and left (SPEC-wrap-up 10, 12). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class WrapUpStoryTest {
    @get:Rule val compose = createComposeRule()

    private val up = WrapFixtures.full
    private val stops = up.tour.map { TourStop(it, "Catcher $it") }
    private var pace by mutableStateOf(WrapUpPace())
    private var page: WrapPage? = null
    private var closed = 0
    private var shares = 0
    private var release: ReleaseNumber? = null

    private fun show(first: Int = 0) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WrapUpStory(
                up,
                stops,
                WrapWords(Locale.US, hours24 = true, dayPattern = "MMMM d"),
                pace,
                WrapUpTaps({ closed++ }, { shares++ }, { release = it }) { page = it },
                moodWord = { it },
                first = first,
            )
        }
        pass(100)
    }

    private fun pass(ms: Long) = compose.mainClock.advanceTimeBy(ms)

    private fun story() = compose.onNodeWithTag(WRAP_UP_TAG)

    private fun tapAt(share: Float) {
        story().performTouchInput { click(Offset(width * share, height * 0.5f)) }
        pass(400)
    }

    @Test
    fun aPageGoesAfterEightSecondsAndTheLastOneStays() {
        show()
        pass(7_000)
        assertEquals(WrapPage.OPENING, page)
        pass(1_500)
        assertEquals(WrapPage.NEW_SONGS, page)
        pass(8_200L * up.pages.size)
        assertEquals(WrapPage.FINALE, page)
        pass(20_000)
        assertEquals(WrapPage.FINALE, page)
        assertEquals(0, closed)
    }

    @Test
    fun aTapOnTheRightGoesOnAndOnTheLeftBack() {
        show()
        tapAt(0.1f)
        assertEquals(WrapPage.OPENING, page)
        tapAt(0.6f)
        assertEquals(WrapPage.NEW_SONGS, page)
        tapAt(0.1f)
        assertEquals(WrapPage.OPENING, page)
    }

    @Test
    fun aFingerHeldOnThePageStopsTheTimeAndIsNoTap() {
        show()
        story().performTouchInput { down(center) }
        pass(12_000)
        assertEquals(WrapPage.OPENING, page)
        story().performTouchInput { up() }
        pass(1_000)
        assertEquals(WrapPage.OPENING, page)
        pass(8_000)
        assertEquals(WrapPage.NEW_SONGS, page)
    }

    @Test
    fun nothingGoesByItselfStoppedWithAScreenReaderOrWithoutMovement() {
        pace = WrapUpPace(stopped = true)
        show()
        for (still in listOf(pace, WrapUpPace(byItself = false), WrapUpPace(moves = false))) {
            pace = still
            pass(20_000)
            assertEquals("$still", WrapPage.OPENING, page)
        }
        pace = WrapUpPace()
        pass(9_000)
        assertEquals(WrapPage.NEW_SONGS, page)
    }

    @Test
    fun aScreenReaderHearsWhichPageItIsAndHasTheWaysOnAndBack() {
        pace = WrapUpPace(byItself = false)
        show()
        fun node() = story().fetchSemanticsNode().config
        fun act(label: String) {
            val action = node()[SemanticsActions.CustomActions].single { it.label == label }
            compose.runOnUiThread { action.action() }
            pass(400)
        }
        assertEquals("Page 1 of 10", node().getOrNull(SemanticsProperties.PaneTitle))
        assertEquals(
            listOf("Next page"),
            node()[SemanticsActions.CustomActions].map { it.label },
        )
        act("Next page")
        assertEquals("Page 2 of 10", node().getOrNull(SemanticsProperties.PaneTitle))
        act("Previous page")
        assertEquals(WrapPage.OPENING, page)
    }

    @Test
    fun closingAndSharingAreNoTurnOfThePage() {
        show()
        compose.onNodeWithContentDescription("Close").performClick()
        compose.onNodeWithContentDescription("Share picture").performClick()
        pass(400)
        assertEquals(1, closed)
        assertEquals(1, shares)
        assertEquals(WrapPage.OPENING, page)
    }

    @Test
    fun aTapOnAReleaseOpensItAndIsNoTurnOfThePage() {
        pace = WrapUpPace(byItself = false)
        show(up.pages.indexOf(WrapPage.TOUR))
        pass(2_000)
        assertNull(release)
        compose.onNodeWithText("Catcher 14.0").performClick()
        pass(400)
        assertEquals(ReleaseNumber(14, 0), release)
        assertEquals(WrapPage.TOUR, page)
    }
}
