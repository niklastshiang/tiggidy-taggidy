package ng.tshia.tiggidytaggidy.shell.wrapup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The time of the pages (SPEC-wrap-up 10). */
class WrapUpClockTest {
    private fun StoryClock.run(ms: Long) = repeat((ms / 20).toInt()) { tick(20) }

    @Test
    fun aPageIsOverAfterEightSecondsAndTheNextOneBeginsAnew() {
        val clock = StoryClock(moves = true)
        clock.run(7_980)
        assertFalse(clock.over)
        clock.run(20)
        assertTrue(clock.over)
        assertEquals(1f, clock.share, 0f)
        clock.turned()
        assertFalse(clock.over)
        assertEquals(0f, clock.share, 0f)
    }

    /** SPEC-did-you-know 9. */
    @Test
    fun aPageWithMoreToReadStaysLonger() {
        val clock = StoryClock(moves = true)
        clock.stays = StoryClock.FACT_PAGE_MS
        clock.run(11_980)
        assertFalse(clock.over)
        assertTrue(clock.share < 1f)
        clock.run(20)
        assertTrue(clock.over)
        assertEquals(1f, clock.share, 0f)
    }

    @Test
    fun aLongGapIsNotMadeUpFor() {
        val clock = StoryClock(moves = true)
        clock.tick(60_000)
        assertFalse(clock.over)
        assertTrue(clock.onPage <= 100)
    }

    @Test
    fun aNumberIsCountedUpToItselfAndNotBeyond() {
        val clock = StoryClock(moves = true)
        assertEquals(0, clock.count(312))
        var before = 0
        repeat(100) {
            clock.tick(20)
            val now = clock.count(312)
            assertTrue("$now after $before", now in before..312)
            before = now
        }
        assertEquals(312, before)
    }

    @Test
    fun withoutMovementEverythingIsAtItsEnd() {
        val clock = StoryClock(moves = false)
        assertEquals(312, clock.count(312))
        assertEquals(1f, clock.entered(5), 0.0001f)
        assertEquals(0.5f, clock.sway(9_000, 400), 0f)
        assertEquals(0f, clock.round(6_000), 0f)
    }

    @Test
    fun whatComesInGoesALittleTooFarAndRests() {
        val way = (0..100).map { overshoot(it / 100f) }
        assertEquals(0f, way.first(), 0.0001f)
        assertEquals(1f, way.last(), 0.0001f)
        assertTrue(way.max() in 1.01f..1.2f)
    }

    @Test
    fun aRoundOneBehindAnotherIsNeverNegative() {
        val clock = StoryClock(moves = true)
        assertTrue(clock.round(1_000, later = 5_300) in 0f..1f)
    }
}
