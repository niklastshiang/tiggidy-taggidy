package ng.tshia.tiggidytaggidy.library

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ProgressNotifierTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private lateinit var notifier: ProgressNotifier

    @Before
    fun setUp() {
        notifier = ProgressNotifier(context)
    }

    private fun posted() = shadowOf(manager).allNotifications

    private fun extra(n: android.app.Notification, key: String) =
        n.extras.getCharSequence(key).toString()

    @Test
    fun updatePostsOneOngoingQuietNotification() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.update(2, 5)
        val notification = posted().single()
        assertEquals("progress", notification.channelId)
        assertEquals("Working on songs", extra(notification, "android.title"))
        assertEquals("2 of 5 songs done", extra(notification, "android.text"))
        assertTrue(notification.flags and android.app.Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(1, shadowOf(manager).activeNotifications.single().id)
        val channel = manager.getNotificationChannel("progress")
        assertEquals("Progress", channel.name.toString())
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
    }

    @Test
    fun theTextIsSingularForOneSong() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.update(0, 1)
        assertEquals("0 of 1 song done", extra(posted().single(), "android.text"))
    }

    @Test
    fun theBarIsDeterminateWithATotalAndNotWithout() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.update(2, 5)
        val bar = posted().single().extras
        assertEquals(2, bar.getInt("android.progress"))
        assertEquals(5, bar.getInt("android.progressMax"))
        assertFalse(bar.getBoolean("android.progressIndeterminate"))

        notifier.looking(2, handsOver = true)
        val looking = posted().single()
        assertEquals("Looking at which songs need work.", extra(looking, "android.text"))
        assertTrue(looking.extras.getBoolean("android.progressIndeterminate"))
    }

    @Test
    fun aRunThatHandsNothingOverPostsNoNotificationWhileItLooks() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.looking(0, handsOver = false)
        assertTrue(posted().isEmpty())
    }

    @Test
    fun laterUpdatesReplaceTheSameNotification() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.update(1, 4)
        notifier.update(2, 4)
        assertEquals("2 of 4 songs done", extra(posted().single(), "android.text"))
    }

    @Test
    fun clearRemovesIt() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.update(1, 4)
        notifier.clear()
        assertTrue(posted().isEmpty())
    }

    @Test
    fun withoutThePermissionNothingIsPosted() {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.update(1, 4)
        assertTrue(posted().isEmpty())
    }
}
