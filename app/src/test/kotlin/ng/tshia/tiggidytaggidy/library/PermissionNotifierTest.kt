package ng.tshia.tiggidytaggidy.library

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
class PermissionNotifierTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private lateinit var notifier: PermissionNotifier

    @Before
    fun setUp() {
        notifier = PermissionNotifier(context)
    }

    private fun posted() = shadowOf(manager).allNotifications

    private fun grant() = shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    private fun text(n: Notification, key: String) = n.extras.getCharSequence(key).toString()

    @Test
    fun showPostsOneNoticeWithTheMissingNames() {
        grant()
        notifier.show(listOf(Requirement.MANAGE_MEDIA, Requirement.INTERNET))
        val notification = posted().single()
        assertEquals("notices", notification.channelId)
        assertEquals("Tiggidy Taggidy is paused", text(notification, "android.title"))
        assertEquals(
            "Missing: Media management, Network",
            text(notification, "android.text"),
        )
        assertEquals(
            "Missing: Media management, Network",
            text(notification, "android.bigText"),
        )
        assertTrue(notification.flags and Notification.FLAG_AUTO_CANCEL != 0)
        assertEquals(2, shadowOf(manager).activeNotifications.single().id)
        val channel = manager.getNotificationChannel("notices")
        assertEquals("Notices", channel.name.toString())
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, channel.importance)
    }

    @Test
    fun theNoticeNamesOnlyTheBlockingOnes() {
        grant()
        notifier.show(listOf(Requirement.POST_NOTIFICATIONS, Requirement.MANAGE_MEDIA))
        assertEquals("Missing: Media management", text(posted().single(), "android.text"))
    }

    @Test
    fun withNothingThatBlocksNoNoticeIsPosted() {
        grant()
        notifier.show(listOf(Requirement.POST_NOTIFICATIONS))
        assertTrue(posted().isEmpty())
    }

    @Test
    fun theNoticeSoundsOnlyOnceWhileItStays() {
        // The job runs every 15 minutes or more often; a notice that is already shown stays quiet.
        grant()
        PermissionNotifier(context).show(listOf(Requirement.MANAGE_MEDIA))
        assertTrue(posted().single().flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
    }

    @Test
    fun theNoticeOpensTheApp() {
        grant()
        notifier.show(listOf(Requirement.MANAGE_MEDIA))
        val intent = shadowOf(posted().single().contentIntent).savedIntent
        assertEquals("ng.tshia.tiggidytaggidy.MainActivity", intent.component?.className)
    }

    @Test
    fun withoutALaunchActivityTheNoticeHasNoContentIntent() {
        grant()
        val noLauncher =
            object : ContextWrapper(context) {
                override fun getPackageName() = "ng.tshia.tiggidytaggidy.nolauncher"
            }
        PermissionNotifier(noLauncher).show(listOf(Requirement.MANAGE_MEDIA))
        assertNull(posted().single().contentIntent)
    }

    @Test
    fun aSecondShowReplacesTheFirst() {
        grant()
        notifier.show(listOf(Requirement.MANAGE_MEDIA, Requirement.POST_NOTIFICATIONS))
        notifier.show(listOf(Requirement.READ_MEDIA_AUDIO))
        assertEquals("Missing: Music access", text(posted().single(), "android.text"))
    }

    @Test
    fun clearRemovesTheNoticeAndLeavesTheProgressAlone() {
        grant()
        ProgressNotifier(context).update(1, 2)
        notifier.show(listOf(Requirement.MANAGE_MEDIA))
        notifier.clear()
        assertEquals(listOf(1), shadowOf(manager).activeNotifications.map { it.id })
    }

    @Test
    fun withoutThePermissionNothingIsPostedAndTheWarningIsLogged() {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.show(listOf(Requirement.MANAGE_MEDIA, Requirement.POST_NOTIFICATIONS))
        assertTrue(posted().isEmpty())
        assertTrue(
            ShadowLog.getLogsForTag("TiggidyLibrary").any {
                it.msg == "paused, missing: MANAGE_MEDIA"
            },
        )
    }
}
