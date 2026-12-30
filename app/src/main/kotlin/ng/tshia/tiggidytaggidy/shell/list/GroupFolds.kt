package ng.tshia.tiggidytaggidy.shell.list

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import ng.tshia.tiggidytaggidy.shell.settings.Grouping

/**
 * One week, day or month of the new or the [existing] songs, named by its first day. Unlike a
 * [GroupLabel] it stays the same when "this week" becomes "last week".
 */
data class GroupId(val existing: Boolean, val grouping: Grouping, val start: LocalDate)

/** The group a song added on [date] belongs to. */
fun groupId(existing: Boolean, grouping: Grouping, date: LocalDate): GroupId =
    GroupId(
        existing,
        grouping,
        when (grouping) {
            Grouping.WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            Grouping.DAY -> date
            Grouping.MONTH -> date.withDayOfMonth(1)
        },
    )

/**
 * Which complete groups are folded to their header (SPEC-long-list 6 to 8). Groups fold only in a
 * build for a list that just came to the front, never under the owner's eyes; a folded group that
 * is no longer complete opens with the next build. What the owner opened stays open. Nothing is
 * stored: one instance lives as long as the process.
 */
class GroupFolds {
    private var folded = emptySet<GroupId>()
    private var opened = emptySet<GroupId>()

    /**
     * The folded groups for a build in which the groups [complete] can be folded; [cameToFront]
     * says that the list just came to the front.
     */
    @Synchronized
    fun next(complete: Set<GroupId>, cameToFront: Boolean): Set<GroupId> {
        folded = folded intersect complete
        if (cameToFront) folded = folded + (complete - opened)
        return folded
    }

    /** The folded groups as they are now, the owner's last tap included. */
    @Synchronized fun now(): Set<GroupId> = folded

    /** The owner tapped the header of the complete group [id]. */
    @Synchronized
    fun toggle(id: GroupId) {
        if (id in folded) {
            folded = folded - id
            opened = opened + id
        } else {
            folded = folded + id
            opened = opened - id
        }
    }
}
