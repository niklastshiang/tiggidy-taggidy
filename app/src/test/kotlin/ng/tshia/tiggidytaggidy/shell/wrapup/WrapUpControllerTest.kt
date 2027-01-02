package ng.tshia.tiggidytaggidy.shell.wrapup

import android.content.Context
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Where the Wrap-Up is offered, and what opening it remembers (SPEC-wrap-up 13 to 15). */
@RunWith(RobolectricTestRunner::class)
class WrapUpControllerTest {
    private val prefs =
        RuntimeEnvironment.getApplication()
            .getSharedPreferences("wrap-up-test", Context.MODE_PRIVATE)
    private val store = WrapUpStore(prefs)
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private var today = LocalDate.of(2027, 6, 21)
    private var facts: (WrapSpan) -> WrapFacts = { WrapFixtures.facts }
    private var noticesTaken = 0

    @Before
    fun clean() {
        prefs.edit().clear().commit()
    }

    @After fun end() = scope.cancel()

    private fun controller() =
        WrapUpController(
            scope,
            Dispatchers.Unconfined,
            { facts(it) },
            store,
            { noticesTaken++ },
            { today },
            { ZoneOffset.UTC },
        )

    private fun shown() = controller().apply { reload() }.state.value!!

    @Test
    fun fromTheDayTo5JulyTheCardIsAboveTheSongsAndInTheLog() {
        for (day in listOf(LocalDate.of(2027, 6, 21), LocalDate.of(2027, 7, 5))) {
            today = day
            assertTrue("$day", shown().aboveSongs)
            assertTrue("$day", shown().inLog)
        }
        for (day in listOf(LocalDate.of(2027, 6, 20), LocalDate.of(2027, 7, 6))) {
            today = day
            assertFalse("$day", shown().aboveSongs)
        }
    }

    @Test
    fun moreThanAWeekBeforeTheDayItIsOfferedNowhereHoweverMuchThereIsToTell() {
        for (day in listOf(LocalDate.of(2027, 4, 2), LocalDate.of(2027, 6, 13))) {
            today = day
            assertTrue("$day", shown().wrapUp.worthALook)
            assertFalse("$day", shown().inLog)
            assertFalse("$day", shown().aboveSongs)
        }
    }

    @Test
    fun inTheWeekBeforeItIsInTheLogOnlyAndOpeningItRemembersNothing() {
        today = LocalDate.of(2027, 6, 14)
        val controller = controller()
        controller.opened()
        assertTrue(controller.state.value!!.inLog)
        assertFalse(controller.state.value!!.wrapUp.span.finished)
        assertEquals(0, store.seen)
        assertEquals(0, noticesTaken)
    }

    @Test
    fun openingTheFinishedPagesTakesTheCardAndTheNotificationAway() {
        val controller = controller()
        controller.reload()
        controller.opened()
        assertFalse(controller.state.value!!.aboveSongs)
        assertTrue(controller.state.value!!.inLog)
        assertEquals(2027, store.seen)
        assertEquals(1, noticesTaken)
        assertFalse(shown().aboveSongs)
    }

    @Test
    fun laterIsForThisYearOnlyAndLeavesTheLog() {
        val controller = controller()
        controller.reload()
        controller.later()
        assertFalse(controller.state.value!!.aboveSongs)
        assertFalse(shown().aboveSongs)
        assertTrue(shown().inLog)
        assertEquals(0, noticesTaken)
        store.later = 2026
        assertTrue(shown().aboveSongs)
    }

    @Test
    fun tooLittleIsOfferedNowhere() {
        facts = { WrapFacts(WrapFixtures.songs.take(4)) }
        assertFalse(shown().aboveSongs)
        assertFalse(shown().inLog)
    }

    @Test
    fun whatCannotBeReadLeavesWhatWasShown() {
        val controller = controller()
        facts = { throw IllegalStateException("closed") }
        controller.reload()
        assertNull(controller.state.value)
        facts = { WrapFixtures.facts }
        controller.reload()
        val before = controller.state.value
        facts = { throw IllegalStateException("closed") }
        controller.reload()
        assertEquals(before, controller.state.value)
    }
}
