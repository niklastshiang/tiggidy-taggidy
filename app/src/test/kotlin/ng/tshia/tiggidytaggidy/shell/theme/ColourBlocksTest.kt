package ng.tshia.tiggidytaggidy.shell.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColourBlocksTest {
    @Test
    fun thereAreTwelveBlocksThirtyDegreesApart() {
        assertEquals(12, ColourBlocks.COUNT)
        val hues = (0 until ColourBlocks.COUNT).map(ColourBlocks::hue)
        assertEquals(12, hues.toSet().size)
        for (i in hues.indices) {
            val next = hues[(i + 1) % hues.size]
            assertEquals(30.0, (next - hues[i] + 360.0) % 360.0, 1e-9)
        }
        assertTrue(hues.all { it in 0.0..360.0 })
    }

    @Test
    fun theAppsVioletIsABlockAndTheDefault() {
        assertEquals(285.5, ColourBlocks.hue(ColourBlocks.VIOLET), 1e-9)
        assertEquals(ColourBlocks.VIOLET, ColourBlocks.DEFAULT)
    }

    @Test
    fun theNearestBlockOfAHueIsTheClosestOnTheCircle() {
        assertEquals(ColourBlocks.VIOLET, ColourBlocks.nearest(285.5))
        assertEquals(8, ColourBlocks.nearest(255.0))
        assertEquals(6, ColourBlocks.nearest(195.0))
        assertEquals(4, ColourBlocks.nearest(145.0))
        assertEquals(1, ColourBlocks.nearest(50.0))
        assertEquals(8, ColourBlocks.nearest(250.0))
        // Across the 0/360 seam: 5 degrees is 10.5 from the first block (15.5) and 19.5 from the
        // last (345.5); 0 degrees is nearer to the last.
        assertEquals(0, ColourBlocks.nearest(5.0))
        assertEquals(11, ColourBlocks.nearest(355.0))
        assertEquals(11, ColourBlocks.nearest(0.0))
    }

    @Test
    fun aBlockOutsideTheRangeIsBroughtBackIntoIt() {
        assertEquals(0, ColourBlocks.valid(-3))
        assertEquals(11, ColourBlocks.valid(40))
        assertEquals(5, ColourBlocks.valid(5))
    }
}
