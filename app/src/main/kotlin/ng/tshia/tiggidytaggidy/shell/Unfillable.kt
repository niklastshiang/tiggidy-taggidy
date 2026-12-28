package ng.tshia.tiggidytaggidy.shell

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.genremood.FieldState
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.genremood.GenreMoodRecalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.loudness.LoudnessMemory
import ng.tshia.tiggidytaggidy.loudness.Measured
import ng.tshia.tiggidytaggidy.tempo.Heard
import ng.tshia.tiggidytaggidy.tempo.TempoMemory
import ng.tshia.tiggidytaggidy.tempo.TempoRecalled

/**
 * The items the app remembers it cannot fill for this file (SPEC-standings 27a): listening ended
 * with no tempo or no loudness (no beat, a damaged file, a format without a decoder), or with
 * nothing heard or a file that cannot be heard. The item is missing but is no promise: its mark is
 * [MarkState.MISSING_NOT_FILLABLE], the strip, the dot, the legend and the summary say so, and the
 * song view's cards say the same thing. The memory holds for the file as it is; a changed file
 * reads as nothing remembered, so its mark is fillable again.
 */
fun unfillableItems(
    tempo: TempoRecalled,
    genreMood: GenreMoodRecalled,
    loudness: Measured = Measured.NotYet,
): Set<BarItem> = buildSet {
    if (tempo.heard == Heard.NoTempo || tempo.heard == Heard.Unsupported) add(BarItem.BPM)
    if (loudness == Measured.None || loudness == Measured.Unsupported) add(BarItem.LOUDNESS)
    if (genreMood.mood.state in ENDED_WITHOUT_AN_ANSWER) add(BarItem.MOOD)
    if (genreMood.genre.state in ENDED_WITHOUT_AN_ANSWER) add(BarItem.SUBGENRE)
}

private val ENDED_WITHOUT_AN_ANSWER = setOf(FieldState.NothingHeard, FieldState.CannotBeHeard)

/** [unfillableItems] read from the memories in [database]. */
fun unfillableFrom(database: QueueDatabase): (Uri, FileStamp) -> Set<BarItem> {
    val tempo = TempoMemory(database)
    val genreMood = GenreMoodMemory(database)
    val loudness = LoudnessMemory(database)
    return { uri, stamp ->
        unfillableItems(
            tempo.recall(uri, stamp),
            genreMood.recall(uri, stamp),
            loudness.recall(uri, stamp),
        )
    }
}

/** This view with the missing [items] that the app cannot fill drawn as such. */
fun BarView.withNotFillable(items: Set<BarItem>): BarView =
    if (items.isEmpty()) {
        this
    } else {
        copy(
            marks =
                marks.map {
                    if (it.item in items && it.state == MarkState.MISSING_FILLABLE) {
                        it.copy(state = MarkState.MISSING_NOT_FILLABLE)
                    } else {
                        it
                    }
                },
        )
    }
