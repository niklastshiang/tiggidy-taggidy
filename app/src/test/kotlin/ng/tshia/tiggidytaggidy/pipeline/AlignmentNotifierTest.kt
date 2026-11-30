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

    private fun text(n: Notification, key: String) = n.extras.getCharSequence(key)?.toString()

    @Test
    fun theServiceNotificationNamesTheSongAndCanBeCancelled() {
        grant()
        val notifier = AlignmentNotifier(context, cancel)
        notifier.aligning("Bohemian Rhapsody", 2, 3)
        val n = shown(AlignmentNotifier.ID)
        assertEquals("alignment", n.channelId)
        assertEquals("Aligning lyrics: Bohemian Rhapsody (2 of 3)", text(n, "android.title"))
        assertTrue(n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals("Cancel", n.actions.single().title.toString())
        assertEquals(cancel, n.actions.single().actionIntent)
        assertEquals(
            NotificationManager.IMPORTANCE_LOW,
            manager.getNotificationChannel("alignment").importance,
        )
    }

    @Test
    fun progressKeepsTheTitleAndFillsTheBar() {
        grant()
        val notifier = AlignmentNotifier(context, cancel)
        notifier.aligning("Song", 1, 1)
        notifier.progress(3, 12)
        val n = shown(AlignmentNotifier.ID)
        assertEquals("Aligning lyrics: Song (1 of 1)", text(n, "android.title"))
        assertEquals(12, n.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertEquals(3, n.extras.getInt(Notification.EXTRA_PROGRESS))
    }

    @Test
    fun theStartingNotificationNeedsNoPermission() {
        val n = AlignmentNotifier(context, cancel).starting()
        assertEquals("Aligning lyrics", text(n, "android.title"))
        assertEquals(true, n.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
    }

    @Test
    fun aModelProblemIsASeparateNoticeThatStaysAfterClear() {
        grant()
        val notifier = AlignmentNotifier(context, cancel)
        notifier.aligning("Song", 1, 1)
        notifier.modelProblem("mms.onnx missing")
        notifier.clear()
        val n = shadowOf(manager).activeNotifications.single().notification
        assertEquals("notices", n.channelId)
        assertEquals("Alignment stopped", text(n, "android.title"))
        assertEquals(
            "The lyrics models are missing or broken: mms.onnx missing",
            text(n, "android.text"),
        )
    }

    @Test
    fun withoutThePermissionNothingIsPostedAndTheModelProblemIsLogged() {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifier = AlignmentNotifier(context, cancel)
        notifier.aligning("Song", 1, 1)
        notifier.progress(1, 2)
        notifier.modelProblem("broken")
        assertEquals(0, shadowOf(manager).allNotifications.size)
        assertTrue(
            ShadowLog.getLogsForTag("TiggidyPipeline").any {
                it.msg == "The lyrics models are missing or broken: broken"
            },
        )
    }
}
