package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.CheckIntervalStore
import ng.tshia.tiggidytaggidy.library.ExistingSongsStore
import ng.tshia.tiggidytaggidy.library.checkIntervalStore
import ng.tshia.tiggidytaggidy.library.existingSongsStore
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
    NICE(600),
    SHARP(800),
    EPIC(1000);

    companion object {
        /** The quality before the owner chooses one. */
        val DEFAULT = NICE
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
) {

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
        get() =
            CoverQuality.entries.firstOrNull { it.name == prefs.getString(COVER_QUALITY_KEY, null) }
                ?: CoverQuality.DEFAULT
        set(value) = prefs.edit { putString(COVER_QUALITY_KEY, value.name) }

    /** The source of the app's colours; anything unknown reads as [ColourSource.DEFAULT]. */
    var colours: ColourSource
        get() =
            ColourSource.entries.firstOrNull { it.name == prefs.getString(COLOURS_KEY, null) }
                ?: ColourSource.DEFAULT
        set(value) = prefs.edit { putString(COLOURS_KEY, value.name) }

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

    /** How often the periodic run looks for new songs ([CheckIntervalStore]). */
    var interval: CheckInterval
        get() = checkInterval.interval
        set(value) {
            checkInterval.interval = value
        }

    private fun barKey(item: BarItem) = "bar_${item.name}"

    private companion object {
        const val GROUPING_KEY = "grouping"
        const val COLOURS_KEY = "colours"
        const val COVER_QUALITY_KEY = "cover_quality"
        const val CHECK_LYRICS_KEY = "check_lyrics"
    }
}

/** The store on the app's "settings" preferences and the library's stores. */
fun settingsStore(context: Context) =
    SettingsStore(
        context.getSharedPreferences("settings", Context.MODE_PRIVATE),
        existingSongsStore(context),
        checkIntervalStore(context),
    )
