package ng.tshia.tiggidytaggidy.library

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import org.junit.Assert.assertEquals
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

    @Test
    fun updatePostsOneOngoingQuietNotification() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.update(2, 5)
        val notification = posted().single()
        assertEquals("progress", notification.channelId)
        assertEquals(
            "Working on songs",
            notification.extras.getCharSequence("android.title").toString(),
        )
        assertEquals(
            "2 done, 5 left",
            notification.extras.getCharSequence("android.text").toString(),
        )
        assertTrue(notification.flags and android.app.Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(1, shadowOf(manager).activeNotifications.single().id)
        val channel = manager.getNotificationChannel("progress")
        assertEquals("Progress", channel.name.toString())
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
    }

    @Test
    fun laterUpdatesReplaceTheSameNotification() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.update(1, 4)
        notifier.update(2, 3)
        assertEquals(
            "2 done, 3 left",
            posted().single().extras.getCharSequence("android.text").toString(),
        )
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
