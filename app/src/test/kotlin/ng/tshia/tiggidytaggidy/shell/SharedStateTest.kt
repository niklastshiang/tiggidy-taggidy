package ng.tshia.tiggidytaggidy.shell

import java.time.LocalDate
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.SongFacts
import ng.tshia.tiggidytaggidy.core.Step
import ng.tshia.tiggidytaggidy.core.nextStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SharedStateTest {
    private val lastDay = 20_000L

    @Test
    fun memoryAndQueueGiveTheLyricsLine() {
        assertEquals(LyricsLine.WaitingForAlignment, lyricsLine(Memory.Waiting("x"), false))
        assertEquals(LyricsLine.Failed, lyricsLine(Memory.Failed, true))
        assertEquals(LyricsLine.Queued, lyricsLine(Memory.New, true))
        assertNull(lyricsLine(Memory.New, false))
        assertEquals(
            LyricsLine.NothingFound(LocalDate.ofEpochDay(lastDay + 7)),
            lyricsLine(Memory.NoLyrics(1u, lastDay), false),
        )
    }

    @Test
    fun askedAgainAfterSevenThenThirtyDaysThenNever() {
        assertEquals(LocalDate.ofEpochDay(lastDay), askAgainOn(0u, lastDay))
        assertEquals(LocalDate.ofEpochDay(lastDay + 7), askAgainOn(1u, lastDay))
        assertEquals(LocalDate.ofEpochDay(lastDay + 30), askAgainOn(2u, lastDay))
        assertNull(askAgainOn(3u, lastDay))
        assertNull(askAgainOn(9u, lastDay))
    }

    private fun step(misses: UInt, today: Long) =
        nextStep(SongFacts(false, null, true, null, Memory.NoLyrics(misses, lastDay), today))

    @Test
    fun theDatesAgreeWithTheCoresOwnRule() {
        for (misses in 1u..2u) {
            val on = askAgainOn(misses, lastDay)!!.toEpochDay()
            assertTrue(step(misses, on - 1) is Step.Skip)
            assertEquals(Step.Lookup, step(misses, on))
        }
        assertTrue(step(3u, lastDay + 10_000) is Step.Skip)
    }
}
