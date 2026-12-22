package ng.tshia.tiggidytaggidy.shell.list

import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.barView
import ng.tshia.tiggidytaggidy.shell.settings.CoverSwitches
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The cache key of the bar's views holds both cover switches (SPEC-says-what-it-does 20). */
@RunWith(RobolectricTestRunner::class)
class BarViewsCacheTest {
    private val checked = mutableListOf<Pair<Int, CoverSwitches>>()
    private val views = BarViews { song, items, quality, switches ->
        checked += song.uri.lastPathSegment!!.toInt() to switches
        barView(song, items, quality, switches = switches)
    }
    private val items = SettingsSnapshot().barItems
    private val quality = SettingsSnapshot().coverQuality
    private val songs = listOf(TestRows.complete(1), TestRows.complete(2))
    private val on = CoverSwitches(fill = true, improve = true)

    private fun check(switches: CoverSwitches): List<Pair<Int, CoverSwitches>> {
        checked.clear()
        val result = views.of(songs, items, quality, switches)
        // Whatever was remembered, the answer is that of a fresh check.
        assertEquals(songs.map { it to barView(it, items, quality, switches = switches) }, result)
        return checked.toList()
    }

    @Test
    fun switchChangeRebuilds() {
        assertEquals(2, check(on).size)
        assertEquals("nothing changed", emptyList<Pair<Int, CoverSwitches>>(), check(on))
        val fillOff = CoverSwitches(fill = false, improve = true)
        assertEquals(listOf(1 to fillOff, 2 to fillOff), check(fillOff))
        assertEquals(emptyList<Pair<Int, CoverSwitches>>(), check(fillOff))
        val improveOff = CoverSwitches(fill = true, improve = false)
        assertEquals(listOf(1 to improveOff, 2 to improveOff), check(improveOff))
        assertEquals(listOf(1 to on, 2 to on), check(on))
    }
}
