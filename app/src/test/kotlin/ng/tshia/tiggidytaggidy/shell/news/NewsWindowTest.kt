package ng.tshia.tiggidytaggidy.shell.news

import android.app.Dialog
import androidx.activity.ComponentDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.library.CheckIntervalStore
import ng.tshia.tiggidytaggidy.library.ExistingSongsStore
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.assertWeight
import ng.tshia.tiggidytaggidy.shell.settings.SettingsStore
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowDialog

/**
 * The window (SPEC-whats-new 2, 4, 7): what it shows, its heading and the tick's role for
 * accessibility, and that a swipe down, the button, Back and a tap above it are one close that sets
 * the tick as it stands. And the sheet (9): half of it at first, all of it after a swipe up, gone
 * after one swipe down from either height.
 */
@RunWith(RobolectricTestRunner::class)
class NewsWindowTest {
    @get:Rule val compose = createComposeRule()

    private val entry = NEWS_ENTRIES.first()
    private val closed = mutableListOf<Boolean>()

    private fun show(tick: Boolean = true, entries: List<NewsEntry> = listOf(entry)) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                NewsSheet(NewsWindow(entries, tick), onClose = { closed += it })
            }
        }
    }

    /** The sheet's handle, the node that carries its actions for a screen reader. */
    private val handle = SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)

    /** To its full height, where the tick and the button are on the screen. */
    private fun expand() {
        compose
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand))
            .performSemanticsAction(SemanticsActions.Expand)
        compose.waitForIdle()
        compose.onNodeWithText("Close").assertIsDisplayed()
    }

    private fun pullHandleDown(by: Dp, millis: Long) {
        compose.onNode(handle).performTouchInput {
            swipe(center, center + Offset(0f, by.toPx()), millis)
        }
        compose.waitForIdle()
    }

    private fun back() {
        val dialog: Dialog? = ShadowDialog.getLatestDialog()
        assertNotNull(dialog)
        compose.runOnUiThread {
            (dialog as ComponentDialog).onBackPressedDispatcher.onBackPressed()
        }
        compose.waitForIdle()
    }

    @Test
    fun itOpensHalfWayAndASwipeUpShowsAllOfIt() {
        show()
        compose.onNodeWithText("New in version 7.0").assertIsDisplayed()
        compose.onNodeWithText("Close").assertIsNotDisplayed()
        compose.onNodeWithText("New in version 7.0").performTouchInput {
            swipe(center, center - Offset(0f, 200.dp.toPx()), 200)
        }
        compose.waitForIdle()
        compose.onNodeWithText("Close").assertIsDisplayed()
        compose.onNodeWithText("Tell me again after the next update").assertIsDisplayed()
        assertEquals(emptyList<Boolean>(), closed)
    }

    @Test
    fun aSwipeDownFromHalfWayTakesItAway() {
        show()
        pullHandleDown(200.dp, millis = 200)
        assertEquals(listOf(true), closed)
    }

    @Test
    fun oneSwipeDownFromTheFullHeightTakesItAwayWithTheTickAsItStands() {
        show()
        expand()
        compose.onNodeWithText("Tell me again after the next update").performClick()
        pullHandleDown(150.dp, millis = 300)
        assertEquals(listOf(false), closed)
    }

    @Test
    fun aSlipOfTheFingerAtTheFullHeightLeavesItOpen() {
        show()
        expand()
        pullHandleDown(30.dp, millis = 1_000)
        assertEquals(emptyList<Boolean>(), closed)
        compose.onNodeWithText("Close").assertIsDisplayed()
    }

    @Test
    fun aTapAboveItIsTheSameClose() {
        show()
        // The sheet's own window: the screen behind it has a root of its own.
        compose.onNode(isRoot() and hasAnyDescendant(handle)).performTouchInput {
            click(Offset(centerX, 20f))
        }
        compose.waitForIdle()
        assertEquals(listOf(true), closed)
    }

    @Test
    fun aMinorReleaseIsNamedWithBothNumbers() {
        show(entries = listOf(entry.copy(release = ReleaseNumber(12, 1))))
        compose.onNodeWithText("New in version 12.1").assertExists()
    }

    @Test
    fun theWindowSaysTheVersionTheCatcherAndEveryPoint() {
        show()
        compose.onNodeWithText("New in version 7.0").assertExists()
        compose.onNodeWithText("The app writes again, and asks first if you like.").assertExists()
        for (point in entry.points) {
            compose
                .onNodeWithText(RuntimeEnvironment.getApplication().getString(point.title))
                .assertExists()
            compose
                .onNodeWithText(RuntimeEnvironment.getApplication().getString(point.text))
                .assertExists()
        }
    }

    private val three =
        listOf(15, 14, 13).map { major ->
            NEWS_ENTRIES.single { it.release == ReleaseNumber(major, 0) }
        }

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Test
    fun severalVersionsHaveATabEachAndTheNewestIsOpen() {
        show(entries = three)
        compose.onNodeWithText("What you missed").assertExists()
        compose.onNodeWithText("15.0").assertIsSelected()
        compose.onNodeWithText(text(three[0].catcher)).assertExists()
        compose.onNodeWithText(text(three[2].catcher)).assertDoesNotExist()
        compose.onNodeWithText("13.0").assertIsNotSelected().performClick()
        compose.onNodeWithText("13.0").assertIsSelected()
        compose.onNodeWithText(text(three[2].catcher)).assertExists()
        compose.onNodeWithText(text(three[0].catcher)).assertDoesNotExist()
        assertEquals(emptyList<Boolean>(), closed)
    }

    @Test
    fun theOverviewOfTheSettingsSaysNothingWasMissed() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                NewsSheet(NewsWindow(three, tick = true, missed = false)) { closed += it }
            }
        }
        compose.onNodeWithText("What is new").assertExists()
        compose.onNodeWithText("What you missed").assertDoesNotExist()
    }

    /** What was chosen is saved with the screen and can come back over another window. */
    @Test
    fun aTabChosenBeforeDoesNotOutliveItsVersions() {
        var window by mutableStateOf(NewsWindow(three, tick = true, missed = false))
        compose.setContent { TiggidyTheme(darkTheme = false) { NewsPanel(window) } }
        compose.onNodeWithText("13.0").performClick()
        window = NewsWindow(three.take(1), tick = true)
        compose.onNodeWithText(text(three[0].catcher)).assertExists()
        window = NewsWindow(three.take(2), tick = true)
        compose.onNodeWithText("14.0").assertIsSelected()
    }

    @Test
    fun oneVersionHasNoTabs() {
        show()
        compose.onNodeWithText("What you missed").assertDoesNotExist()
        compose.onNodeWithText("7.0").assertDoesNotExist()
    }

    @Test
    fun theCatcherIsAHeadingAndTheTickIsACheckboxWithItsLabel() {
        show()
        val catcher =
            compose
                .onNodeWithText("The app writes again, and asks first if you like.")
                .fetchSemanticsNode()
        assertTrue(catcher.config.getOrNull(SemanticsProperties.Heading) != null)
        compose.onNodeWithText("Tell me again after the next update").assertIsOn()
        val role =
            compose.onNodeWithText("Tell me again after the next update").fetchSemanticsNode()
        assertEquals(
            androidx.compose.ui.semantics.Role.Checkbox,
            role.config.getOrNull(SemanticsProperties.Role),
        )
    }

    @Test
    fun theButtonClosesWithTheTickSetByDefault() {
        show()
        expand()
        compose.onNodeWithText("Close").assertWeight(ButtonWeight.LEVEL).performClick()
        compose.waitForIdle()
        assertEquals(listOf(true), closed)
    }

    @Test
    fun aTickTakenOutIsWhatTheCloseSays() {
        show()
        expand()
        compose.onNodeWithText("Tell me again after the next update").performClick()
        compose.onNodeWithText("Tell me again after the next update").assertIsOff()
        compose.onNodeWithText("Close").performClick()
        compose.waitForIdle()
        assertEquals(listOf(false), closed)
    }

    @Test
    fun oneBackAtTheFullHeightIsTheSameCloseWithTheTickAsItStands() {
        show()
        expand()
        compose.onNodeWithText("Tell me again after the next update").performClick()
        compose.waitForIdle()
        back()
        assertEquals(listOf(false), closed)
    }

    @Test
    fun backHalfWayIsTheSameClose() {
        show()
        back()
        assertEquals(listOf(true), closed)
    }

    @Test
    fun theRouteShowsTheWindowOfTheControllerAndTheButtonEndsItAndSetsTheTick() {
        val context = RuntimeEnvironment.getApplication()
        val prefs =
            context.getSharedPreferences("window-settings", android.content.Context.MODE_PRIVATE)
        val lib = context.getSharedPreferences("window-lib", android.content.Context.MODE_PRIVATE)
        val settings =
            SettingsStore(prefs, ExistingSongsStore(lib), CheckIntervalStore(lib)) { true }
        val news =
            NewsController(
                NewsStore(
                    context.getSharedPreferences(
                        "window-news",
                        android.content.Context.MODE_PRIVATE,
                    ),
                ),
                code = 8,
                setupFinished = { true },
                wanted = { settings.newsWanted },
                setWanted = { settings.newsWanted = it },
            )
        compose.setContent { TiggidyTheme(darkTheme = false) { NewsRoute(news) } }
        compose.onNodeWithText("New in version 7.0").assertExists()
        expand()
        compose.onNodeWithText("Tell me again after the next update").performClick()
        compose.onNodeWithText("Close").performClick()
        compose.waitForIdle()
        assertNull(news.shown.value)
        assertFalse(settings.newsWanted)
        compose.onAllNodesWithText("New in version 7.0").assertCountEquals(0)
    }
}
