package ng.tshia.tiggidytaggidy.shell.list

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.IsoFields
import ng.tshia.tiggidytaggidy.shell.settings.Grouping

/** What a group of new or existing songs is called; the screen turns it into words. */
sealed interface GroupLabel {
    /** The calendar week of today. */
    data object ThisWeek : GroupLabel

    /** The calendar week before today's. */
    data object LastWeek : GroupLabel

    /** ISO calendar week [week] of ISO week-year [year] ("Week 47 · 2026"). */
    data class Week(val week: Int, val year: Int) : GroupLabel

    /** Today. */
    data object Today : GroupLabel

    /** Yesterday. */
    data object Yesterday : GroupLabel

    /** Another day. */
    data class Day(val date: LocalDate) : GroupLabel

    /** A calendar month ("December 2026"). */
    data class Month(val month: YearMonth) : GroupLabel
}

/** Whether this is the group [today] falls into, whatever the grouping. */
fun GroupLabel.isCurrent(today: LocalDate): Boolean =
    when (this) {
        GroupLabel.ThisWeek,
        GroupLabel.Today -> true
        is GroupLabel.Month -> month == YearMonth.from(today)
        else -> false
    }

/**
 * The group of a song added on [date] when [today] is today: ISO weeks (Monday first, the week-year
 * of the week's Thursday, so 2026-12-28 to 2027-01-03 is week 53 of 2026), days or months.
 */
fun groupLabel(grouping: Grouping, date: LocalDate, today: LocalDate): GroupLabel =
    when (grouping) {
        Grouping.WEEK -> {
            val week = isoWeek(date)
            when (week) {
                isoWeek(today) -> GroupLabel.ThisWeek
                isoWeek(today.minusWeeks(1)) -> GroupLabel.LastWeek
                else -> GroupLabel.Week(week.first, week.second)
            }
        }
        Grouping.DAY ->
            when (date) {
                today -> GroupLabel.Today
                today.minusDays(1) -> GroupLabel.Yesterday
                else -> GroupLabel.Day(date)
            }
        Grouping.MONTH -> GroupLabel.Month(YearMonth.from(date))
    }

/** The ISO week number and week-year of [date]. */
private fun isoWeek(date: LocalDate): Pair<Int, Int> =
    date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) to date.get(IsoFields.WEEK_BASED_YEAR)
