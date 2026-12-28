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

/** The store's two cover switches and their one combining rule (SPEC-says-what-it-does 17, 20). */
@RunWith(RobolectricTestRunner::class)
class CoverSwitchesStoreTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun store() = settingsStore(context)

    @Test
    fun wantsFollowsFillForASongWithoutACoverAndImproveForOneWithACover() {
        for (fill in listOf(true, false)) {
            for (improve in listOf(true, false)) {
                val switches = CoverSwitches(fill, improve)
                assertEquals(fill, switches.wants(hasCover = false))
                assertEquals(improve, switches.wants(hasCover = true))
                assertEquals(fill || improve, switches.any)
            }
        }
    }

    @Test
    fun theCoverIsOnTheBarWhenEitherSwitchIsOn() {
        val settings = store()
        for ((fill, improve) in listOf(true to true, true to false, false to true)) {
            settings.coverFill = fill
            settings.coverImprove = improve
            assertTrue("fill=$fill improve=$improve", settings.isOnBar(BarItem.COVER))
            assertTrue(BarItem.COVER in settings.barItems)
        }
        settings.coverFill = false
        settings.coverImprove = false
        assertFalse(settings.isOnBar(BarItem.COVER))
        assertEquals(BarItem.entries.filter { it.onAtFirst } - BarItem.COVER, settings.barItems)
    }

    @Test
    fun theItemSwitchOfTheCoverSetsBothSwitches() {
        val settings = store()
        settings.setOnBar(BarItem.COVER, false)
        assertEquals(CoverSwitches(fill = false, improve = false), settings.coverSwitches)
        settings.setOnBar(BarItem.COVER, true)
        assertEquals(CoverSwitches(fill = true, improve = true), settings.coverSwitches)
    }

    @Test
    fun setBarWritesTheItemsAndTheImproveSwitchAndReadsBackThroughEveryReader() {
        val settings = store()
        val items = BarItem.entries.toSet() - BarItem.MOOD - BarItem.COVER
        settings.setBar(items, coverImprove = true)
        assertEquals(CoverSwitches(fill = false, improve = true), settings.coverSwitches)
        assertEquals(BarItem.entries - BarItem.MOOD, settings.barItems)
        assertFalse(settings.isOnBar(BarItem.MOOD))
        assertTrue(settings.isOnBar(BarItem.COVER))
        settings.setBar(BarItem.entries.toSet(), coverImprove = false)
        assertEquals(CoverSwitches(fill = true, improve = false), store().coverSwitches)
        assertEquals(BarItem.entries, store().barItems)
        assertEquals(BarItem.entries, store().snapshot().barItems)
    }
}
