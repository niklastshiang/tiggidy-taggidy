package ng.tshia.tiggidytaggidy.shell

import android.view.ViewGroup
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import ng.tshia.tiggidytaggidy.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class TiggidyShellTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val left = mutableListOf<Destination.Song>()
    private var leftAssign = 0

    private fun show(navigator: Navigator) = compose.setContent {
        TiggidyShell(
            navigator,
            setup = { Text("the setup") },
            list = { Text("the list") },
            song = { destination, _ -> Text("a song: ${destination.uri}") },
            settings = { Text("the settings") },
            onLeave = { left += it },
            cleanUp = { onTop -> Text("the clean-up, on top: $onTop") },
            licences = { Text("the licences") },
            licence = { Text("the licence of ${it.id}") },
            assign = { Text("which song is ${it.uri}") },
            onLeaveAssign = { leftAssign++ },
        )
    }

    @Test
    fun backFromASongSaysTheSongWasLeftAndBackFromElsewhereDoesNot() {
        val song = Destination.Song("content://x/1".toUri())
        val navigator = Navigator(listOf(Destination.List, song, Destination.Settings))
        show(navigator)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("a song: content://x/1").assertExists()
        assertEquals(emptyList<Destination.Song>(), left)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("the list").assertExists()
        assertEquals(listOf(song), left)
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
        compose.runOnIdle { navigator.open(Destination.CleanUp) }
        compose.onNodeWithText("the clean-up, on top: true").assertExists()
        compose.runOnIdle { navigator.open(Destination.Licences) }
        compose.onNodeWithText("the licences").assertExists()
        compose.runOnIdle { navigator.open(Destination.Licence("lofty 1")) }
        compose.onNodeWithText("the licence of lofty 1").assertExists()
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

    @Test
    fun theWrapUpReachesUnderTheCameraAndASongDoesNot() {
        val song = Destination.Song("content://x/1".toUri())
        val navigator = Navigator(listOf(Destination.List, song))
        compose.setContent {
            TiggidyShell(
                navigator,
                setup = {},
                list = {},
                song = { _, _ -> Box(Modifier.fillMaxSize().testTag("song")) },
                settings = {},
                wrapUp = { Box(Modifier.fillMaxSize().testTag("wrap-up")) },
            )
        }
        compose.runOnUiThread {
            compose.activity
                .findViewById<ViewGroup>(android.R.id.content)
                .getChildAt(0)
                .dispatchApplyWindowInsets(cameraOnTheLeft(40))
        }
        fun left(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.left
        assertEquals(40f, left("song"))
        compose.runOnIdle { navigator.open(Destination.WrapUp) }
        assertEquals(0f, left("wrap-up"))
    }

    private fun gesture(progress: Float, edge: Int = BackEventCompat.EDGE_LEFT) =
        BackEventCompat(0.1f, 0.5f, progress, edge)

    @Test
    fun thePreviousScreenIsComposedBeforeAnyGestureButHiddenFromSemantics() {
        val navigator = Navigator(listOf(Destination.List, Destination.Settings))
        var listComposed = false
        compose.setContent {
            TiggidyShell(
                navigator,
                setup = {},
                list = {
                    SideEffect { listComposed = true }
                    Text("the list")
                },
                song = { _, _ -> },
                settings = { Text("the settings") },
            )
        }
        compose.waitForIdle()
        assertTrue(listComposed)
        compose.onNodeWithText("the list").assertDoesNotExist()
        compose.onNodeWithText("the settings").assertExists()
    }

    @Test
    fun thePreviousScreenGetsNoPointerInputEvenWhereTheScreenOnTopHasNone() {
        val navigator = Navigator(listOf(Destination.List, Destination.Settings))
        var below = 0
        compose.setContent {
            TiggidyShell(
                navigator,
                setup = {},
                list = { Box(Modifier.fillMaxSize().clickable { below++ }) { Text("the list") } },
                song = { _, _ -> },
                settings = { Text("the settings") },
            )
        }
        compose.onRoot().performTouchInput { click() }
        compose.waitForIdle()
        assertEquals(0, below)
    }

    @Test
    fun theScreenOnTopStillTakesInputAtRestButNotWhileItIsLeaving() {
        val navigator = Navigator(listOf(Destination.List, Destination.Settings))
        var taps = 0
        compose.setContent {
            TiggidyShell(
                navigator,
                setup = {},
                list = { Text("the list") },
                song = { _, _ -> },
                settings = {
                    Box(Modifier.fillMaxSize().clickable { taps++ }) { Text("settings") }
                },
            )
        }
        compose.onRoot().performTouchInput { click() }
        compose.waitForIdle()
        assertEquals(1, taps)
        compose.mainClock.autoAdvance = false
        val dispatcher = compose.activity.onBackPressedDispatcher
        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(gesture(0f))
            dispatcher.dispatchOnBackProgressed(gesture(0.5f))
            dispatcher.onBackPressed()
        }
        compose.mainClock.advanceTimeBy(50)
        compose.onRoot().performTouchInput { click() }
        compose.mainClock.advanceTimeBy(50)
        assertEquals(1, taps)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(listOf<Destination>(Destination.List), navigator.entries)
    }

    @Test
    fun theScrollPositionOfAScreenSurvivesGoingForwardAndBack() {
        val navigator = Navigator(listOf(Destination.List))
        compose.setContent {
            TiggidyShell(
                navigator,
                setup = {},
                list = {
                    var count by rememberSaveable { mutableIntStateOf(0) }
                    Button(onClick = { count++ }) { Text("count $count") }
                },
                song = { _, _ -> Text("a song") },
                settings = { Text("the settings") },
            )
        }
        compose.onNodeWithText("count 0").performClick()
        compose.onNodeWithText("count 1").assertExists()
        compose.runOnIdle { navigator.open(Destination.Settings) }
        compose.onNodeWithText("count 1").assertDoesNotExist()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("count 1").assertExists()
    }

    @Test
    fun aScreenThatLeftTheCompositionComesBackWithItsSavedState() {
        val song = Destination.Song("content://x/1".toUri())
        val navigator = Navigator(listOf(Destination.List))
        compose.setContent {
            TiggidyShell(
                navigator,
                setup = {},
                list = {
                    var count by rememberSaveable { mutableIntStateOf(0) }
                    Button(onClick = { count++ }) { Text("count $count") }
                },
                song = { _, _ -> Text("a song") },
                settings = { Text("the settings") },
            )
        }
        compose.onNodeWithText("count 0").performClick()
        compose.runOnIdle {
            navigator.open(song)
            navigator.open(Destination.Settings)
        }
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("count 1").assertExists()
    }

    @Test
    fun aPoppedScreenDoesNotKeepItsStateForTheNextOneAtThatPlace() {
        val navigator = Navigator(listOf(Destination.List))
        compose.setContent {
            TiggidyShell(
                navigator,
                setup = {},
                list = { Text("the list") },
                song = { _, _ -> Text("a song") },
                settings = {
                    var count by rememberSaveable { mutableIntStateOf(0) }
                    Button(onClick = { count++ }) { Text("settings $count") }
                },
            )
        }
        compose.runOnIdle { navigator.open(Destination.Settings) }
        compose.onNodeWithText("settings 0").performClick()
        compose.onNodeWithText("settings 1").assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.runOnIdle { navigator.open(Destination.Settings) }
        compose.onNodeWithText("settings 0").assertExists()
    }

    @Test
    fun theScreensAreToldWhichOneIsOnTopAndComeToTheFrontAgainAfterABack() {
        val navigator = Navigator(listOf(Destination.List, Destination.Settings))
        var listFronts = 0
        var settingsFronts = 0
        compose.setContent {
            TiggidyShell(
                navigator,
                setup = {},
                list = { onTop ->
                    ComesToFrontEffect(onTop) { listFronts++ }
                    Text("the list")
                },
                song = { _, _ -> },
                settings = { onTop ->
                    ComesToFrontEffect(onTop) { settingsFronts++ }
                    Text("the settings")
                },
            )
        }
        compose.waitForIdle()
        assertEquals(0, listFronts)
        assertEquals(1, settingsFronts)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(1, listFronts)
        assertEquals(1, settingsFronts)
    }

    @Test
    fun onlyTheScreenOnTopComesToTheFrontWhenTheActivityIsResumedAgain() {
        val navigator = Navigator(listOf(Destination.List, Destination.Settings))
        var listFronts = 0
        var settingsFronts = 0
        compose.setContent {
            TiggidyShell(
                navigator,
                setup = {},
                list = { onTop ->
                    ComesToFrontEffect(onTop) { listFronts++ }
                    Text("the list")
                },
                song = { _, _ -> },
                settings = { onTop ->
                    ComesToFrontEffect(onTop) { settingsFronts++ }
                    Text("the settings")
                },
            )
        }
        compose.waitForIdle()
        val scenario: ActivityScenario<ComponentActivity> = compose.activityRule.scenario
        scenario.moveToState(Lifecycle.State.STARTED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        assertEquals(0, listFronts)
        assertEquals(2, settingsFronts)
    }

    @Test
    fun anInAppBackTakesTheSameExitAsTheGestureAndTheStackIsPoppedAfterIt() {
        val navigator = Navigator(listOf(Destination.List, Destination.Settings))
        compose.setContent {
            TiggidyShell(
                navigator,
                setup = {},
                list = { Text("the list") },
                song = { _, _ -> },
                settings = {
                    Button(onClick = { compose.activity.onBackPressedDispatcher.onBackPressed() }) {
                        Text("arrow")
                    }
                },
            )
        }
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("arrow").performClick()
        compose.mainClock.advanceTimeBy(100)
        assertEquals(2, navigator.entries.size)
        compose.mainClock.advanceTimeBy(300)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(listOf<Destination>(Destination.List), navigator.entries)
        compose.onNodeWithText("the list").assertExists()
    }

    @Test
    fun aGestureWithTheTouchMovingUpAndDownFromTheRightEdgeStillPopsOnRelease() {
        val navigator = Navigator(listOf(Destination.List, Destination.Settings))
        show(navigator)
        val dispatcher = compose.activity.onBackPressedDispatcher
        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(
                BackEventCompat(0.9f, 0.2f, 0f, BackEventCompat.EDGE_RIGHT),
            )
            dispatcher.dispatchOnBackProgressed(
                BackEventCompat(0.5f, 0.9f, 0.4f, BackEventCompat.EDGE_RIGHT),
            )
            dispatcher.dispatchOnBackProgressed(
                BackEventCompat(0.4f, 0.0f, 0.7f, BackEventCompat.EDGE_RIGHT),
            )
        }
        compose.waitForIdle()
        assertEquals(2, navigator.entries.size)
        compose.onNodeWithText("the settings").assertExists()
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(listOf<Destination>(Destination.List), navigator.entries)
        compose.onNodeWithText("the list").assertExists()
    }

    @Test
    fun aSecondBackWhileTheExitRunsIsIgnored() {
        val navigator =
            Navigator(
                listOf(
                    Destination.List,
                    Destination.Song("content://x/1".toUri()),
                    Destination.Settings,
                ),
            )
        show(navigator)
        compose.mainClock.autoAdvance = false
        val dispatcher = compose.activity.onBackPressedDispatcher
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(60)
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(2, navigator.entries.size)
        assertFalse(navigator.entries.contains(Destination.Settings))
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
                song = { _, _ -> },
                settings = { Text(stringResource(R.string.title_settings)) },
            )
        }
        compose.onNodeWithText("Einstellungen").assertExists()
    }

    @Test
    fun backFromAssigningASongLeavesThatPageAndNotTheSong() {
        val song = Destination.Song("content://x/1".toUri())
        show(Navigator(listOf(Destination.List, song, Destination.Assign(song.uri))))
        compose.onNodeWithText("which song is content://x/1").assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("a song: content://x/1").assertExists()
        assertEquals(1, leftAssign)
        assertEquals(emptyList<Destination.Song>(), left)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(1, leftAssign)
    }
}
