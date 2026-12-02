package ng.tshia.tiggidytaggidy.shell

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.core.net.toUri
import ng.tshia.tiggidytaggidy.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class TiggidyShellTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun show(navigator: Navigator) = compose.setContent {
        TiggidyShell(
            navigator,
            setup = { Text("the setup") },
            list = { Text("the list") },
            song = { Text("a song: ${it.uri}") },
            settings = { Text("the settings") },
        )
    }

    @Test
    fun eachDestinationShowsItsTitle() {
        val navigator = Navigator(listOf(Destination.Setup))
        show(navigator)
        compose.onNodeWithText("the setup").assertExists()
        compose.runOnIdle { navigator.reset(Destination.List) }
        compose.onNodeWithText("the list").assertExists()
        compose.runOnIdle { navigator.open(Destination.Song("content://x/1".toUri())) }
        compose.onNodeWithText("a song: content://x/1").assertExists()
        compose.runOnIdle { navigator.open(Destination.Settings) }
        compose.onNodeWithText("the settings").assertExists()
    }

    @Test
    fun theBackGestureGoesBackAndThenLeavesTheShellAlone() {
        val navigator = Navigator(listOf(Destination.List, Destination.Settings))
        show(navigator)
        compose.onNodeWithText("the settings").assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("the list").assertExists()
        assertEquals(listOf<Destination>(Destination.List), navigator.entries)
    }

    private fun gesture(progress: Float, edge: Int = BackEventCompat.EDGE_LEFT) =
        BackEventCompat(0.1f, 0.5f, progress, edge)

    @Test
    fun whileTheGestureIsInProgressThePreviousScreenShowsBehindTheLeavingOne() {
        val navigator = Navigator(listOf(Destination.List, Destination.Settings))
        show(navigator)
        compose.onNodeWithText("the list").assertDoesNotExist()
        val dispatcher = compose.activity.onBackPressedDispatcher
        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(gesture(0f))
            dispatcher.dispatchOnBackProgressed(gesture(0.4f, BackEventCompat.EDGE_RIGHT))
        }
        compose.waitForIdle()
        compose.onNodeWithText("the list").assertExists()
        compose.onNodeWithText("the settings").assertExists()
        assertEquals(2, navigator.entries.size)
    }

    @Test
    fun aCancelledGestureSettlesBackAndKeepsTheStack() {
        val navigator = Navigator(listOf(Destination.List, Destination.Settings))
        show(navigator)
        val dispatcher = compose.activity.onBackPressedDispatcher
        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(gesture(0f))
            dispatcher.dispatchOnBackProgressed(gesture(0.6f))
        }
        compose.waitForIdle()
        compose.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
        compose.waitForIdle()
        compose.onNodeWithText("the list").assertDoesNotExist()
        compose.onNodeWithText("the settings").assertExists()
        assertEquals(listOf(Destination.List, Destination.Settings), navigator.entries)
    }

    @Test
    fun aReleasedGestureFinishesLeavingAndGoesBack() {
        val navigator = Navigator(listOf(Destination.List, Destination.Settings))
        show(navigator)
        val dispatcher = compose.activity.onBackPressedDispatcher
        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(gesture(0f))
            dispatcher.dispatchOnBackProgressed(gesture(0.5f))
            dispatcher.onBackPressed()
        }
        compose.waitForIdle()
        compose.onNodeWithText("the list").assertExists()
        compose.onNodeWithText("the settings").assertDoesNotExist()
        assertEquals(listOf<Destination>(Destination.List), navigator.entries)
    }

    @Test
    fun onTheFirstDestinationBackIsLeftToTheSystem() {
        val navigator = Navigator(listOf(Destination.List))
        show(navigator)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(listOf<Destination>(Destination.List), navigator.entries)
    }

    @Test
    @Config(qualifiers = "de")
    fun theTitlesAreGermanWithTheGermanLocale() {
        compose.setContent {
            TiggidyShell(
                Navigator(listOf(Destination.Settings)),
                setup = {},
                list = {},
                song = {},
                settings = { Text(stringResource(R.string.title_settings)) },
            )
        }
        compose.onNodeWithText("Einstellungen").assertExists()
    }
}
