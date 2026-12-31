package ng.tshia.tiggidytaggidy.shell.wrapup

import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Numbers, days and hours in the language of the screen; [dayPattern] is a day without a year. */
internal class WrapWords(
    private val locale: Locale,
    private val hours24: Boolean,
    private val dayPattern: String,
) {
    fun number(n: Int): String = NumberFormat.getIntegerInstance(locale).format(n)

    fun percent(n: Int): String = NumberFormat.getPercentInstance(locale).format(n / 100.0)

    fun hour(hour: Int): String =
        LocalTime.of(hour % HOURS_A_DAY, 0).format(pattern(if (hours24) "H:mm" else "h a"))

    /** The month's name, as it stands inside a sentence. */
    fun month(month: YearMonth): String = month.format(pattern("LLLL"))

    /** The month's name at the start of a sentence. */
    fun monthFirst(month: YearMonth): String =
        month(month).replaceFirstChar { it.titlecase(locale) }

    fun monthAndYear(date: LocalDate): String = date.format(pattern("LLLL yyyy"))

    fun monthLetter(month: YearMonth): String = month.format(pattern("LLLLL")).uppercase(locale)

    fun day(date: LocalDate): String = date.format(pattern(dayPattern))

    fun date(date: LocalDate): String =
        date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))

    private fun pattern(text: String) = DateTimeFormatter.ofPattern(text, locale)
}

/** What stands beside the number in [phrase] ("312 new songs"), for a number drawn on its own. */
internal fun besideTheNumber(phrase: String): String = phrase.replaceFirst(Regex("\\d+"), "").trim()
