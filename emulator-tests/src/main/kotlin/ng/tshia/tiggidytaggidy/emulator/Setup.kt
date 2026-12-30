package ng.tshia.tiggidytaggidy.emulator

import android.os.SystemClock
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import java.util.regex.Pattern

/**
 * Walks through the first setup: begins without a backup, allows what Android asks in a dialog,
 * answers the questions with what is preselected and skips the downloads. Ends when the app reads
 * the songs or lists them.
 */
class Setup(private val app: App) {
    private val dialogs =
        listOf("setup_music_action", "setup_location_action", "setup_notifications_action")
    private val allow =
        By.res(
            Pattern.compile(
                "com\\.android\\.permissioncontroller:id/permission_allow_(all_)?button",
            ),
        )

    fun walk() {
        val end = SystemClock.elapsedRealtime() + LIMIT
        while (!app.sees(app.shown("scan_title")) && !app.sees(app.shown("list_title"))) {
            check(SystemClock.elapsedRealtime() < end) { "the setup did not end in $LIMIT ms" }
            val button =
                listOf(allow, app.shown("backup_welcome_without"), app.shown("setup_continue"))
                    .plus(dialogs.map { app.shown(it) })
                    .plus(app.shown("setup_skip"))
                    .firstOrNull { app.sees(it) }
            if (button != null) {
                app.tell("setup: tap on $button")
                try {
                    app.device.findObject(button)?.click()
                } catch (_: StaleObjectException) {
                    // The screen was drawn anew between the look and the tap: look again.
                    app.tell("setup: the button was gone before the tap")
                }
            }
            // The next step or the dialog needs a moment to come; a second tap on the old one would
            // answer the next question unread.
            SystemClock.sleep(700)
        }
    }

    private companion object {
        const val LIMIT = 90_000L
    }
}
