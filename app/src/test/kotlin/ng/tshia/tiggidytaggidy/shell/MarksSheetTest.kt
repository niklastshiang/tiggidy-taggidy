package ng.tshia.tiggidytaggidy.shell

import androidx.activity.ComponentDialog
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.shell.list.marks
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/**
 * "What the marks mean" as a sheet from the bottom edge (SPEC-app-shell): half of it at first, all
 * of it after a swipe up, and gone after a swipe down, the button, Back or a tap above it, each one
 * close.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class MarksSheetTest {
    @get:Rule val compose = createComposeRule()

    private val title = "What the marks mean"
    private var closed = 0

    private fun show() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                MarksSheet("Nachtschicht", marks("mxgmxgmxgmx")) { closed++ }
            }
        }
        compose.waitForIdle()
    }

    /** The sheet's handle, the node that carries its actions for a screen reader. */
    private val handle = SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)

    private fun swipeUp() {
        compose.onNodeWithText(title).performTouchInput {
            swipe(center, center - Offset(0f, 300.dp.toPx()), 200)
        }
        compose.waitForIdle()
    }

    private fun swipeDown() {
        compose.onNode(handle).performTouchInput {
            swipe(center, center + Offset(0f, 200.dp.toPx()), 200)
        }
        compose.waitForIdle()
    }

    @Test
    fun itOpensHalfWayAndASwipeUpShowsAllOfIt() {
        show()
        compose
            .onNodeWithText(title)
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        compose.onNodeWithText("Close").assertIsNotDisplayed()
        swipeUp()
        compose.onNodeWithText("Close").assertIsDisplayed()
        assertEquals(0, closed)
    }

    @Test
    fun aSwipeDownFromHalfWayTakesItAway() {
        show()
        swipeDown()
        assertEquals(1, closed)
    }

    @Test
    fun oneSwipeDownFromTheFullHeightTakesItAway() {
        show()
        swipeUp()
        swipeDown()
        assertEquals(1, closed)
    }

    @Test
    fun theButtonClosesIt() {
        show()
        swipeUp()
        compose.onNodeWithText("Close").performClick()
        compose.waitForIdle()
        assertEquals(1, closed)
    }

    @Test
    fun backClosesIt() {
        show()
        compose.runOnUiThread {
            (ShadowDialog.getLatestDialog() as ComponentDialog)
                .onBackPressedDispatcher
                .onBackPressed()
        }
        compose.waitForIdle()
        assertEquals(1, closed)
    }

    @Test
    fun aTapAboveItClosesIt() {
        show()
        // The sheet's own window: the screen behind it has a root of its own.
        compose.onNode(isRoot() and hasAnyDescendant(handle)).performTouchInput {
            click(Offset(centerX, 20f))
        }
        compose.waitForIdle()
        assertEquals(1, closed)
    }
}
