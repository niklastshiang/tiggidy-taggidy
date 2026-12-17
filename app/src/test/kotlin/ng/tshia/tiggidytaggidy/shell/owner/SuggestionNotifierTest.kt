package ng.tshia.tiggidytaggidy.shell.owner

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import ng.tshia.tiggidytaggidy.library.PermissionNotifier
import ng.tshia.tiggidytaggidy.library.Requirement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The notification about suggestions on the (Robolectric) phone: its texts as drawn
 * (`docs/drawings/release7/notification.html`), its channel, its tap, the way it is made quiet and
 * what happens without the permission or with the channel switched off (app-shell-77).
 */
@RunWith(RobolectricTestRunner::class)
class SuggestionNotifierTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private lateinit var notifier: PlatformSuggestionNotifier

    @Before
    fun setUp() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier = PlatformSuggestionNotifier(context)
    }

    private fun posted() = shadowOf(manager).allNotifications

    private fun text(n: Notification, key: String) = n.extras.getCharSequence(key).toString()

    @Test
    fun theTextsAreAsDrawnWithTheNumberAndNoSongName() {
        assertTrue(notifier.announce(12))
        val n = posted().single()
        assertEquals("12 songs have suggestions", text(n, Notification.EXTRA_TITLE))
        assertEquals(
            "Look through them and accept what you want. Nothing has been written into your files.",
            text(n, Notification.EXTRA_TEXT),
        )
        assertEquals(text(n, Notification.EXTRA_TEXT), text(n, Notification.EXTRA_BIG_TEXT))
    }

    @Test
    fun canShowFollowsThePermissionTheAppAndTheChannel() {
        assertTrue(notifier.canShow())
        shadowOf(manager).setNotificationsEnabled(false)
        assertFalse(notifier.canShow())
        shadowOf(manager).setNotificationsEnabled(true)
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(notifier.canShow())
    }

    @Test
    fun aTapFromTheRecentsIsNotATap() {
        val replayed =
            Intent(PlatformSuggestionNotifier.ACTION_OPEN)
                .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertFalse(PlatformSuggestionNotifier.opens(replayed))
    }

    @Test
    fun oneSongSaysItInTheSingular() {
        notifier.announce(1)
        assertEquals("1 song has suggestions", text(posted().single(), Notification.EXTRA_TITLE))
    }

    @Test
    fun itHasItsOwnQuietChannelCalledSuggestions() {
        notifier.announce(3)
        val n = posted().single()
        assertEquals("suggestions", n.channelId)
        val channel = manager.getNotificationChannel("suggestions")
        assertEquals("Suggestions", channel.name.toString())
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
        assertEquals(7, shadowOf(manager).activeNotifications.single().id)
        assertTrue(n.flags and Notification.FLAG_AUTO_CANCEL != 0)
        assertTrue(n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        assertEquals(0, n.flags and Notification.FLAG_ONGOING_EVENT)
    }

    @Test
    fun itShowsOnTheLockScreenAsTheOtherNoticesDo() {
        val other = PermissionNotifier(context)
        other.show(listOf(Requirement.MANAGE_MEDIA))
        notifier.announce(3)
        assertEquals(2, posted().size)
        val visibilities = posted().map { it.visibility }.toSet()
        assertEquals(1, visibilities.size)
    }

    @Test
    fun theTapIsAnImmutableIntentToTheActivityThatAsksForTheFilter() {
        notifier.announce(3)
        val pending = posted().single().contentIntent
        val saved = shadowOf(pending)
        val intent = saved.savedIntent
        assertEquals("ng.tshia.tiggidytaggidy.MainActivity", intent.component?.className)
        assertTrue(PlatformSuggestionNotifier.opens(intent))
        assertEquals(PlatformSuggestionNotifier.ACTION_OPEN, intent.action)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(saved.flags and PendingIntent.FLAG_IMMUTABLE != 0)
    }

    @Test
    fun otherIntentsAreNotTheTap() {
        assertFalse(PlatformSuggestionNotifier.opens(null))
        assertFalse(PlatformSuggestionNotifier.opens(Intent(Intent.ACTION_MAIN)))
        assertTrue(PlatformSuggestionNotifier.opens(Intent(PlatformSuggestionNotifier.ACTION_OPEN)))
    }

    @Test
    fun anUpdateChangesTheNumberOfTheShownOneInPlaceAndSilently() {
        notifier.announce(5)
        val first = posted().single()
        notifier.update(4)
        val n = posted().single()
        assertEquals(1, posted().size)
        assertEquals("4 songs have suggestions", text(n, Notification.EXTRA_TITLE))
        assertTrue(n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        assertEquals(first.`when`, n.`when`)
        assertNotNull(n.contentIntent)
    }

    @Test
    fun anUpdateOfOneThatIsNotUpPostsNothing() {
        notifier.update(4)
        assertEquals(0, posted().size)
        assertTrue(notifier.announce(5))
        notifier.cancel()
        notifier.update(4)
        assertEquals(0, posted().size)
    }

    @Test
    fun anUpdateWithTheSameNumberChangesNothing() {
        notifier.announce(5)
        val first = posted().single()
        notifier.update(5)
        assertEquals(first, posted().single())
    }

    @Test
    fun isUpAndCancelFollowTheNotification() {
        assertFalse(notifier.isUp())
        notifier.announce(2)
        assertTrue(notifier.isUp())
        notifier.cancel()
        assertFalse(notifier.isUp())
        assertEquals(0, posted().size)
    }

    @Test
    fun withoutThePermissionNothingBreaksAndNothingIsShown() {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(notifier.announce(3))
        assertEquals(0, posted().size)
        notifier.update(2)
        notifier.cancel()
        assertFalse(notifier.isUp())
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(notifier.announce(3))
    }

    @Test
    fun withNotificationsSwitchedOffForTheAppNothingIsShown() {
        shadowOf(manager).setNotificationsEnabled(false)
        assertFalse(notifier.announce(3))
        assertEquals(0, posted().size)
        shadowOf(manager).setNotificationsEnabled(true)
        assertTrue(notifier.announce(3))
    }

    @Test
    fun withTheChannelSwitchedOffNothingIsShownAndItIsLeftAsTheOwnerSetIt() {
        manager.createNotificationChannel(
            NotificationChannel("suggestions", "Suggestions", NotificationManager.IMPORTANCE_NONE),
        )
        assertFalse(notifier.announce(3))
        assertEquals(0, posted().size)
        assertEquals(
            NotificationManager.IMPORTANCE_NONE,
            manager.getNotificationChannel("suggestions").importance,
        )
    }

    @Test
    @Config(qualifiers = "de")
    fun theGermanTextsAreAsDrawn() {
        notifier.announce(12)
        val n = posted().single()
        assertEquals("12 Songs haben Vorschläge", text(n, Notification.EXTRA_TITLE))
        assertEquals(
            "Sieh sie durch und übernimm, was du willst. In deine Dateien wurde nichts geschrieben.",
            text(n, Notification.EXTRA_TEXT),
        )
        assertEquals("Vorschläge", manager.getNotificationChannel("suggestions").name.toString())
    }

    @Test
    @Config(qualifiers = "de")
    fun oneSongInGerman() {
        notifier.announce(1)
        assertEquals("1 Song hat Vorschläge", text(posted().single(), Notification.EXTRA_TITLE))
    }
}
