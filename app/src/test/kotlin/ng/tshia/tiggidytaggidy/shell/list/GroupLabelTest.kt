package ng.tshia.tiggidytaggidy.shell.list

import java.time.LocalDate
import java.time.YearMonth
import ng.tshia.tiggidytaggidy.shell.settings.Grouping
import org.junit.Assert.assertEquals
import org.junit.Test

class GroupLabelTest {
    private val today = LocalDate.of(2026, 12, 2) // a Wednesday, ISO week 49

    private fun week(date: String) = groupLabel(Grouping.WEEK, LocalDate.parse(date), today)

    @Test
    fun thisWeekRunsFromMondayToSunday() {
        assertEquals(GroupLabel.ThisWeek, week("2026-11-30"))
        assertEquals(GroupLabel.ThisWeek, week("2026-12-02"))
        assertEquals(GroupLabel.ThisWeek, week("2026-12-06"))
    }

    @Test
    fun lastWeekAndOlderWeeks() {
        assertEquals(GroupLabel.LastWeek, week("2026-11-29"))
        assertEquals(GroupLabel.LastWeek, week("2026-11-23"))
        assertEquals(GroupLabel.Week(47, 2026), week("2026-11-22"))
        assertEquals(GroupLabel.Week(47, 2026), week("2026-11-16"))
    }

    @Test
    fun aYearEndWeekBelongsToTheWeekYearOfItsThursday() {
        val later = LocalDate.of(2027, 2, 1)
        for (date in listOf("2026-12-28", "2027-01-01", "2027-01-03")) {
            assertEquals(
                GroupLabel.Week(53, 2026),
                groupLabel(Grouping.WEEK, LocalDate.parse(date), later),
            )
        }
        assertEquals(
            GroupLabel.Week(1, 2027),
            groupLabel(Grouping.WEEK, LocalDate.parse("2027-01-04"), later),
        )
    }

    @Test
    fun lastWeekAcrossTheYearEnd() {
        val monday = LocalDate.of(2027, 1, 4)
        assertEquals(
            GroupLabel.LastWeek,
            groupLabel(Grouping.WEEK, LocalDate.of(2026, 12, 31), monday),
        )
    }

    @Test
    fun days() {
        assertEquals(GroupLabel.Today, groupLabel(Grouping.DAY, today, today))
        assertEquals(GroupLabel.Yesterday, groupLabel(Grouping.DAY, today.minusDays(1), today))
        val other = today.minusDays(2)
        assertEquals(GroupLabel.Day(other), groupLabel(Grouping.DAY, other, today))
    }

    @Test
    fun months() {
        assertEquals(
            GroupLabel.Month(YearMonth.of(2026, 12)),
            groupLabel(Grouping.MONTH, LocalDate.of(2026, 12, 31), today),
        )
        assertEquals(
            GroupLabel.Month(YearMonth.of(2026, 11)),
            groupLabel(Grouping.MONTH, LocalDate.of(2026, 11, 1), today),
        )
    }
}
