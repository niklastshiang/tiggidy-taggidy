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
import ng.tshia.tiggidytaggidy.shell.theme.TextThickness

/**
 * The two cover switches (SPEC-says-what-it-does 17): [fill] a song that has no cover, [improve] a
 * song that has one (replace and shrink). [wants] is the one place that combines them.
 */
data class CoverSwitches(val fill: Boolean, val improve: Boolean) {
    /** Whether the cover of a song is worked on; [hasCover]: the file's cover bytes are there. */
    fun wants(hasCover: Boolean): Boolean = if (hasCover) improve else fill

    /** Whether a waiting cover suggestion of [kind] is one the switches want (rule 22). */
    fun wants(kind: ng.tshia.tiggidytaggidy.library.SuggestionKind): Boolean =
        if (kind == ng.tshia.tiggidytaggidy.library.SuggestionKind.MENDS) improve else fill

    /** Whether the cover is on the bar at all. */
    val any: Boolean
        get() = fill || improve
}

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
    NICE(800),
    HUGE(1000);

    companion object {
        /** The quality before the owner chooses one. */
        val DEFAULT = NICE

        /**
         * The quality stored under [name]: the step's name, not its size, so an owner who chose one
         * before release 10 (500, 600 and 800 px) keeps the step and gets its new size. The names
         * of earlier top steps, "SHARP" (800 px) and "EPIC" (1000 px), still read as [HUGE] (owner,
         * 2026-12-03). Anything unknown reads as [DEFAULT].
         */
        fun fromStored(name: String?): CoverQuality =
            entries.firstOrNull { it.name == if (name in EARLIER_HUGE) "HUGE" else name } ?: DEFAULT

        private val EARLIER_HUGE = setOf("EPIC", "SHARP")
    }
}

/**
 * The sizes the owner can have large covers made smaller to (SPEC-cover-steps 6): the longer side
 * in pixels, [maxPx]. Used only while the switch "Make large covers smaller" is on.
 */
enum class CoverLimit(val maxPx: Int) {
    PX_1200(1200),
    PX_1500(1500),
    PX_2000(2000);

    companion object {
        /** The size before the owner chooses one. */
        val DEFAULT = PX_1200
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
        migrateCoverSwitches()
    }

    /**
     * Whether the app fills a missing cover (SPEC-says-what-it-does 17). The key is the one the
     * single cover switch had, `bar_COVER`: no stored value moves.
     */
    var coverFill: Boolean
        get() = prefs.getBoolean(barKey(BarItem.COVER), true)
        set(value) = prefs.edit { putBoolean(barKey(BarItem.COVER), value) }

    /** Whether the app improves a cover that is there: replaces it, or makes it smaller. */
    var coverImprove: Boolean
        get() = prefs.getBoolean(COVER_IMPROVE_KEY, true)
        set(value) = prefs.edit { putBoolean(COVER_IMPROVE_KEY, value) }

    /**
     * The two switches together, read at once; the one place that combines them is [CoverSwitches].
     */
    val coverSwitches: CoverSwitches
        get() = CoverSwitches(coverFill, coverImprove)

    /**
     * Whether [item] belongs to the bar; until the owner says otherwise every item does that is
     * [onAtFirst]. The cover does while either of its two switches is on.
     */
    fun isOnBar(item: BarItem): Boolean =
        if (item == BarItem.COVER) coverSwitches.any
        else prefs.getBoolean(barKey(item), item.onAtFirst)

    /**
     * Puts [item] on the bar or drops it. For the cover this sets both switches (the item as a
     * whole; the settings screen and the bar step use the two switches themselves).
     */
    fun setOnBar(item: BarItem, onBar: Boolean) = prefs.edit {
        if (item == BarItem.COVER) putBoolean(COVER_IMPROVE_KEY, onBar)
        putBoolean(barKey(item), onBar)
    }

