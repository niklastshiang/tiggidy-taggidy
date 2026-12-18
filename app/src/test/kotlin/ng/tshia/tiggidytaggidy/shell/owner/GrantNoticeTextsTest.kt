package ng.tshia.tiggidytaggidy.shell.owner

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The texts, the channel and the tap of the notification "songs wait for you to open the app". */
@RunWith(RobolectricTestRunner::class)
class GrantNoticeTextsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun posted() =
        shadowOf(manager)
            .activeNotifications
            .single { it.id == PlatformGrantNotifier.ID }
            .notification

    private fun title() = posted().extras.getCharSequence("android.title").toString()

    private fun text() = posted().extras.getCharSequence("android.text").toString()

    @Test
    fun withoutThePermissionNothingCanBeShown() {
        val notifier = PlatformGrantNotifier(context)
        assertFalse(notifier.canShow())
        assertFalse(notifier.announce(2))
        assertEquals(0, shadowOf(manager).activeNotifications.size)
    }

    @Test
    fun englishSingularPluralChannelAndWhyAreSaidAndTheTapOpensTheApp() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifier = PlatformGrantNotifier(context)
        assertTrue(notifier.announce(1))
        assertEquals("1 song waits for you to open the app", title())
        assertEquals("Android lets the app write to your songs only while it is open.", text())
        assertEquals("Waiting for you", manager.getNotificationChannel("grants").name.toString())
        assertEquals(
            NotificationManager.IMPORTANCE_LOW,
            manager.getNotificationChannel("grants").importance,
        )
        assertTrue(notifier.announce(3))
        assertEquals("3 songs wait for you to open the app", title())
        val tap = shadowOf(posted().contentIntent).savedIntent
        assertEquals(
            "ng.tshia.tiggidytaggidy." + "Main" + "Activity",
            tap.component?.className,
        )
        notifier.cancel()
        assertEquals(0, shadowOf(manager).activeNotifications.size)
    }

    @Test
    @Config(qualifiers = "de")
    fun germanSingularPluralChannelAndWhy() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifier = PlatformGrantNotifier(context)
        assertTrue(notifier.announce(1))
        assertEquals("1 Song wartet darauf, dass du die App öffnest", title())
        assertEquals(
            "Android erlaubt der App nur bei geöffneter App, in deine Songs zu schreiben.",
            text(),
        )
        assertEquals("Wartet auf dich", manager.getNotificationChannel("grants").name.toString())
        assertTrue(notifier.announce(4))
        assertEquals("4 Songs warten darauf, dass du die App öffnest", title())
    }
}
