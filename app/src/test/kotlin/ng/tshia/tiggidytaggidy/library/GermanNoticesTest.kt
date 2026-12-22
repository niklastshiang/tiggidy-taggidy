package ng.tshia.tiggidytaggidy.library

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import ng.tshia.tiggidytaggidy.pipeline.AlignmentNotifier
import ng.tshia.tiggidytaggidy.pipeline.BatteryNotifier
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The notification texts come from resources: with the German locale they are German. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de")
class GermanNoticesTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Before fun grant() = shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    private fun posted(id: Int) =
        shadowOf(manager).activeNotifications.single { it.id == id }.notification

    private fun text(n: Notification, key: String) = n.extras.getCharSequence(key).toString()

    @Test
    fun theProgressNotificationIsGerman() {
        ProgressNotifier(context).update(2, 5)
        val n = posted(1)
        assertEquals("Songs werden bearbeitet", text(n, "android.title"))
        assertEquals("2 von 5 Songs fertig", text(n, "android.text"))
        assertEquals("Fortschritt", manager.getNotificationChannel("progress").name.toString())
    }

    @Test
    fun theProgressNotificationIsGermanForOneSongAndWhileLooking() {
        val notifier = ProgressNotifier(context)
        notifier.update(0, 1)
        assertEquals("0 von 1 Song fertig", text(posted(1), "android.text"))
        notifier.looking(0, handsOver = true)
        assertEquals(
            "Die App sieht nach, welche Songs Arbeit brauchen.",
            text(posted(1), "android.text"),
        )
    }

    @Test
    fun thePausedNoticeNamesTheRequirementsInGerman() {
        PermissionNotifier(context).show(listOf(Requirement.MANAGE_MEDIA, Requirement.INTERNET))
        val n = posted(2)
        assertEquals("Tiggidy Taggidy pausiert", text(n, "android.title"))
        assertEquals("Fehlt: Medienverwaltung, Netzwerk", text(n, "android.text"))
        assertEquals("Hinweise", manager.getNotificationChannel("notices").name.toString())
    }

    @Test
    fun theBatteryNoticeForSongsToHearSaysTheyAreWorkedOnInGerman() {
        val notifier = BatteryNotifier(context)
        notifier.show(1, forGenre = 1)
        assertEquals(
            "Akkueinstellung nötig, um 1 Song zu bearbeiten",
            text(posted(3), "android.title"),
        )
        notifier.show(4, forGenre = 3)
        assertEquals(
            "Akkueinstellung nötig, um 4 Songs zu bearbeiten",
            text(posted(3), "android.title"),
        )
    }

    @Test
    fun theBatteryNoticeUsesTheGermanPlural() {
        val notifier = BatteryNotifier(context)
        notifier.show(1)
        assertEquals(
            "Akkueinstellung nötig, um 1 Song zu synchronisieren",
            text(posted(3), "android.title"),
        )
        notifier.show(4)
        assertEquals(
            "Akkueinstellung nötig, um 4 Songs zu synchronisieren",
            text(posted(3), "android.title"),
        )
        assertEquals(
            "Einstellungen → Apps → Tiggidy Taggidy → Akku: Uneingeschränkt",
            text(posted(3), "android.text"),
        )
    }

    @Test
    fun theAlignmentNotificationsAreGerman() {
        val cancel =
            PendingIntent.getBroadcast(context, 0, Intent("cancel"), PendingIntent.FLAG_IMMUTABLE)
        val notifier = AlignmentNotifier(context, cancel)
        notifier.aligning("Song", 2, 3, "content://song")
        val n = posted(AlignmentNotifier.ID)
        assertEquals("Songtexte synchronisieren: Song (2 von 3)", text(n, "android.title"))
        assertEquals("Abbrechen", n.actions.single().title.toString())
        notifier.modelProblem("x")
        val problem = posted(5)
        assertEquals("Synchronisierung gestoppt", text(problem, "android.title"))
        assertEquals(
            "Die Modelle für die Songtexte fehlen oder sind defekt: x",
            text(problem, "android.text"),
        )
    }
}