    /**
     * The bar step's write (SPEC-setup-bar 4): every item with its switch in one edit, and the
     * cover's second switch. [items] holds the cover when the app is to fill missing covers.
     */
    fun setBar(items: Set<BarItem>, coverImprove: Boolean) = prefs.edit {
        putBar(items, coverImprove)
    }

    /**
     * [setBar], committed at once, and whether the preferences took it (the commit's answer): the
     * bar step stays when they did not (SPEC-setup-bar 4).
     */
    fun storeBar(items: Set<BarItem>, coverImprove: Boolean): Boolean {
        // The extension hides the commit's answer; committing the same editor again gives it (as
        // storeWriteMode does).
        var editor: SharedPreferences.Editor? = null
        prefs.edit(commit = true) {
            editor = this
            putBar(items, coverImprove)
        }
        return editor?.commit() == true
    }

    private fun SharedPreferences.Editor.putBar(items: Set<BarItem>, coverImprove: Boolean) {
        for (item in BarItem.entries) putBoolean(barKey(item), item in items)
        putBoolean(COVER_IMPROVE_KEY, coverImprove)
    }

    /** The items on the bar, in the order of [BarItem]; what `checkBar` takes. */
    val barItems: List<BarItem>
        get() = BarItem.entries.filter(::isOnBar)

    /** Whether synced lyrics belong to the bar; `pipeline` works on lyrics only then. */
    val lyricsWanted: Boolean
        get() = isOnBar(BarItem.SYNCED_LYRICS)

    /**
     * Whether the owner's "Work on songs now" may use a network with a data limit (SPEC-status F6,
     * owner, 2026-12-18); off until the owner turns it on.
     */
    var manualMetered: Boolean
        get() = prefs.getBoolean(MANUAL_METERED_KEY, false)
        set(value) = prefs.edit { putBoolean(MANUAL_METERED_KEY, value) }

    /**
     * Whether the lookups of every run may use a network with a data limit, those the app starts by
     * itself too (SPEC-work-offline 6); off until the owner turns it on.
     */
    var lookupsMetered: Boolean
        get() = prefs.getBoolean(LOOKUPS_METERED_KEY, false)
        set(value) = prefs.edit { putBoolean(LOOKUPS_METERED_KEY, value) }

    /**
     * Whether the models may be downloaded on a network with a data limit (SPEC-models-mobile,
     * owner, 2026-12-30); off until the owner turns it on.
     */
    var modelsMetered: Boolean
        get() = prefs.getBoolean(MODELS_METERED_KEY, false)
        set(value) = prefs.edit { putBoolean(MODELS_METERED_KEY, value) }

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

    /**
     * Whether a cover over [coverLimit] is made smaller (SPEC-cover-steps 6); off until the owner
     * turns it on, also after an update.
     */
    var coverShrink: Boolean
        get() = prefs.getBoolean(COVER_SHRINK_KEY, false)
        set(value) = prefs.edit { putBoolean(COVER_SHRINK_KEY, value) }

    /** The size for [coverShrink]; anything unknown reads as [CoverLimit.DEFAULT]. */
    var coverLimit: CoverLimit
        get() =
            CoverLimit.entries.firstOrNull { it.name == prefs.getString(COVER_LIMIT_KEY, null) }
                ?: CoverLimit.DEFAULT
        set(value) = prefs.edit { putString(COVER_LIMIT_KEY, value.name) }

    /** The longer side a cover may have; null while covers are not made smaller. */
    val coverMaxSide: UInt?
        get() = if (coverShrink) coverLimit.maxPx.toUInt() else null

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

    /** How thick the texts are; anything unknown reads as [TextThickness.DEFAULT]. */
    var textThickness: TextThickness
        get() =
            TextThickness.entries.firstOrNull {
                it.name == prefs.getString(TEXT_THICKNESS_KEY, null)
            } ?: TextThickness.DEFAULT
        set(value) = prefs.edit { putString(TEXT_THICKNESS_KEY, value.name) }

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

