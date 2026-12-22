package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import ng.tshia.tiggidytaggidy.core.BarItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * SPEC-says-what-it-does 17, 18: the one cover switch becomes two, and nobody gets covers written
 * after the update who had the switch off. The stored states are those of an installation of
 * release 7: a key per bar item, no `cover_improve`.
 */
@RunWith(RobolectricTestRunner::class)
class CoverSwitchesMigrationTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun store() = settingsStore(context)

    /** What release 7 stored: a switch per item, the grouping, the quality, no `cover_improve`. */
    private fun releaseSevenStored(cover: Boolean?, others: Boolean = true) {
        val editor = prefs.edit().clear()
        for (item in BarItem.entries) {
            if (item != BarItem.COVER) editor.putBoolean("bar_${item.name}", others)
        }
        editor.putString("grouping", "DAY").putString("cover_quality", "HUGE")
        if (cover != null) editor.putBoolean("bar_COVER", cover)
        assertTrue(editor.commit())
        assertFalse(prefs.contains("cover_improve"))
    }

    @Test
    fun offBecomesBothOff() {
        releaseSevenStored(cover = false)
        val settings = store()
        assertFalse(settings.coverFill)
        assertFalse(settings.coverImprove)
        assertFalse(BarItem.COVER in settings.barItems)
        assertFalse(settings.coverSwitches.wants(hasCover = true))
        assertFalse(settings.coverSwitches.wants(hasCover = false))
        assertEquals(false, prefs.getBoolean("cover_improve", true))
    }

    @Test
    fun onBecomesBothOn() {
        releaseSevenStored(cover = true)
        val settings = store()
        assertTrue(settings.coverFill)
        assertTrue(settings.coverImprove)
        assertTrue(BarItem.COVER in settings.barItems)
        assertEquals(true, prefs.getBoolean("cover_improve", false))
    }

    @Test
    fun absentBecomesOn() {
        releaseSevenStored(cover = null)
        assertFalse(prefs.contains("bar_COVER"))
        val settings = store()
        assertTrue(settings.coverFill)
        assertTrue(settings.coverImprove)
        assertEquals(true, prefs.getBoolean("cover_improve", false))
    }

    @Test
    fun theMigrationWritesOnlyTheNewKeyAndTheOldValuesStayAsTheyWere() {
        releaseSevenStored(cover = false, others = false)
        val before = prefs.all.toMap()
        store()
        assertEquals(before + ("cover_improve" to false), prefs.all.toMap())
    }

    @Test
    fun runsOnce_ownerChoiceSurvives() {
        releaseSevenStored(cover = true)
        store().coverImprove = false
        val again = store()
        assertTrue("fill is still on", again.coverFill)
        assertFalse("improve stays off after a restart", again.coverImprove)
        again.coverFill = false
        again.coverImprove = true
        val third = store()
        assertFalse(third.coverFill)
        assertTrue("improve is not read from the fill switch again", third.coverImprove)
    }

    @Test
    fun bothStoreInstancesAgree() {
        releaseSevenStored(cover = false)
        val first = store()
        val second = store()
        assertEquals(first.coverSwitches, second.coverSwitches)
        first.coverFill = true
        assertEquals(CoverSwitches(fill = true, improve = false), second.coverSwitches)
        second.coverImprove = true
        assertEquals(CoverSwitches(fill = true, improve = true), first.coverSwitches)
        assertEquals(first.barItems, second.barItems)
    }
}
