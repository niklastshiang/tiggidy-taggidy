package ng.tshia.tiggidytaggidy.debug

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import ng.tshia.tiggidytaggidy.library.FakeMediaProvider
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.addPrimaryVolume
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class QueueDebugActivityTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app: Application = ApplicationProvider.getApplicationContext()

    @After
    fun cleanUp() {
        app.deleteDatabase(QueueDatabase.FILE_NAME)
    }

    @Test
    fun withoutThePermissionItSaysSo() {
        ActivityScenario.launch(QueueDebugActivity::class.java).use {
            compose.onNodeWithText("READ_MEDIA_AUDIO missing").assertExists()
        }
    }

    @Test
    fun withThePermissionItFillsTheQueueAndListsIt() {
        shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        addPrimaryVolume(app)
        val provider = Robolectric.setupContentProvider(FakeMediaProvider::class.java, "media")
        provider.cursorRows =
            listOf(arrayOf(1L, "Music/", "found.mp3", "audio/mpeg", 100L, 1L, 0, 10L, 20L, 30L))
        ActivityScenario.launch(QueueDebugActivity::class.java).use {
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("found.mp3").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("1 songs queued").assertExists()
            compose.onNodeWithText("Music/ - BACKLOG").assertExists()
            compose.onNodeWithText("Refresh").performClick()
            compose.onNodeWithText("found.mp3").assertExists()
        }
    }

    @Test
    fun theTestWriteButtonShowsAResultLine() {
        shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        addPrimaryVolume(app)
        val provider = Robolectric.setupContentProvider(FakeMediaProvider::class.java, "media")
        provider.cursorRows =
            listOf(arrayOf(1L, "Music/", "found.mp3", "audio/mpeg", 100L, 1L, 0, 10L, 20L, 30L))
        ActivityScenario.launch(QueueDebugActivity::class.java).use {
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("found.mp3").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Test write (first song)").performClick()
            compose.waitUntil(5_000) {
                compose
                    .onAllNodesWithText("Test write:", substring = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
        }
    }

    @Test
    fun theProbeButtonShowsThePeakMemoryLine() {
        shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        addPrimaryVolume(app)
        val provider = Robolectric.setupContentProvider(FakeMediaProvider::class.java, "media")
        provider.cursorRows =
            listOf(arrayOf(1L, "Music/", "found.mp3", "audio/mpeg", 100L, 1L, 0, 10L, 20L, 30L))
        ActivityScenario.launch(QueueDebugActivity::class.java).use {
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("found.mp3").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Probe audio (test files)").performClick()
            compose.waitUntil(5_000) {
                compose
                    .onAllNodesWithText("peak memory:", substring = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            compose.onNodeWithText("no tiggidy-test songs queued").assertExists()
        }
    }
}
