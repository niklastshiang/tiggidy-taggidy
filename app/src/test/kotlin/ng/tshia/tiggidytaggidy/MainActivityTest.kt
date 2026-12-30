package ng.tshia.tiggidytaggidy

import android.content.ComponentName
import android.content.pm.ActivityInfo
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import ng.tshia.tiggidytaggidy.shell.owner.GrantPassOutcome
import ng.tshia.tiggidytaggidy.shell.owner.NoticeWorkRule
import ng.tshia.tiggidytaggidy.shell.owner.PassState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule val rules: RuleChain = RuleChain.outerRule(NoticeWorkRule()).around(compose)

    @Test
    fun aFreshInstallAsksForABackupAndThenStartsAtTheFirstSetupStep() {
        // SPEC-backup 18.
        compose.onNodeWithText("Been here before?").assertExists()
        compose.onNodeWithText("Begin without a backup").performClick()
        compose.onNodeWithText("Your songs, centre stage").assertExists()
        compose.onNodeWithText("Allow music access").assertExists()
    }

    @Test
    fun aStartWithAnotherIntentReachesTheActivityThatIsThere() {
        // SPEC-app-shell, Screens: a second activity on top of the first builds the whole list too.
        val app = RuntimeEnvironment.getApplication()
        val info =
            app.packageManager.getActivityInfo(ComponentName(app, MainActivity::class.java), 0)
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, info.launchMode)
    }

    @Test
    fun theAppComingToTheFrontPutsThePassBackToNoneYet() {
        // SPEC-status 2g: what the last pass of an earlier visit said is not said again.
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        GrantPassOutcome.set(5)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertEquals(PassState.NoneYet, GrantPassOutcome.state())
    }

    @Test
    fun aFreshInstallShowsTheSetupAndNeverTheNewsWindow() {
        // SPEC-whats-new 1: the setup and the window never appear together. (The version and the
        // tick are tested on the real stores in NewsWiringTest: a second activity in one test
        // run gets the first one's application in its view models, so preferences cannot be read
        // back here.)
        compose.onNodeWithText("Been here before?").assertExists()
        compose.onAllNodesWithText("Got it").assertCountEquals(0)
        compose.onAllNodesWithText("New in version", substring = true).assertCountEquals(0)
    }
}
