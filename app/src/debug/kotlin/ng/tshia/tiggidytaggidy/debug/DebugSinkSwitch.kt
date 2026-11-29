package ng.tshia.tiggidytaggidy.debug

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** The debug-only switch for the debug sink, kept in [prefs] under `debug_sink`; off by default. */
class DebugSinkSwitch(private val prefs: SharedPreferences) {

    /** Whether songs go to the debug sink instead of the regular one. */
    var on: Boolean
        get() = prefs.getBoolean(KEY, false)
        set(value) = prefs.edit { putBoolean(KEY, value) }

    private companion object {
        const val KEY = "debug_sink"
    }
}

/** The switch on the app's "library" preferences. */
fun debugSinkSwitch(context: Context) =
    DebugSinkSwitch(context.getSharedPreferences("library", Context.MODE_PRIVATE))
