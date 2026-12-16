package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The number of a run (SPEC-undo 5) for a run that keeps its own ("Accept all", SPEC-suggestions
 * 10): a step carries the number it is given, a number reserved for a run is not taken by the next
 * run of the job, and the last run is the highest a step ever carried, not the latest step's.
 */
@RunWith(RobolectricTestRunner::class)
class UndoRunTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val steps = UndoSteps(db)
    private val a = Uri.parse("content://media/external/audio/media/1")
    private val b = Uri.parse("content://media/external/audio/media/2")

    @After fun tearDown() = db.close()

    @Test
    fun aStepCarriesTheRunItWasGivenNotTheOneTheCounterStandsAt() {
        steps.nextRun()
        steps.add(a, null, null, run = 5)
        steps.add(b, null, null)
        assertEquals(listOf(5L, 1L), steps.all().map { it.run })
    }

    @Test
    fun theLastRunIsTheHighestRunAStepEverCarriedAlsoWhenALowerOneWritesAfterIt() {
        steps.add(a, null, null, run = 7)
        steps.add(b, null, null, run = 3)
        assertEquals(7L, steps.counter(UndoSteps.LAST_RUN))
        assertEquals(listOf(a), steps.ofLastRun().map { it.uri })
    }

    @Test
    fun aReservedRunIsNotTakenByTheNextRunOfTheJobAndTheJobKeepsItsOwn() {
        steps.nextRun()
        val reserved = steps.reserveRun()
        assertEquals(2L, reserved)
        // The job that is at work goes on writing with the number it has.
        assertEquals(1L, steps.counter(UndoSteps.RUN))
        steps.add(a, null, null)
        assertEquals(1L, steps.all().single().run)
        // The next run of the job begins after the reserved one, never at it.
        steps.nextRun()
        assertEquals(3L, steps.counter(UndoSteps.RUN))
        assertEquals(4L, steps.reserveRun())
    }

    @Test
    fun twoReservationsAreTwoNumbers() {
        val first = steps.reserveRun()
        val second = steps.reserveRun()
        assertTrue(second > first)
    }

    @Test
    fun theRunOfTheLastStepsIsTheOneAfterWhichNothingLowerCanTakeItsPlace() {
        val reserved = steps.reserveRun()
        steps.add(a, null, null, run = reserved)
        // A job that was at work before the run began writes another song meanwhile.
        steps.add(b, null, null)
        assertEquals(reserved, steps.counter(UndoSteps.LAST_RUN))
        assertEquals(listOf(a), steps.ofLastRun().map { it.uri })
    }

    @Test
    fun aSongWithAStepOfARunIsToldSo() {
        steps.add(a, null, null, run = 4)
        steps.add(b, null, null, run = 3)
        assertTrue(steps.hasStepOfRun(a, 4))
        assertFalse(steps.hasStepOfRun(a, 3))
        assertFalse(steps.hasStepOfRun(b, 4))
        assertTrue(steps.hasStepOfRun(b, 3))
    }
}
