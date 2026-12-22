package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import ng.tshia.tiggidytaggidy.core.BarItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The snapshot carries both cover switches, so no screen reads preferences itself (rule 25). */
@RunWith(RobolectricTestRunner::class)
class SettingsSnapshotTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun carriesBothSwitches() {
        assertEquals(true, SettingsSnapshot().coverFill)
        assertEquals(true, SettingsSnapshot().coverImprove)
        val settings = settingsStore(context)
        assertEquals(SettingsSnapshot().coverFill, settings.snapshot().coverFill)
        settings.coverFill = false
        settings.coverImprove = true
        settings.snapshot().let {
            assertEquals(false, it.coverFill)
            assertEquals(true, it.coverImprove)
            assertTrue("improve alone keeps the cover on the bar", BarItem.COVER in it.barItems)
        }
        settings.coverFill = true
        settings.coverImprove = false
        settings.snapshot().let {
            assertEquals(true, it.coverFill)
            assertEquals(false, it.coverImprove)
            assertTrue(BarItem.COVER in it.barItems)
        }
    }
}
