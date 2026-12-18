package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.CheckIntervalStore
import ng.tshia.tiggidytaggidy.library.ExistingSongsStore
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.checkIntervalStore
import ng.tshia.tiggidytaggidy.library.existingSongsStore
import ng.tshia.tiggidytaggidy.shell.setup.setupStore
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource

/** How the list of new songs is grouped (SPEC-app-shell, *Settings*). */
enum class Grouping {
    DAY,
    WEEK,
    MONTH;

    companion object {
        /** The grouping before the owner chooses one. */
        val DEFAULT = WEEK
    }
}

/**
 * How large a cover must be to meet the bar (SPEC-app-shell, *Settings*): the shorter side in
 * pixels, [minPx]. The names are the owner's; the texts are in `SettingsTexts`.
 */
enum class CoverQuality(val minPx: Int) {
    OKAY(500),
    NICE(600),
    HUGE(800);

    companion object {
        /** The quality before the owner chooses one. */
        val DEFAULT = NICE

        /**
         * The quality stored under [name]. The names of earlier steps still read as [HUGE]: "SHARP"
         * was 800 px under another name, "EPIC" and the earlier "HUGE" were the 1000 px step that
         * is gone (owner, 2026-12-03). Anything unknown reads as [DEFAULT].
         */
        fun fromStored(name: String?): CoverQuality =
            entries.firstOrNull { it.name == if (name in EARLIER_HUGE) "HUGE" else name } ?: DEFAULT

        private val EARLIER_HUGE = setOf("EPIC", "SHARP")
    }
}

/**
 * The app's settings (SPEC-app-shell, *Settings*): the bar's items, the grouping of new songs, the
 * source of the colours, whether LRCLIB's lyrics are checked, and, delegated to the stores that
 * already hold them, "Also work on existing songs" and the check interval, so each setting has one
 * source of truth. Every read goes to the preferences, so a change shows at the next run without a
 * restart.
 */
