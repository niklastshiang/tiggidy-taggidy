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
    private var clock = 0L
    private lateinit var notifier: ProgressNotifier

    @Before
    fun setUp() {
        // A clock that goes a second on at every look: these tests are about what one posting says.
        notifier =
            ProgressNotifier(
                context,
                {
                    clock += 1_000
                    clock
                },
            )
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
        assertEquals("Songs in the studio", extra(notification, "android.title"))
        assertEquals("2 of 5 songs done", extra(notification, "android.text"))
        assertTrue(notification.flags and android.app.Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(1, shadowOf(manager).activeNotifications.single().id)
        val channel = manager.getNotificationChannel("progress")
        assertEquals("Progress", channel.name.toString())
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
    }

    @Test
    fun aTapOpensTheAppAndTheNotificationStays() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.looking(0, handsOver = true)
        val looking = posted().single()
        notifier.update(2, 5)
        val counting = posted().single()
        for (notification in listOf(looking, counting)) {
            val intent = shadowOf(notification.contentIntent).savedIntent
            assertEquals("ng.tshia.tiggidytaggidy.MainActivity", intent.component?.className)
            assertEquals(0, notification.flags and android.app.Notification.FLAG_AUTO_CANCEL)
        }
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
        assertEquals("Checking which songs need studio time.", extra(looking, "android.text"))
        assertTrue(looking.extras.getBoolean("android.progressIndeterminate"))
    }

    @Test
    fun unfoldedItSaysWhyTheSongsAreInTheRun() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.because(mapOf(RunReason.FIRST_TIME to 1, RunReason.MEASURE to 4))
        notifier.update(2, 5)
        val notification = posted().single()
        assertEquals("2 of 5 songs done", extra(notification, "android.text"))
        assertEquals(
            "2 of 5 songs done\n1 song for the first time · 4 songs to measure",
            extra(notification, "android.bigText"),
        )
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
    fun aRunThatEndsSongsAtOnceIsPostedAboutOnceASecondWithItsFirstAndLastValue() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        var clock = 10_000L
        val throttled = ProgressNotifier(context, { clock })
        fun text() = extra(posted().single(), "android.text")
        // Eight songs ended within 35 ms each, as the eight with a remembered miss did.
        throttled.looking(0, handsOver = true)
        assertEquals("Checking which songs need studio time.", text())
        val seen = mutableListOf<String>()
        for (done in 0..8) {
            clock += 35
            throttled.update(done, 8)
            seen += text()
        }
        // The first value of the songs is posted at once, the ones inside the second are not, the
        // last is.
        assertEquals(List(8) { "0 of 8 songs done" }, seen.take(8))
        assertEquals("8 of 8 songs done", seen.last())
    }

    @Test
    fun theValuesInTheSecondAreNotPostedAndTheNextAfterItIs() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        var clock = 0L
        val throttled = ProgressNotifier(context, { clock })
        throttled.update(1, 10)
        assertEquals("1 of 10 songs done", extra(posted().single(), "android.text"))
        clock = 400
        throttled.update(2, 10)
        clock = 999
        throttled.update(3, 10)
        assertEquals("1 of 10 songs done", extra(posted().single(), "android.text"))
        clock = 1_000
        throttled.update(4, 10)
        assertEquals("4 of 10 songs done", extra(posted().single(), "android.text"))
        clock = 1_100
        throttled.update(5, 10)
        assertEquals("4 of 10 songs done", extra(posted().single(), "android.text"))
    }

    @Test
    fun clearRemovesItAndTheNextRunPostsItsFirstValueAtOnce() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        var clock = 0L
        val throttled = ProgressNotifier(context, { clock })
        throttled.update(1, 10)
        throttled.update(2, 10)
        throttled.clear()
        assertTrue(posted().isEmpty())
        // A new run a moment later: its first value is posted, though the last post was recent.
        clock = 50
        throttled.update(0, 3)
        assertEquals("0 of 3 songs done", extra(posted().single(), "android.text"))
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
