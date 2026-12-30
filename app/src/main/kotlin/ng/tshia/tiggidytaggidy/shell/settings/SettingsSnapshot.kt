package ng.tshia.tiggidytaggidy.shell.settings

import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.ColourChoice
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TextThickness

/**
 * The settings the screens' states depend on, read once, so a state is built from one consistent
 * set of values and tested without preferences.
 */
data class SettingsSnapshot(
    val barItems: List<BarItem> = BarItem.entries.filter { it.onAtFirst },
    val grouping: Grouping = Grouping.DEFAULT,
    val coverQuality: CoverQuality = CoverQuality.DEFAULT,
    val workOnExisting: Boolean = true,
    val colours: ColourSource = ColourSource.DEFAULT,
    val colourBlock: Int = ColourBlocks.DEFAULT,
    val checkLyrics: Boolean = false,
    /** Whether the app writes by itself or asks first (SPEC-suggestions 4). */
    val writeMode: WriteMode = WriteMode.DEFAULT,
    /** Whether a window tells what is new after an update (SPEC-whats-new 4). */
    val newsWanted: Boolean = true,
    /** Whether the app fills a missing cover (SPEC-says-what-it-does 17). */
    val coverFill: Boolean = true,
    /** Whether the app improves a cover that is there: replaces it, or makes it smaller. */
    val coverImprove: Boolean = true,
    /** Whether "Work on songs now" may use a network with a data limit (SPEC-status F6). */
    val manualMetered: Boolean = false,
    /** Whether a cover over [coverLimit] is made smaller (SPEC-cover-steps 6). */
    val coverShrink: Boolean = false,
    val coverLimit: CoverLimit = CoverLimit.DEFAULT,
    /** How thick the texts are drawn (SPEC-rounder-font 5). */
    val textThickness: TextThickness = TextThickness.DEFAULT,
    /** Whether the lookups of every run may use a network with a data limit. */
    val lookupsMetered: Boolean = false,
    /** Whether the models may be downloaded on a network with a data limit. */
    val modelsMetered: Boolean = false,
) {
    /** The longer side a cover may have; null while covers are not made smaller. */
    val coverMaxSide: UInt?
        get() = if (coverShrink) coverLimit.maxPx.toUInt() else null

    /** The two cover switches together. */
    val coverSwitches: CoverSwitches
        get() = CoverSwitches(coverFill, coverImprove)

    /** Whether synced lyrics belong to the bar. */
    val lyricsWanted: Boolean
        get() = BarItem.SYNCED_LYRICS in barItems

    /** What the theme needs of the colour setting. */
    val colourChoice: ColourChoice
        get() = ColourChoice(colours, colourBlock)
}

/** The current values of the store. */
fun SettingsStore.snapshot() =
    SettingsSnapshot(
        barItems,
        grouping,
        coverQuality,
        workOnExisting,
        colours,
        colourBlock,
        checkLyrics,
        writeMode,
        newsWanted,
        coverFill,
        coverImprove,
        manualMetered,
        coverShrink,
        coverLimit,
        textThickness,
        lookupsMetered,
        modelsMetered,
    )