class SettingsStore(
    private val prefs: SharedPreferences,
    private val existing: ExistingSongsStore,
    private val checkInterval: CheckIntervalStore,
    private val setupFinished: () -> Boolean,
) {
    init {
        migrateColours()
    }

    /** Whether [item] belongs to the bar; every item does until the owner drops it. */
    fun isOnBar(item: BarItem): Boolean = prefs.getBoolean(barKey(item), true)

    /** Puts [item] on the bar or drops it. */
    fun setOnBar(item: BarItem, onBar: Boolean) = prefs.edit { putBoolean(barKey(item), onBar) }

    /** The items on the bar, in the order of [BarItem]; what `checkBar` takes. */
    val barItems: List<BarItem>
        get() = BarItem.entries.filter(::isOnBar)

    /** Whether synced lyrics belong to the bar; `pipeline` works on lyrics only then. */
    val lyricsWanted: Boolean
        get() = isOnBar(BarItem.SYNCED_LYRICS)

    /** The grouping of new songs; anything unknown reads as [Grouping.DEFAULT]. */
    var grouping: Grouping
        get() =
            Grouping.entries.firstOrNull { it.name == prefs.getString(GROUPING_KEY, null) }
                ?: Grouping.DEFAULT
        set(value) = prefs.edit { putString(GROUPING_KEY, value.name) }

    /** The cover's minimum size; anything unknown reads as [CoverQuality.DEFAULT]. */
    var coverQuality: CoverQuality
        get() = CoverQuality.fromStored(prefs.getString(COVER_QUALITY_KEY, null))
        set(value) = prefs.edit { putString(COVER_QUALITY_KEY, value.name) }

    /** The source of the app's colours; anything unknown reads as [ColourSource.DEFAULT]. */
    var colours: ColourSource
        get() =
            ColourSource.entries.firstOrNull { it.name == prefs.getString(COLOUR_SOURCE_KEY, null) }
                ?: ColourSource.DEFAULT
        set(value) = prefs.edit { putString(COLOUR_SOURCE_KEY, value.name) }

    /**
     * The own colour's block (0 until [ColourBlocks.COUNT]), kept apart from [colours] so that
     * switching between the sources does not forget it.
     */
    var colourBlock: Int
        get() = ColourBlocks.valid(prefs.getInt(COLOUR_BLOCK_KEY, ColourBlocks.DEFAULT))
        set(value) = prefs.edit { putInt(COLOUR_BLOCK_KEY, ColourBlocks.valid(value)) }

    /**
     * Earlier builds stored one value under `colours`: a [LegacyColour] name. It is turned into the
     * source and the block once, and removed; a choice already made with the new control wins.
     */
    private fun migrateColours() {
        val legacy = prefs.getString(LEGACY_COLOURS_KEY, null) ?: return
        val (source, block) = LegacyColour.migrate(legacy)
        prefs.edit {
            remove(LEGACY_COLOURS_KEY)
            if (!prefs.contains(COLOUR_SOURCE_KEY)) {
                putString(COLOUR_SOURCE_KEY, source.name)
                if (block != null) putInt(COLOUR_BLOCK_KEY, block)
            }
        }
    }

    /** Whether existing songs are worked on ([ExistingSongsStore]). */
    var workOnExisting: Boolean
        get() = existing.workOnExisting
        set(value) {
            existing.workOnExisting = value
        }

    /**
     * Whether LRCLIB's synced lyrics are checked against the audio on the phone after they are
     * written (SPEC-pipeline, "Checking LRCLIB's synced lyrics on the phone"); off until the owner
     * turns it on.
     */
    var checkLyrics: Boolean
        get() = prefs.getBoolean(CHECK_LYRICS_KEY, false)
        set(value) = prefs.edit { putBoolean(CHECK_LYRICS_KEY, value) }

    /**
     * Whether the app writes into the music by itself or keeps what it would write as suggestions
     * (SPEC-suggestions 4, 5). [WriteMode.AUTOMATIC] until the owner chooses, also after an update
     * (but [WriteMode.MANUAL] in a setup that is not finished and has no choice yet); read for
     * every write, so a change holds from the next write on.
     */
    var writeMode: WriteMode
        get() {
            val stored = prefs.getString(WRITE_MODE_KEY, null)
            // A setup that is not finished and has no choice yet: nothing may be written before
            // the owner has chosen (SPEC-suggestions 18). An update from release 6 has a finished
            // setup, so it stays automatic.
            return if (stored == null && !setupFinished()) WriteMode.MANUAL
            else WriteMode.fromStored(stored)
        }
        set(value) {
            storeWriteMode(value)
        }

    /** Stores [mode] and says whether the preferences took it (the commit's answer). */
    fun storeWriteMode(mode: WriteMode): Boolean {
        // Committed at once: the mode is the owner's consent, and a switch to "Ask first" must not
        // be lost to a process that dies before the preferences are written.
        val before = prefs.getString(WRITE_MODE_KEY, null)
        var editor: SharedPreferences.Editor? = null
        prefs.edit(commit = true) {
            editor = this
            putString(WRITE_MODE_KEY, mode.name)
        }
        // The extension hides the commit's answer. Committing the same editor again answers
        // whether the disk now holds what memory holds (it tries the write again if it did not).
        if (editor?.commit() == true) return true
        // Memory took the value although the disk did not: put the old one back, so that the gate
        // and the screens say what is true until the preferences can be written.
        prefs.edit(commit = true) {
            if (before == null) remove(WRITE_MODE_KEY) else putString(WRITE_MODE_KEY, before)
        }
        return false
    }

    /**
     * Whether a window tells what is new after an update (SPEC-whats-new 4); the tick of the window
     * and the switch in the settings are this one value. Set until the owner takes it out.
     */
    var newsWanted: Boolean
        get() = prefs.getBoolean(NEWS_WANTED_KEY, true)
        set(value) = prefs.edit { putBoolean(NEWS_WANTED_KEY, value) }

    /** Whether the owner has chosen a mode (the setup step or the settings). */
    val writeModeChosen: Boolean
        get() = prefs.contains(WRITE_MODE_KEY)

    /** How often the periodic run looks for new songs ([CheckIntervalStore]). */
    var interval: CheckInterval
        get() = checkInterval.interval
        set(value) {
            checkInterval.interval = value
        }

    private fun barKey(item: BarItem) = "bar_${item.name}"

    private companion object {
        const val GROUPING_KEY = "grouping"
        const val LEGACY_COLOURS_KEY = "colours"
        const val COLOUR_SOURCE_KEY = "colour_source"
        const val COLOUR_BLOCK_KEY = "colour_block"
        const val COVER_QUALITY_KEY = "cover_quality"
        const val CHECK_LYRICS_KEY = "check_lyrics"
        const val WRITE_MODE_KEY = "write_mode"
        const val NEWS_WANTED_KEY = "news_wanted"
    }
}

/**
 * The values the first version's colour setting stored (SPEC-app-shell, *Settings*, "Colours"): the
 * app's violet, Material You and five given colours with a target hue. They are only read, to
 * migrate a stored value to the own colour's nearest block; the given colours themselves are gone.
 */
private enum class LegacyColour(val hue: Double?) {
    APP(null),
    BLUE(255.0),
    TEAL(195.0),
    GREEN(145.0),
    ORANGE(50.0),
    GRAPHITE(250.0),
    MATERIAL_YOU(null);

    companion object {
        /**
         * The source and (for a given colour) the block a stored [name] becomes: `APP` the original
         * style, `MATERIAL_YOU` Material You, a given colour the own colour at the block nearest
         * its hue, anything unknown the original style.
         */
        fun migrate(name: String): Pair<ColourSource, Int?> =
            when (val legacy = entries.firstOrNull { it.name == name }) {
                MATERIAL_YOU -> ColourSource.MATERIAL_YOU to null
                null,
                APP -> ColourSource.ORIGINAL to null
                else -> ColourSource.OWN to ColourBlocks.nearest(legacy.hue!!)
            }
    }
}

/** The store on the app's "settings" preferences and the library's stores. */
fun settingsStore(context: Context) =
    SettingsStore(
        context.getSharedPreferences("settings", Context.MODE_PRIVATE),
        existingSongsStore(context),
        checkIntervalStore(context),
        setupFinished = { setupStore(context).finished },
    )
