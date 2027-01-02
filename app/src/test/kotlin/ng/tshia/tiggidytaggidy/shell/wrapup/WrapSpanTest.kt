package ng.tshia.tiggidytaggidy.shell.wrapup

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which Wrap-Up a day offers (SPEC-wrap-up 1). */
class WrapSpanTest {
    private fun on(text: String) = wrapSpanOn(LocalDate.parse(text))

    private fun span(day: String, finished: Boolean) = WrapSpan(LocalDate.parse(day), finished)

    @Test
    fun theDayDecidesWhichOneIsOfferedAndWhetherItIsFinished() {
        assertEquals(span("2027-06-21", false), on("2026-12-31"))
        assertEquals(span("2027-06-21", false), on("2027-06-20"))
        assertEquals(span("2027-06-21", true), on("2027-06-21"))
        assertEquals(span("2027-06-21", true), on("2027-07-05"))
        assertEquals(span("2028-06-21", false), on("2027-07-06"))
    }

    @Test
    fun nothingIsSaidOfItMoreThanAWeekBeforeItsDay() {
        val said = { text: String -> on(text).announcedOn(LocalDate.parse(text)) }
        for (day in listOf("2027-07-06", "2026-12-31", "2027-04-02", "2027-06-13")) {
            assertFalse(day, said(day))
        }
        for (day in listOf("2027-06-14", "2027-06-20", "2027-06-21", "2027-07-05")) {
            assertTrue(day, said(day))
        }
    }

    @Test
    fun itCoversTheYearBeforeItsDay() {
        assertEquals(LocalDate.parse("2026-06-21"), on("2027-06-21").from)
        assertEquals(2027, on("2027-01-01").year)
    }
}
