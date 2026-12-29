package ng.tshia.tiggidytaggidy.shell.news

import android.app.Dialog
import androidx.activity.ComponentDialog
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ng.tshia.tiggidytaggidy.library.CheckIntervalStore
import ng.tshia.tiggidytaggidy.library.ExistingSongsStore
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
 * accessibility, and that the button, Back and a tap beside it are one close that sets the tick as
 * it stands.
 */
@RunWith(RobolectricTestRunner::class)
class NewsWindowTest {
    @get:Rule val compose = createComposeRule()

    private val entry = NEWS_ENTRIES.first()
    private val closed = mutableListOf<Boolean>()

    private fun show(tick: Boolean = true, entries: List<NewsEntry> = listOf(entry)) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                NewsDialog(NewsWindow(entries, tick), onClose = { closed += it })
            }
        }
    }

    @Test
    fun aMinorReleaseIsNamedWithBothNumbers() {
        show(entries = listOf(entry.copy(release = ReleaseNumber(10, 1))))
        compose.onNodeWithText("New in version 10.1").assertExists()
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
        compose.onNodeWithText("Got it").assertHasClickAction().performClick()
        assertEquals(listOf(true), closed)
    }

    @Test
    fun aTickTakenOutIsWhatTheCloseSays() {
        show()
        compose.onNodeWithText("Tell me again after the next update").performClick()
        compose.onNodeWithText("Tell me again after the next update").assertIsOff()
        compose.onNodeWithText("Got it").performClick()
        assertEquals(listOf(false), closed)
    }

    @Test
    fun backIsTheSameCloseWithTheTickAsItStands() {
        show()
        compose.onNodeWithText("Tell me again after the next update").performClick()
        compose.waitForIdle()
        val dialog: Dialog? = ShadowDialog.getLatestDialog()
        assertNotNull(dialog)
        compose.runOnUiThread {
            (dialog as ComponentDialog).onBackPressedDispatcher.onBackPressed()
        }
        compose.waitForIdle()
        assertEquals(listOf(false), closed)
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
        compose.onNodeWithText("Tell me again after the next update").performClick()
        compose.onNodeWithText("Got it").performClick()
        compose.waitForIdle()
        assertNull(news.shown.value)
        assertFalse(settings.newsWanted)
        compose.onAllNodesWithText("New in version 7.0").assertCountEquals(0)
    }
}
