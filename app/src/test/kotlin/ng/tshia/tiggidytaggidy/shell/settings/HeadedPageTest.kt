package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import ng.tshia.tiggidytaggidy.shell.leaveout.FolderException
import ng.tshia.tiggidytaggidy.shell.leaveout.LeaveOutActions
import ng.tshia.tiggidytaggidy.shell.leaveout.LeaveOutPage
import ng.tshia.tiggidytaggidy.shell.leaveout.LeaveOutState
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The head of a settings page shrinking while the page is scrolled (SPEC-lively-look 4a). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h600dp-xhdpi")
class HeadedPageTest {
    @get:Rule val compose = createComposeRule()

    private fun show(place: SettingsPlace = SettingsPlace.BAR) = compose.setContent {
        TiggidyTheme(darkTheme = false) {
            SettingsPage(place, everySetting(), PageActions(), onBack = {}, details = doing())
        }
    }

    private fun head(): DpRect = compose.onNodeWithTag(PAGE_PICTURE_TAG).getBoundsInRoot()

    private fun near(expected: Dp, actual: Dp, by: Float = 2f) =
        assertEquals(expected.value, actual.value, by)

    /** Drags the page by [way] px, up when it is negative, from [from] px, without a throw. */
    private fun drag(way: Float, from: Float = 1_000f) {
        compose.onRoot().performTouchInput {
            swipe(center.copy(y = from), center.copy(y = from + way), durationMillis = 2_000)
        }
        compose.waitForIdle()
    }

    @Test
    fun theHeadShrinksAsFarAsTheContentComesUpAndStaysSmall() {
        show()
        val top = head()
        val row = compose.onNodeWithText("Title").getBoundsInRoot()
        near(200.dp, top.height)
        drag(-120f)
        val between = head()
        assertTrue("on its way: $between", between.height < 190.dp && between.height > 100.dp)
        near(top.top, between.top)
        val up = row.top - compose.onNodeWithText("Title").getBoundsInRoot().top
        near(top.height - between.height, up)
        repeat(3) { drag(-800f) }
        near(SmallHeadHeight, head().height)
        near(top.top, head().top)
        compose.onNodeWithText("Your bar").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
        repeat(4) { drag(800f, from = 350f) }
        near(200.dp, head().height)
        near(row.top, compose.onNodeWithText("Title").getBoundsInRoot().top)
    }

    @Test
    fun whatIsScrolledToNeverLiesUnderTheHead() {
        show()
        for (text in listOf("Quality", "Title", "Synced lyrics", "Artist")) {
            val row = compose.onNodeWithText(text).performScrollTo().getBoundsInRoot()
            assertTrue("$text at $row, head at ${head()}", row.top >= head().bottom - 1.dp)
        }
    }

    @Test
    fun theHeadItselfCanBeDragged() {
        show()
        val middle = head().let { (it.top + it.bottom) / 2 }
        drag(-120f, from = with(compose.density) { middle.toPx() })
        assertTrue("${head()}", head().height < 190.dp)
    }

    @Test
    fun thePageLeaveOutDoesTheSame() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                LeaveOutPage(
                    LeaveOutState(
                        exceptions = List(30) { FolderException("Music/$it/", true, it) },
                    ),
                    onBack = {},
                    LeaveOutActions(),
                )
            }
        }
        near(200.dp, head().height)
        drag(-120f)
        assertTrue("${head()}", head().height < 190.dp && head().height > 100.dp)
        repeat(3) { drag(-800f) }
        near(SmallHeadHeight, head().height)
        compose.onNodeWithText("Folders").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w800dp-h400dp-land-xhdpi")
    fun inALowWindowTheHeadFoldsAwayEntirely() {
        show()
        near(200.dp, head().height)
        repeat(4) { drag(-400f, from = 700f) }
        near(0.dp, head().height)
        compose.onNodeWithText("Your bar").assertIsDisplayed()
    }
}
