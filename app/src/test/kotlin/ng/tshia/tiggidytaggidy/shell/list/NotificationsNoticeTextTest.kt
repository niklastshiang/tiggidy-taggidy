package ng.tshia.tiggidytaggidy.shell.list

import ng.tshia.tiggidytaggidy.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The notice for the missing notification permission says what is true since F4 (SPEC-status F4,
 * owner, 2026-12-18): the app works without notifications and only cannot tell what it is doing.
 */
@RunWith(RobolectricTestRunner::class)
class NotificationsNoticeTextTest {
    private val resources = RuntimeEnvironment.getApplication().resources

    @Test
    @Config(qualifiers = "en")
    fun theEnglishNoticeSaysTheAppWorksWithoutThem() {
        assertEquals(
            "The app works without them, but it cannot tell you what it is doing.",
            resources.getString(R.string.notice_notifications_text),
        )
    }

    @Test
    @Config(qualifiers = "de")
    fun theGermanNoticeSaysTheAppWorksWithoutThem() {
        assertEquals(
            "Die App arbeitet auch ohne sie, kann dir aber nicht sagen, was sie gerade tut.",
            resources.getString(R.string.notice_notifications_text),
        )
    }
}
