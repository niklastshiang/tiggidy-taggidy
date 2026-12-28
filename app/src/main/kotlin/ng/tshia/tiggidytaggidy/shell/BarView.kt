package ng.tshia.tiggidytaggidy.shell

import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.ItemState
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.core.Reason
import ng.tshia.tiggidytaggidy.core.checkBar
import ng.tshia.tiggidytaggidy.core.fillableItems
import ng.tshia.tiggidytaggidy.core.qualityMet
import ng.tshia.tiggidytaggidy.core.qualityVerdict
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.settings.CoverQuality
import ng.tshia.tiggidytaggidy.shell.settings.CoverSwitches

/** How one chosen item of the bar stands for a song (SPEC-app-shell, *A row*). */
enum class MarkState {
    /** The song meets the item. */
    MET,

    /** The item is missing and a module of this version can fill it. */
    MISSING_FILLABLE,

    /** The item is missing and no module of this version can fill it yet (drawn greyed). */
    MISSING_NOT_FILLABLE,

    /** The item is missing, the owner said no, and the file still says what it said then. */
    DECLINED,

    /** The item "quality" is missing because the file's light is red; the app cannot change it. */
    LOW_QUALITY,

    /**
     * The item "quality" is missing because the file is damaged or cannot be read: the same red
     * light and the same drawing as [LOW_QUALITY], but every text says damaged, so that the strip,
     * the row, the legend and the card tell one thing (SPEC-standings 16, review fix F16).
     */
    DAMAGED,
}

/** From this many damaged places the core's light is red (SPEC-quality-check, rule 3). */
internal const val RED_DAMAGE_PLACES = 10u

/**
 * Whether a red light says "damaged": ten or more damaged places, or a file that cannot be read.
 * The one definition of the mark ([MarkState.DAMAGED]) and the quality card's sentence
 * (`cannotChange`), so the two cannot tell different stories (SPEC-standings 16 and 17).
 */
internal fun isDamaged(light: Light, reasons: List<Reason>): Boolean =
    light == Light.RED &&
        reasons.any {
            it is Reason.Unreadable || (it is Reason.Damaged && it.places >= RED_DAMAGE_PLACES)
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
    switches: CoverSwitches = CoverSwitches(fill = true, improve = true),
): BarView {
    // The item "cover" by the two switches (SPEC-says-what-it-does 20): a cover that is there is
    // met by any cover while improve is off; a song without a cover is not asked for the item
    // while fill is off. The core judges the rest, so `meets` stays its answer without the item.
    val hasCover = song.cover != null
    val anyCoverMeets = BarItem.COVER in items && hasCover && !switches.improve
    val notAsked = BarItem.COVER in items && !hasCover && !switches.fill
    val judged = if (anyCoverMeets || notAsked) items - BarItem.COVER else items
    val verdict = qualityVerdict(song.file, deep)
    val result =
        checkBar(
            song.toDetails(),
            qualityMet(verdict),
            judged,
            coverQuality.minPx.toUInt(),
        )
    val judgedMarks =
        result.items.associate {
            val state =
                when {
                    it.state == ItemState.MET -> MarkState.MET
                    // Red light: the app never repairs audio (SPEC-standings 16); a damaged or
                    // unreadable file says so, as the quality card does.
                    it.item == BarItem.QUALITY ->
                        if (isDamaged(verdict.light, verdict.reasons)) MarkState.DAMAGED
                        else MarkState.LOW_QUALITY
                    it.item in fillable -> MarkState.MISSING_FILLABLE
                    else -> MarkState.MISSING_NOT_FILLABLE
                }
            it.item to Mark(it.item, state)
        }
    // The marks keep the bar's order, the cover's among them.
    val marks = items.mapNotNull { item ->
        if (item == BarItem.COVER && anyCoverMeets) Mark(item, MarkState.MET) else judgedMarks[item]
    }
    return BarView(marks, result.meets)
}
