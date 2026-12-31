package ng.tshia.tiggidytaggidy.shell.wrapup

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.work.testing.WorkManagerTestInitHelper
import ng.tshia.tiggidytaggidy.MainActivity
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.shell.owner.NoticeWorkRule
import ng.tshia.tiggidytaggidy.shell.setup.setupStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/** The tap on the notification, through its real intent and the real activity (SPEC-wrap-up 15). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class WrapUpTapTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val compose = createEmptyComposeRule()

    @get:Rule val rules: RuleChain = RuleChain.outerRule(NoticeWorkRule()).around(compose)

    private val context: Application = RuntimeEnvironment.getApplication()
    private var activity: ActivityController<MainActivity>? = null

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        setupStore(context).finished = true
    }

    @After
    fun tearDown() {
        activity?.pause()?.stop()?.destroy()
        compose.waitForIdle()
    }

    private fun tap(): Intent {
        WrapUpNotifier(context).announce()
        val posted = shadowOf(context.getSystemService(NotificationManager::class.java))
        return shadowOf(posted.allNotifications.single().contentIntent).savedIntent
    }

    private fun start(intent: Intent) {
        activity = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        compose.waitForIdle()
    }

    private fun pages() = compose.onAllNodesWithTag(WRAP_UP_TAG).fetchSemanticsNodes().size

    @Test
    fun fromAClosedAppItOpensThePagesOnceAndTheyCanBeLeft() {
        start(tap())
        compose.waitUntil(10_000) { pages() == 1 }
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitUntil(10_000) { pages() == 0 }
        activity!!.recreate()
        compose.waitForIdle()
        assertEquals(0, pages())
    }

    @Test
    fun aRunningAppOpensThePagesToo() {
        val intent = tap()
        start(Intent(context, MainActivity::class.java))
        assertEquals(0, pages())
        activity!!.newIntent(intent)
        compose.waitUntil(10_000) { pages() == 1 }
        compose.onNodeWithTag(WRAP_UP_TAG).assertExists()
    }
}
