package ng.tshia.tiggidytaggidy.library

import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkBudgetTest {
    private var clock = 1_000_000L

    @Test
    fun allowsAnotherSongBeforeTheCutoff() {
        val budget = WorkBudget({ clock }, 1_000L)
        assertTrue(budget.mayStartAnotherSong())
        clock += 999L
        assertTrue(budget.mayStartAnotherSong())
    }

    @Test
    fun refusesAtAndAfterTheCutoff() {
        val budget = WorkBudget({ clock }, 1_000L)
        clock += 1_000L
        assertFalse(budget.mayStartAnotherSong())
        clock += 5_000L
        assertFalse(budget.mayStartAnotherSong())
    }

    @Test
    fun countsFromConstruction() {
        clock = 50_000L
        val budget = WorkBudget({ clock }, 1_000L)
        clock += 500L
        assertTrue(budget.mayStartAnotherSong())
    }

    @Test
    fun defaultCutoffIsFiveMinutes() {
        assertEquals(TimeUnit.MINUTES.toMillis(5), WorkBudget.START_CUTOFF_MS)
        val budget = WorkBudget({ clock })
        clock += TimeUnit.MINUTES.toMillis(5) - 1
        assertTrue(budget.mayStartAnotherSong())
        clock += 1
        assertFalse(budget.mayStartAnotherSong())
    }
}
