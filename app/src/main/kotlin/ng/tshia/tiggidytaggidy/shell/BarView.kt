package ng.tshia.tiggidytaggidy.shell

import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.ItemState
import ng.tshia.tiggidytaggidy.core.checkBar
import ng.tshia.tiggidytaggidy.core.fillableItems
import ng.tshia.tiggidytaggidy.core.qualityMet
import ng.tshia.tiggidytaggidy.core.qualityVerdict
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.settings.CoverQuality

/** How one chosen item of the bar stands for a song (SPEC-app-shell, *A row*). */
enum class MarkState {
    /** The song meets the item. */
    MET,

    /** The item is missing and a module of this version can fill it. */
    MISSING_FILLABLE,

    /** The item is missing and no module of this version can fill it yet (drawn greyed). */
    MISSING_NOT_FILLABLE,
}

/** One mark of a row: [item] and how it stands. */
data class Mark(val item: BarItem, val state: MarkState)

/**
 * A song against the chosen bar: one [Mark] per chosen item in the bar's order, and whether the
 * song [meets] the bar. Dropped items are not in it.
 */
data class BarView(
    val marks: List<Mark>,
    val meets: Boolean,
    /** Items the file misses that the owner said no to: drawn, but no gap (SPEC-suggestions 9). */
    val settled: Set<BarItem> = emptySet(),
) {
    /** The items that are missing, in the bar's order. */
    val gaps: List<BarItem>
        get() = marks.filter { it.state != MarkState.MET && it.item !in settled }.map { it.item }

    /** The state of [item], or null when the item is not on the bar. */
    fun stateOf(item: BarItem): MarkState? = marks.firstOrNull { it.item == item }?.state
}

/**
 * Decides the bar for [song] from its row alone: `checkBar` (Rust) on [IndexedSong.toDetails], the
 * quality's met flag from the stored facts, and [fillable] (`fillableItems()`) for the marks of
 * missing items. [deep] is what the deep check found for the song's file (SPEC-quality-check 4): a
 * red from it misses the quality. [items] are the chosen items; `checkBar` leaves the others out.
 * [coverQuality] is the cover's minimum size.
 */
fun barView(
    song: IndexedSong,
    items: List<BarItem>,
    coverQuality: CoverQuality,
    fillable: Set<BarItem> = fillableItems().toSet(),
    deep: DeepCheck = DeepCheck.NotChecked,
): BarView {
    val result =
        checkBar(
            song.toDetails(),
            qualityMet(qualityVerdict(song.file, deep)),
            items,
            coverQuality.minPx.toUInt(),
        )
    val marks =
        result.items.map {
            val state =
                when {
                    it.state == ItemState.MET -> MarkState.MET
                    it.item in fillable -> MarkState.MISSING_FILLABLE
                    else -> MarkState.MISSING_NOT_FILLABLE
                }
            Mark(it.item, state)
        }
    return BarView(marks, result.meets)
}
