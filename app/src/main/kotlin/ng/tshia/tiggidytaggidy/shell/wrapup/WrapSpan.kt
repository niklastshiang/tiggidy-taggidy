package ng.tshia.tiggidytaggidy.shell.wrapup

import java.time.LocalDate
import java.time.Month
import java.time.MonthDay

/** The Fête de la Musique, the day of the Wrap-Up. */
internal val WRAP_UP_DAY: MonthDay = MonthDay.of(Month.JUNE, 21)

/** How many days before the day the app begins to speak of it: from 14 June. */
internal const val WRAP_UP_DAYS_BEFORE = 7L

/** How many days after the day the finished Wrap-Up is offered: to 5 July. */
internal const val WRAP_UP_DAYS_OFFERED = 14L

/**
 * What one Wrap-Up covers (SPEC-wrap-up 1): from [from] up to and without its [day]. [finished]:
 * the day has come; before that it is an interim result.
 */
data class WrapSpan(val day: LocalDate, val finished: Boolean) {
    val from: LocalDate
        get() = day.minusYears(1)

    val year: Int
        get() = day.year

    /** Whether the app says anything of it on [today] (SPEC-wrap-up 13). */
    fun announcedOn(today: LocalDate): Boolean = today >= day.minusDays(WRAP_UP_DAYS_BEFORE)
}

/** The Wrap-Up offered on [today]: this year's from its day to 5 July, else the next one so far. */
fun wrapSpanOn(today: LocalDate): WrapSpan {
    val day = WRAP_UP_DAY.atYear(today.year)
    return when {
        today < day -> WrapSpan(day, finished = false)
        today <= day.plusDays(WRAP_UP_DAYS_OFFERED) -> WrapSpan(day, finished = true)
        else -> WrapSpan(day.plusYears(1), finished = false)
    }
}
