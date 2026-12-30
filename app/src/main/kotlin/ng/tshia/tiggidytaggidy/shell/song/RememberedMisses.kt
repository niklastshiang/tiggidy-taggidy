package ng.tshia.tiggidytaggidy.shell.song

import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.genremood.FieldState
import ng.tshia.tiggidytaggidy.genremood.GenreMoodRecalled
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.loudness.Measured
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.tempo.Heard
import ng.tshia.tiggidytaggidy.tempo.TempoRecalled

/**
 * Whether the app remembers a miss or a failure for the song as the file is (SPEC-standings 23):
 * the one read that decides whether "Start over" is offered, in the song view's menu.
 */
object RememberedMisses {
    /** True when [line] and the memories of the song hold a miss that "Start over" would forget. */
    fun of(
        line: LyricsLine?,
        takenBack: Boolean,
        identity: Recalled,
        cover: CoverRecalled,
        tempo: TempoRecalled,
        genreMood: GenreMoodRecalled,
        loudness: Measured = Measured.NotYet,
    ): Boolean =
        line is LyricsLine.NothingFound ||
            line is LyricsLine.Failed ||
            line is LyricsLine.TakenBack ||
            // The phone could not time the owner's text: starting over looks for lyrics itself
            // again (SPEC-own-lyrics 11).
            line is LyricsLine.OwnMisfit ||
            line is LyricsLine.OwnCannot ||
            // With its lyrics in place a song has no such line, and "Start over" is the only way
            // to have it recognised again (SPEC-identify) or worked on after an undo.
            takenBack ||
            identity is Recalled.NotFound ||
            identity is Recalled.Unsure ||
            cover is CoverRecalled.NoneFound ||
            // "No tempo" is a miss; a format the core does not decode (`Unsupported`) stays so,
            // as the quality's "cannot be checked" does (SPEC-standings 23, Claude's choice).
            tempo.heard == Heard.NoTempo ||
            loudness == Measured.None ||
            genreMood.genre.state in HEARD_TO_NO_END ||
            genreMood.mood.state in HEARD_TO_NO_END

    private val HEARD_TO_NO_END = setOf(FieldState.NothingHeard, FieldState.CannotBeHeard)
}
