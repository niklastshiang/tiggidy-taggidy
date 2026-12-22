package ng.tshia.tiggidytaggidy.shell

import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.shell.settings.CoverQuality
import ng.tshia.tiggidytaggidy.shell.settings.CoverSwitches
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * What the bar item "cover" means for a song with each pair of cover switches (SPEC-says-what-it-
 * does 20): the table of the rule, written out here, over the real core's `checkBar`.
 */
@RunWith(RobolectricTestRunner::class)
class BarViewCoverTest {
    private val everything = BarItem.entries.toSet()
    private val none = TestRows.complete(1).copy(cover = null)
    private val small = TestRows.complete(2).copy(cover = CoverInfo(300u, 300u, "image/jpeg"))
    private val good = TestRows.complete(3)

    private fun view(
        song: ng.tshia.tiggidytaggidy.shell.index.IndexedSong,
        pair: CoverSwitches,
        items: List<BarItem> =
            if (pair.fill || pair.improve) BarItem.entries else BarItem.entries - BarItem.COVER,
    ) = barView(song, items, CoverQuality.NICE, everything, switches = pair)

    @Test
    fun fourCombinationsByTwoSongs() {
        // fill, improve, song -> the state of the item "cover"; null: no mark at all.
        val missing = MarkState.MISSING_FILLABLE
        val met = MarkState.MET
        val table =
            listOf(
                Triple(CoverSwitches(true, true), none, missing),
                Triple(CoverSwitches(true, true), small, missing),
                Triple(CoverSwitches(true, true), good, met),
                // Improve off: any cover meets the item, size and shape are not asked.
                Triple(CoverSwitches(true, false), none, missing),
                Triple(CoverSwitches(true, false), small, met),
                Triple(CoverSwitches(true, false), good, met),
                // Fill off: a song without a cover is not asked for the item.
                Triple(CoverSwitches(false, true), none, null),
                Triple(CoverSwitches(false, true), small, missing),
                Triple(CoverSwitches(false, true), good, met),
                // Both off: the item is not on the bar.
                Triple(CoverSwitches(false, false), none, null),
                Triple(CoverSwitches(false, false), small, null),
                Triple(CoverSwitches(false, false), good, null),
            )
        for ((pair, song, expected) in table) {
            val view = view(song, pair)
            val label = "$pair / cover ${song.cover}"
            assertEquals(label, expected, view.stateOf(BarItem.COVER))
            // The other items are complete in these rows, so the bar is met when the cover is, or
            // when it is not asked.
            assertEquals(label, expected != missing, view.meets)
            assertEquals(
                label,
                if (expected == missing) listOf(BarItem.COVER) else emptyList(),
                view.gaps,
            )
            // The marks keep the bar's order, whatever is left out or put in.
            assertEquals(
                label,
                BarItem.entries.filter { it != BarItem.COVER || expected != null },
                view.marks.map { it.item },
            )
        }
    }
}
