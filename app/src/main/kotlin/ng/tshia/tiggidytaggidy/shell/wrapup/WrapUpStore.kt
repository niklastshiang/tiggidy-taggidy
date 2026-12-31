package ng.tshia.tiggidytaggidy.shell.wrapup

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * What is remembered of each year's Wrap-Up (SPEC-wrap-up 14, 15), in preferences of its own
 * ("wrap_up"); 0 is no year.
 */
class WrapUpStore(private val prefs: SharedPreferences) {
    /** The year whose finished pages the owner opened last. */
    var seen: Int
        get() = prefs.getInt(SEEN, 0)
        set(year) = prefs.edit { putInt(SEEN, year) }

    /** The year whose card above the songs the owner put off with "Later". */
    var later: Int
        get() = prefs.getInt(LATER, 0)
        set(year) = prefs.edit { putInt(LATER, year) }

    /** The year whose notification was shown. */
    var told: Int
        get() = prefs.getInt(TOLD, 0)
        set(year) = prefs.edit { putInt(TOLD, year) }

    private companion object {
        const val SEEN = "seen"
        const val LATER = "later"
        const val TOLD = "told"
    }
}

/** The store on the app's "wrap_up" preferences. */
fun wrapUpStore(context: Context) =
    WrapUpStore(context.getSharedPreferences("wrap_up", Context.MODE_PRIVATE))
