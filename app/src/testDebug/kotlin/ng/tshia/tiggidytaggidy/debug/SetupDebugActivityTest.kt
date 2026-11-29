package ng.tshia.tiggidytaggidy.debug

import android.Manifest
import android.app.AppOpsManager
import android.app.Application
import android.content.Context
import android.os.Process
import android.provider.Settings
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import java.util.concurrent.TimeUnit
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.library.checkIntervalStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SetupDebugActivityTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Before
    fun denyEverything() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            app,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        shadowOf(app)
            .denyPermissions(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.ACCESS_MEDIA_LOCATION,
                Manifest.permission.POST_NOTIFICATIONS,
                Manifest.permission.INTERNET,
            )
        setManageMedia(AppOpsManager.MODE_IGNORED)
    }

    private fun setManageMedia(mode: Int) {
        shadowOf(app.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager)
            .setMode(
                AppOpsManager.permissionToOp(Requirement.MANAGE_MEDIA.permission),
                Process.myUid(),
                app.opPackageName,
                mode,
            )
    }

    @Test
    fun withPermissionsDeniedEveryRowIsMissing() {
        ActivityScenario.launch(SetupDebugActivity::class.java).use {
            compose.onAllNodesWithText("missing", substring = true).assertCountEquals(5)
        }
    }

    @Test
    fun grantForManageMediaOpensItsSettingsPage() {
        ActivityScenario.launch(SetupDebugActivity::class.java).use { scenario ->
            compose.onAllNodesWithText("Grant")[2].performClick()
            scenario.onActivity { activity ->
                val intent = shadowOf(activity).nextStartedActivity
                assertNotNull(intent)
                assertEquals(Settings.ACTION_REQUEST_MANAGE_MEDIA, intent.action)
                assertEquals("package:${activity.packageName}", intent.dataString)
            }
        }
    }

    @Test
    fun grantForInternetOpensTheAppSettingsPage() {
        ActivityScenario.launch(SetupDebugActivity::class.java).use { scenario ->
            compose.onAllNodesWithText("Grant")[4].performClick()
            scenario.onActivity { activity ->
                val intent = shadowOf(activity).nextStartedActivity
                assertNotNull(intent)
                assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
                assertEquals("package:${activity.packageName}", intent.dataString)
            }
        }
    }

    @Test
    fun grantForARuntimePermissionAsksTheSystem() {
        ActivityScenario.launch(SetupDebugActivity::class.java).use { scenario ->
            compose.onAllNodesWithText("Grant")[0].performClick()
            scenario.onActivity { activity ->
                val request = shadowOf(activity).lastRequestedPermission
                assertNotNull(request)
            }
        }
    }

    @Test
    fun resumeRereadsTheState() {
        ActivityScenario.launch(SetupDebugActivity::class.java).use { scenario ->
            compose.onAllNodesWithText("Grant").assertCountEquals(5)
            scenario.moveToState(Lifecycle.State.STARTED)
            shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)
            setManageMedia(AppOpsManager.MODE_ALLOWED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            compose.onAllNodesWithText("Grant").assertCountEquals(3)
            compose.onNodeWithText("READ_MEDIA_AUDIO: granted").assertExists()
            compose.onNodeWithText("MANAGE_MEDIA: granted").assertExists()
        }
    }

    @Test
    fun selectingAnIntervalStoresItAndReschedulesThePeriodicRun() {
        LibraryScheduler(WorkManager.getInstance(app)).start(CheckInterval.DEFAULT)
        ActivityScenario.launch(SetupDebugActivity::class.java).use {
            compose.onNodeWithText("15 min (selected)").assertExists()
            compose.onNodeWithText("2 h").performScrollTo().performClick()
            compose.onNodeWithText("2 h (selected)").assertExists()
        }
        assertEquals(CheckInterval.HOUR_2, checkIntervalStore(app).interval)
        val info =
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(LibraryScheduler.PERIODIC_WORK)
                .get()
                .single()
        assertEquals(TimeUnit.HOURS.toMillis(2), info.periodicityInfo!!.repeatIntervalMillis)
    }

    @Test
    fun togglingTheDebugSinkStoresTheValue() {
        assertEquals(false, debugSinkSwitch(app).on)
        ActivityScenario.launch(SetupDebugActivity::class.java).use {
            compose.onNodeWithText("Debug sink: off").performScrollTo().performClick()
            compose.onNodeWithText("Debug sink: on").assertExists()
            assertEquals(true, debugSinkSwitch(app).on)
            compose.onNodeWithText("Debug sink: on").performScrollTo().performClick()
            compose.onNodeWithText("Debug sink: off").assertExists()
        }
        assertEquals(false, debugSinkSwitch(app).on)
    }
}
