package ng.tshia.tiggidytaggidy.shell.list

import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.MarkState

/** What a row says first, and may cut with an ellipsis (SPEC-standings 26). */
internal sealed interface RowLead {
    /** The manual mode: the number of suggestions the song's card has lines for. */
    data class Suggestions(val count: Int) : RowLead

    data class Lyrics(val line: LyricsLine) : RowLead

    /** Said by the mark alone; only a tail has words then (SPEC-song-status 1). */
    data object Meets : RowLead

    /** Nothing is missing but the measurement of the quality (SPEC-song-status 5). */
    data object NotMeasured : RowLead

    /** "Missing: cover, mood": the gaps by name, without the quality. */
    data class Missing(val items: List<BarItem>) : RowLead

    /** Only the quality is a gap: it is said in its own words, not as "Missing: quality". */
    data object LowQuality : RowLead

    /** Only the quality is a gap and the file is damaged (the same, in the words of the card). */
    data object Damaged : RowLead
}

/** What a row says after the lead and never cuts: exactly one of three, or nothing. */
internal sealed interface RowTail {
    data class MoreMissing(val count: Int) : RowTail

    data object LowQuality : RowTail

    data object Damaged : RowTail

    data class Declined(val count: Int) : RowTail
}

private val SongRow.qualityIsDamaged: Boolean
    get() = marks.any { it.item == BarItem.QUALITY && it.state == MarkState.DAMAGED }

/** The line below a row's strip: a [lead] and at most one [tail]. */
internal data class RowLine(val lead: RowLead, val tail: RowTail?)

/**
 * The line of [row] by the table of SPEC-standings 27, from the row alone (the builder counts what
 * the lead does not name, [SongRow.moreGaps], and what was declined, [SongRow.declined]). The lead
 * is the suggestions' note in the manual mode, else the lyrics' state, else "meets the bar" (the
 * mark says it), else the open measurement, else the gaps; the tail is the first of: more missing,
 * low quality, declined.
 */
internal fun rowLine(row: SongRow): RowLine {
    val lead: RowLead =
        when {
            row.countSuggestions && row.suggestions > 0 -> RowLead.Suggestions(row.suggestions)
            row.lyrics != null -> RowLead.Lyrics(row.lyrics)
            row.meetsBar -> RowLead.Meets
            row.awaitsMeasuring -> RowLead.NotMeasured
            else -> {
                val named = row.gaps - BarItem.QUALITY
                when {
                    named.isNotEmpty() -> RowLead.Missing(named)
                    row.qualityIsDamaged -> RowLead.Damaged
                    else -> RowLead.LowQuality
                }
            }
        }
    val tail: RowTail? =
        when {
            row.moreGaps > 0 -> RowTail.MoreMissing(row.moreGaps)
            lead is RowLead.Missing && BarItem.QUALITY in row.gaps ->
                if (row.qualityIsDamaged) RowTail.Damaged else RowTail.LowQuality
            row.declined > 0 -> RowTail.Declined(row.declined)
            else -> null
        }
    return RowLine(lead, tail)
}
