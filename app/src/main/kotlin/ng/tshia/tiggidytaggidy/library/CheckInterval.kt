package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * How often the periodic run looks for new songs (SPEC-library, "Check interval"): 15 minutes up to
 * one week. The names are stored, so existing ones never change.
 */
enum class CheckInterval(val minutes: Long) {
    MIN_15(15),
    HOUR_1(60),
    HOUR_4(240),
    HOUR_12(720),
    DAY_1(1_440),
    WEEK_1(10_080);

    companion object {
        /** WorkManager's minimum. */
        val DEFAULT = MIN_15
    }
}

/** The check interval, kept in [prefs] under its enum name; anything unknown reads as default. */
class CheckIntervalStore(private val prefs: SharedPreferences) {

    /** The stored interval, or [CheckInterval.DEFAULT]. */
    var interval: CheckInterval
        get() =
            CheckInterval.entries.firstOrNull { it.name == prefs.getString(KEY, null) }
                ?: CheckInterval.DEFAULT
        set(value) = prefs.edit { putString(KEY, value.name) }

    private companion object {
        const val KEY = "check_interval"
    }
}

/** The store on the app's "library" preferences. */
fun checkIntervalStore(context: Context) =
    CheckIntervalStore(context.getSharedPreferences("library", Context.MODE_PRIVATE))
