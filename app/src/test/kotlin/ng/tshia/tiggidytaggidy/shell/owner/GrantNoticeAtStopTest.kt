package ng.tshia.tiggidytaggidy.shell.owner

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.work.testing.WorkManagerTestInitHelper
import ng.tshia.tiggidytaggidy.MainActivity
import ng.tshia.tiggidytaggidy.NoGrantApplication
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.library.FakeFileProvider
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.shell.setup.setupStore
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
import org.robolectric.annotation.Config

/**
 * What the owner is told when the app leaves the front (SPEC-write-grants, "Found on the phone on
 * 2026-12-18", rule 5): songs still wait for the app, so the notice is posted under its limits; the
 * activity's start posts nothing. The pass of the activity does nothing here ([NoticeWorkRule]), as
 * if it had failed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = NoGrantApplication::class, qualifiers = "w412dp-h2400dp-xhdpi")
class GrantNoticeAtStopTest {
    private val compose = createEmptyComposeRule()

    @get:Rule
    val rules: RuleChain =
        RuleChain.outerRule(NoticeWorkRule()).around(SharedDatabaseRule()).around(compose)

    private val context = RuntimeEnvironment.getApplication()
    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Before
    fun aSongWaitsForTheGrant() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        // The media store holds the song's row (the count of waiting songs asks it).
        Robolectric.setupContentProvider(FakeFileProvider::class.java, "media").idRows = listOf(1L)
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        setupStore(context).finished = true
        val song =
            Song(
                Uri.parse("content://media/external/audio/media/1"),
                "M/",
                "a.mp3",
                "audio/mpeg",
                1,
                1,
            )
        val queue = SongQueue(QueueDatabase.shared(context))
        queue.enqueue("external_primary", listOf(song), 1)
        queue.markWaiting(song)
    }

    private fun posted() = shadowOf(manager).activeNotifications.count { it.id == 8 }

    @Test
    fun aStopForATurnOfTheScreenIsNoLeavingAndSpendsNothing() {
        // Nothing is open (the activity is not started): only the kind of the stop decides.
        NoticeWork.stopped(context, changingConfigurations = true)
        NoticeWork.idle()
        assertEquals(0, posted())
        NoticeWork.stopped(context, changingConfigurations = false)
        NoticeWork.idle()
        assertEquals(1, posted())
    }

    @Test
    fun theNoticeIsPostedWhenTheAppLeavesTheFrontAndNotWhenItComes() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("Your songs").fetchSemanticsNodes().isNotEmpty()
            }
            NoticeWork.idle()
            assertEquals(0, posted())
            scenario.moveToState(Lifecycle.State.CREATED)
            NoticeWork.idle()
            assertEquals(1, posted())
        }
    }
}
