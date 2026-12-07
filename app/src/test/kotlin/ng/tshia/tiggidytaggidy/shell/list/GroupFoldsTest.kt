package ng.tshia.tiggidytaggidy.shell.list

import java.time.LocalDate
import ng.tshia.tiggidytaggidy.shell.settings.Grouping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** When a complete group is folded (SPEC-long-list 6 to 8). */
class GroupFoldsTest {
    private val folds = GroupFolds()

    private fun week(day: String) = groupId(false, Grouping.WEEK, LocalDate.parse(day))

    private val a = week("2026-11-18")
    private val b = week("2026-11-25")

    @Test
    fun completeGroupsFoldWhenTheListComesToTheFront() {
        assertEquals(setOf(a, b), folds.next(setOf(a, b), cameToFront = true))
        assertEquals(setOf(a, b), folds.next(setOf(a, b), cameToFront = false))
    }

    @Test
    fun aGroupThatBecomesCompleteStaysOpenUntilTheListComesToTheFrontAgain() {
        assertEquals(setOf(a), folds.next(setOf(a), cameToFront = true))
        assertEquals(setOf(a), folds.next(setOf(a, b), cameToFront = false))
        assertEquals(setOf(a), folds.next(setOf(a, b), cameToFront = false))
        assertEquals(setOf(a, b), folds.next(setOf(a, b), cameToFront = true))
    }

    @Test
    fun aFoldedGroupThatMissesSomethingOpensAndDoesNotFoldByItselfAgain() {
        assertEquals(setOf(a), folds.next(setOf(a), cameToFront = true))
        assertEquals(emptySet<GroupId>(), folds.next(emptySet(), cameToFront = false))
        assertEquals(emptySet<GroupId>(), folds.next(setOf(a), cameToFront = false))
        assertEquals(setOf(a), folds.next(setOf(a), cameToFront = true))
    }

    @Test
    fun whatTheOwnerOpenedStaysOpenAndWhatTheyFoldedFolded() {
        folds.next(setOf(a, b), cameToFront = true)
        folds.toggle(a)
        assertEquals(setOf(b), folds.next(setOf(a, b), cameToFront = false))
        assertEquals(setOf(b), folds.next(setOf(a, b), cameToFront = true))
        folds.toggle(a)
        assertEquals(setOf(a, b), folds.next(setOf(a, b), cameToFront = false))
        // Folded by hand, so it is no longer one the owner opened.
        folds.next(emptySet(), cameToFront = false)
        assertEquals(setOf(a), folds.next(setOf(a), cameToFront = true))
    }

    @Test
    fun aGroupIsNamedByItsFirstDay() {
        assertEquals(LocalDate.of(2026, 11, 16), a.start)
        assertEquals(a, week("2026-11-16"))
        assertEquals(a, week("2026-11-22"))
        assertEquals(b, week("2026-11-23"))
        // A week across the year's end is one.
        assertEquals(week("2026-12-31"), week("2027-01-01"))
        val day = LocalDate.of(2026, 11, 18)
        assertEquals(day, groupId(false, Grouping.DAY, day).start)
        assertEquals(LocalDate.of(2026, 11, 1), groupId(false, Grouping.MONTH, day).start)
    }

    @Test
    fun newAndExistingSongsOfOneWeekAreTwoGroups() {
        val day = LocalDate.of(2026, 11, 18)
        assertNotEquals(groupId(false, Grouping.WEEK, day), groupId(true, Grouping.WEEK, day))
        // The first of a month that is also a Monday's week and a day.
        assertNotEquals(groupId(false, Grouping.DAY, day), groupId(false, Grouping.WEEK, day))
    }
}
