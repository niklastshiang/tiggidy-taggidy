package ng.tshia.tiggidytaggidy.pipeline

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLog

private class RecordingBatteryNotice : BatteryNotice {
    val calls = mutableListOf<String>()

    override fun show(waiting: Int) {
        calls += "show $waiting"
    }

    override fun clear() {
        calls += "clear"
    }
}

@RunWith(RobolectricTestRunner::class)
class BatteryTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun posted() = shadowOf(manager).allNotifications

    private fun text(n: Notification, key: String) = n.extras.getCharSequence(key).toString()

    @Test
    fun theCheckShowsTheNoticeOnlyWhenSongsWaitWithoutTheSetting() {
        // (songs waiting, exempt, the notice's call, may the service start)
        val table =
            listOf(
                listOf(0, false, "clear", false),
                listOf(0, true, "clear", false),
                listOf(3, false, "show 3", false),
                listOf(3, true, "clear", true),
            )
        for ((waiting, exempt, call, allowed) in table) {
            val notice = RecordingBatteryNotice()
            val check = BatteryCheck({ waiting as Int }, { exempt as Boolean }, notice)
            assertEquals("$waiting $exempt", allowed, check.update())
            assertEquals("$waiting $exempt", listOf(call), notice.calls)
        }
    }

    @Test
    fun theExemptionIsReadFromThePowerManager() {
        val power = shadowOf(context.getSystemService(PowerManager::class.java))
        power.setIgnoringBatteryOptimizations(context.packageName, false)
        assertFalse(readBatteryExempt(context))
        power.setIgnoringBatteryOptimizations(context.packageName, true)
        assertTrue(readBatteryExempt(context))
    }

    @Test
    fun theNoticeNamesTheSettingAndOpensTheAppsSettingsPage() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        BatteryNotifier(context).show(4)
        val notification = posted().single()
        assertEquals("notices", notification.channelId)
        assertEquals("Battery setting needed to align 4 songs", text(notification, "android.title"))
        assertEquals(
            "Settings → Apps → Tiggidy-Taggidy → Battery: Unrestricted",
            text(notification, "android.text"),
        )
        assertTrue(notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        assertEquals(3, shadowOf(manager).activeNotifications.single().id)
        val intent = shadowOf(notification.contentIntent).savedIntent
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
        assertEquals("package:${context.packageName}", intent.dataString)
    }

    @Test
    fun oneWaitingSongIsNamedInTheSingular() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        BatteryNotifier(context).show(1)
        assertEquals(
            "Battery setting needed to align 1 song",
            text(posted().single(), "android.title"),
        )
    }

    @Test
    fun clearRemovesTheNotice() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifier = BatteryNotifier(context)
        notifier.show(2)
        notifier.clear()
        assertEquals(0, shadowOf(manager).activeNotifications.size)
    }

    @Test
    fun withoutTheNotificationPermissionTheNoticeIsOnlyLogged() {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        BatteryNotifier(context).show(2)
        assertEquals(0, posted().size)
        assertTrue(
            ShadowLog.getLogsForTag("TiggidyPipeline").any {
                it.msg == "Battery setting needed to align 2 songs"
            },
        )
    }
}
