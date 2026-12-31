package ng.tshia.tiggidytaggidy.shell.wrapup

import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/** Numbers, days and hours in the words of a language. */
class WrapUpWordsTest {
    private val german = WrapWords(Locale.GERMANY, hours24 = true, dayPattern = "d. MMMM")
    private val english = WrapWords(Locale.US, hours24 = false, dayPattern = "MMMM d")
    private val day = LocalDate.of(2027, 6, 21)

    @Test
    fun numbersHaveTheSignsOfTheLanguage() {
        assertEquals("1.364", german.number(1364))
        assertEquals("1,364", english.number(1364))
        assertEquals("42%", english.percent(42))
    }

    @Test
    fun hoursFollowThePhonesClockAndGoRoundAtMidnight() {
        assertEquals("21:00", german.hour(21))
        assertEquals("3:00", german.hour(27))
        assertEquals("9 PM", english.hour(21))
    }

    @Test
    fun daysAndMonths() {
        assertEquals("21. Juni", german.day(day))
        assertEquals("June 21", english.day(day))
        assertEquals("Juni 2027", german.monthAndYear(day))
        assertEquals("März", german.month(YearMonth.of(2027, 3)))
        assertEquals("M", german.monthLetter(YearMonth.of(2027, 3)))
        val french = WrapWords(Locale.FRANCE, hours24 = true, dayPattern = "d MMMM")
        assertEquals("mars", french.month(YearMonth.of(2027, 3)))
        assertEquals("Mars", french.monthFirst(YearMonth.of(2027, 3)))
    }

    @Test
    fun theWordsBesideANumberStandWithoutIt() {
        assertEquals("neue Songs", besideTheNumber("312 neue Songs"))
        assertEquals("on yıl", besideTheNumber("on yıl 7"))
    }
}
