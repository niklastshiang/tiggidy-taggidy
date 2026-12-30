package ng.tshia.tiggidytaggidy.pipeline

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
class AlignmentNotifierTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val cancel =
        PendingIntent.getBroadcast(context, 0, Intent("cancel"), PendingIntent.FLAG_IMMUTABLE)

    private fun grant() = shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    private fun shown(id: Int) =
        shadowOf(manager).activeNotifications.single { it.id == id }.notification

    private fun assertOpensTheApp(n: Notification) =
        assertEquals(
            "ng.tshia.tiggidytaggidy.MainActivity",
            shadowOf(n.contentIntent).savedIntent.component?.className,
        )

    private fun text(n: Notification, key: String) = n.extras.getCharSequence(key)?.toString()

    @Test
    fun theServiceNotificationNamesTheSongAndCanBeCancelled() {
        grant()
        val notifier = AlignmentNotifier(context, cancel)
        notifier.aligning("Bohemian Rhapsody", 2, 3, "content://song")
        val n = shown(AlignmentNotifier.ID)
        assertEquals("alignment", n.channelId)
        assertEquals("Timing lyrics: Bohemian Rhapsody (2 of 3)", text(n, "android.title"))
        assertTrue(n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals("Cancel", n.actions.single().title.toString())
        assertEquals(cancel, n.actions.single().actionIntent)
        assertEquals(
            NotificationManager.IMPORTANCE_LOW,
            manager.getNotificationChannel("alignment").importance,
        )
    }

    @Test
    fun aSongBeingHeardForItsGenreIsNotSaidToBeAligned() {
        grant()
        AlignmentNotifier(context, cancel).hearing("Bohemian Rhapsody", 1, 4, "content://song")
        val n = shown(AlignmentNotifier.ID)
        assertEquals(
            "Listening for the genre: Bohemian Rhapsody (1 of 4)",
            text(n, "android.title"),
        )
        assertEquals("Cancel", n.actions.single().title.toString())
    }

    @Test
    fun aTapOnTheServiceNotificationOpensTheAppAndCancelsNothing() {
        grant()
        val notifier = AlignmentNotifier(context, cancel)
        assertOpensTheApp(notifier.starting())
        notifier.aligning("Song", 1, 1, "content://song")
        notifier.progress(3, 12)
        val n = shown(AlignmentNotifier.ID)
        assertOpensTheApp(n)
        assertEquals(0, n.flags and Notification.FLAG_AUTO_CANCEL)
        assertEquals(cancel, n.actions.single().actionIntent)
    }

    @Test
    fun aTapOnTheModelProblemOpensTheApp() {
        grant()
        AlignmentNotifier(context, cancel).modelProblem("mms.onnx missing")
        assertOpensTheApp(shadowOf(manager).activeNotifications.single().notification)
    }

    @Test
    fun progressKeepsTheTitleAndFillsTheBar() {
        grant()
        val notifier = AlignmentNotifier(context, cancel)
        notifier.aligning("Song", 1, 1, "content://song")
        notifier.progress(3, 12)
        val n = shown(AlignmentNotifier.ID)
        assertEquals("Timing lyrics: Song (1 of 1)", text(n, "android.title"))
        assertEquals(12, n.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertEquals(3, n.extras.getInt(Notification.EXTRA_PROGRESS))
    }

    @Test
    fun theStartingNotificationNeedsNoPermission() {
        val n = AlignmentNotifier(context, cancel).starting()
        assertEquals("Timing lyrics", text(n, "android.title"))
        assertEquals(true, n.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
    }

    @Test
    fun aModelProblemIsASeparateNoticeThatStaysAfterClear() {
        grant()
        val notifier = AlignmentNotifier(context, cancel)
        notifier.aligning("Song", 1, 1, "content://song")
        notifier.modelProblem("mms.onnx missing")
        notifier.clear()
        val n = shadowOf(manager).activeNotifications.single().notification
        assertEquals("notices", n.channelId)
        assertEquals("Timing stopped", text(n, "android.title"))
        assertEquals(
            "The lyrics models are missing or broken: mms.onnx missing",
            text(n, "android.text"),
        )
    }

    @Test
    fun withoutThePermissionNothingIsPostedAndTheModelProblemIsLogged() {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifier = AlignmentNotifier(context, cancel)
        notifier.aligning("Song", 1, 1, "content://song")
        notifier.progress(1, 2)
        notifier.modelProblem("broken")
        assertEquals(0, shadowOf(manager).allNotifications.size)
        assertTrue(
            ShadowLog.getLogsForTag("TiggidyPipeline").any {
                it.msg == "The lyrics models are missing or broken: broken"
            },
        )
    }

    @Test
    fun aLowBatteryNoticeSaysWhereItStoppedAndHowManyStillWait() {
        grant()
        val notifier = AlignmentNotifier(context, cancel)
        notifier.batteryLow(3)
        val n = shown(AlignmentNotifier.LOW_BATTERY_ID)
        assertEquals("notices", n.channelId)
        assertEquals("Timing paused at 20 % battery", text(n, "android.title"))
        assertEquals(
            "3 songs still wait. Plug the phone in or start again.",
            text(n, "android.text"),
        )
        assertTrue(n.flags and Notification.FLAG_AUTO_CANCEL != 0)
        assertTrue(n.contentIntent != null)
        notifier.batteryLow(1)
        assertEquals(
            "1 song still waits. Plug the phone in or start again.",
            text(shown(AlignmentNotifier.LOW_BATTERY_ID), "android.text"),
        )
    }

    @Test
    fun theLowBatteryNoticeGoesAwayWhenAnAlignmentStartsAgain() {
        grant()
        val notifier = AlignmentNotifier(context, cancel)
        notifier.batteryLow(2)
        notifier.clear()
        assertEquals(1, shadowOf(manager).activeNotifications.size)
        notifier.starting()
        assertEquals(0, shadowOf(manager).activeNotifications.size)
    }

    @Test
    fun withoutThePermissionTheLowBatteryNoticeIsOnlyLogged() {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        AlignmentNotifier(context, cancel).batteryLow(2)
        assertEquals(0, shadowOf(manager).allNotifications.size)
        assertTrue(
            ShadowLog.getLogsForTag("TiggidyPipeline").any {
                it.msg == "2 songs still wait. Plug the phone in or start again."
            },
        )
    }
}