    /**
     * Release 7 had one cover switch, `bar_COVER`, for finding, replacing and shrinking alike. It
     * becomes two (SPEC-says-what-it-does 18): `cover_improve` is written once, when it is absent,
     * with the value the one switch has now (absent: on), so whoever had it off has both off and
     * nobody gets a cover written that the old switch kept away. Only the settings preferences are
     * written: no media row, no stamp, no work.
     */
    private fun migrateCoverSwitches() {
        if (prefs.contains(COVER_IMPROVE_KEY)) return
        prefs.edit { putBoolean(COVER_IMPROVE_KEY, prefs.getBoolean(barKey(BarItem.COVER), true)) }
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

    /**
     * Whether "Ask first" only holds until a restored backup's folders are settled, and "Just do
     * it" comes back then (SPEC-backup 11).
     */
    val modeHeld: Boolean
        get() = prefs.getBoolean(MODE_HELD_KEY, false)

    /** Holds "Just do it" back: "Ask first" until [releaseMode] or the owner's own tap. */
    fun holdMode(): Boolean = storeWriteMode(WriteMode.MANUAL, held = true)

    /** What [holdMode] held back comes back; nothing when the owner chose a mode since. */
    fun releaseMode() {
        if (modeHeld) storeWriteMode(WriteMode.AUTOMATIC)
    }

    /**
     * Stores [mode] and says whether the preferences took it (the commit's answer). Whoever stores
     * a mode ends its being [held].
     */
    fun storeWriteMode(mode: WriteMode, held: Boolean = false): Boolean {
        // Committed at once: the mode is the owner's consent, and a switch to "Ask first" must not
        // be lost to a process that dies before the preferences are written.
        val before = prefs.getString(WRITE_MODE_KEY, null)
        val heldBefore = modeHeld
        var editor: SharedPreferences.Editor? = null
        prefs.edit(commit = true) {
            editor = this
            putString(WRITE_MODE_KEY, mode.name)
            putHeld(held)
        }
        // The extension hides the commit's answer. Committing the same editor again answers
        // whether the disk now holds what memory holds (it tries the write again if it did not).
        if (editor?.commit() == true) return true
        // Memory took the value although the disk did not: put the old one back, so that the gate
        // and the screens say what is true until the preferences can be written.
        prefs.edit(commit = true) {
            if (before == null) remove(WRITE_MODE_KEY) else putString(WRITE_MODE_KEY, before)
            putHeld(heldBefore)
        }
        return false
    }

    private fun SharedPreferences.Editor.putHeld(held: Boolean) {
        if (held) putBoolean(MODE_HELD_KEY, true) else remove(MODE_HELD_KEY)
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
        const val TEXT_THICKNESS_KEY = "text_thickness"
        const val COVER_QUALITY_KEY = "cover_quality"
        const val COVER_IMPROVE_KEY = "cover_improve"
        const val COVER_SHRINK_KEY = "cover_shrink"
        const val COVER_LIMIT_KEY = "cover_limit"
        const val CHECK_LYRICS_KEY = "check_lyrics"
        const val WRITE_MODE_KEY = "write_mode"
        const val MODE_HELD_KEY = "mode_held"
        const val NEWS_WANTED_KEY = "news_wanted"
        const val MANUAL_METERED_KEY = "manual_metered"
        const val LOOKUPS_METERED_KEY = "lookups_metered"
        const val MODELS_METERED_KEY = "models_metered"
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

/**
 * Whether the item is on the bar before the owner chose: the ones of release 10 begin switched off,
 * so that no list is suddenly full of gaps (SPEC-more-tags 2).
 */
val BarItem.onAtFirst: Boolean
    get() = this != BarItem.ALBUM_ARTIST && this != BarItem.DISC_NUMBER && this != BarItem.LOUDNESS
