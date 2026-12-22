package ng.tshia.tiggidytaggidy.shell.list

import java.time.LocalDate
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.Mark
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The twelve rows of the table of SPEC-standings 27: the lead and the tail of the row's line. */
@RunWith(RobolectricTestRunner::class)
class RowLineTest {
    /** A row whose items in [missing] are missing; [lowQuality] makes the quality a red light. */
    private fun songRow(
        missing: List<BarItem> = emptyList(),
        lowQuality: Boolean = false,
        lyrics: LyricsLine? = null,
        suggestions: Int = 0,
        manual: Boolean = false,
        declined: Int = 0,
        moreGaps: Int = 0,
    ): SongRow {
        val marks =
            BarItem.entries.map {
                Mark(
                    it,
                    when {
                        it == BarItem.QUALITY && lowQuality -> MarkState.LOW_QUALITY
                        it in missing -> MarkState.MISSING_FILLABLE
                        else -> MarkState.MET
                    },
                )
            }
        val gaps = marks.filter { it.state != MarkState.MET }.map { it.item }
        return SongRow(
            uri = TestRows.uri(1),
            title = "Song",
            artist = "Artist",
            thumbnail = null,
            marks = marks,
            meetsBar = gaps.isEmpty(),
            gaps = gaps,
            lyrics = lyrics,
            suggestions = suggestions,
            countSuggestions = manual,
            declined = declined,
            moreGaps = moreGaps,
        )
    }

    private fun line(lead: RowLead, tail: RowTail? = null) = RowLine(lead, tail)

    private val cover = BarItem.COVER
    private val mood = BarItem.MOOD
    private val lyricsItem = BarItem.SYNCED_LYRICS

    @Test
    fun row01MetAll() {
        assertEquals(line(RowLead.Meets), rowLine(songRow()))
    }

    @Test
    fun row02MetAllOneDeclined() {
        assertEquals(line(RowLead.Meets, RowTail.Declined(1)), rowLine(songRow(declined = 1)))
    }

    @Test
    fun row03LyricsQueuedNothingElse() {
        val row = songRow(listOf(lyricsItem), lyrics = LyricsLine.Queued)
        assertEquals(line(RowLead.Lyrics(LyricsLine.Queued)), rowLine(row))
    }

    @Test
    fun row04LyricsQueuedCoverAndMoodMissing() {
        val row = songRow(listOf(lyricsItem, cover, mood), lyrics = LyricsLine.Queued, moreGaps = 2)
        assertEquals(line(RowLead.Lyrics(LyricsLine.Queued), RowTail.MoreMissing(2)), rowLine(row))
    }

    @Test
    fun row05LyricsNothingFoundCoverMissing() {
        val nothing = LyricsLine.NothingFound(LocalDate.of(2026, 12, 12))
        val row = songRow(listOf(lyricsItem, cover), lyrics = nothing, moreGaps = 1)
        assertEquals(line(RowLead.Lyrics(nothing), RowTail.MoreMissing(1)), rowLine(row))
    }

    @Test
    fun row06LyricsFailedOneDeclined() {
        val row = songRow(listOf(lyricsItem), lyrics = LyricsLine.Failed, declined = 1)
        assertEquals(line(RowLead.Lyrics(LyricsLine.Failed), RowTail.Declined(1)), rowLine(row))
    }

    @Test
    fun row07CoverAndMoodMissing() {
        assertEquals(
            line(RowLead.Missing(listOf(mood, cover).sortedBy { BarItem.entries.indexOf(it) })),
            rowLine(songRow(listOf(cover, mood))),
        )
    }

    @Test
    fun row08CoverMissingOneDeclined() {
        assertEquals(
            line(RowLead.Missing(listOf(cover)), RowTail.Declined(1)),
            rowLine(songRow(listOf(cover), declined = 1)),
        )
    }

    @Test
    fun row09OnlyQualityLow() {
        assertEquals(line(RowLead.LowQuality), rowLine(songRow(lowQuality = true)))
    }

    @Test
    fun row10QualityLowAndCoverMissing() {
        assertEquals(
            line(RowLead.Missing(listOf(cover)), RowTail.LowQuality),
            rowLine(songRow(listOf(cover), lowQuality = true)),
        )
    }

    @Test
    fun row11ManualTwoSuggestionsMoodMissingWithoutOne() {
        val row =
            songRow(
                listOf(BarItem.ALBUM, BarItem.YEAR, mood),
                suggestions = 2,
                manual = true,
                moreGaps = 1,
            )
        assertEquals(line(RowLead.Suggestions(2), RowTail.MoreMissing(1)), rowLine(row))
    }

    @Test
    fun row12ManualTwoSuggestionsOneDeclined() {
        val row =
            songRow(
                listOf(BarItem.ALBUM, BarItem.YEAR),
                suggestions = 2,
                manual = true,
                declined = 1,
            )
        assertEquals(line(RowLead.Suggestions(2), RowTail.Declined(1)), rowLine(row))
    }

    @Test
    fun theTailIsExactlyOneAndTheFirstThatAppliesWins() {
        // More missing before low quality before declined.
        val lyrics =
            songRow(
                listOf(lyricsItem, cover),
                lyrics = LyricsLine.Queued,
                moreGaps = 1,
                declined = 2,
            )
        assertEquals(RowTail.MoreMissing(1), rowLine(lyrics).tail)
        val both = songRow(listOf(cover), lowQuality = true, declined = 2)
        assertEquals(RowTail.LowQuality, rowLine(both).tail)
        // The suggestions' note is the lead only in the manual mode and only with a suggestion.
        val quiet = songRow(listOf(cover), suggestions = 3, manual = false)
        assertEquals(RowLead.Missing(listOf(cover)), rowLine(quiet).lead)
        val none = songRow(listOf(cover), suggestions = 0, manual = true)
        assertEquals(RowLead.Missing(listOf(cover)), rowLine(none).lead)
    }

    @Test
    fun theSuggestionsNoteBeatsTheLyricsLine() {
        val row =
            songRow(listOf(lyricsItem), lyrics = LyricsLine.Queued, suggestions = 1, manual = true)
        assertEquals(RowLead.Suggestions(1), rowLine(row).lead)
    }
}
