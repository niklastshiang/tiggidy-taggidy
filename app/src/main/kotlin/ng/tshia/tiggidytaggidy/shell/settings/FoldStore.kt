package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * Whether the list's group of existing songs is folded to one line (SPEC-app-shell, *The list*).
 * Kept across starts next to the settings, in the same preferences, but it is the list's own state
 * and not a setting the owner finds on the settings screen. Folded until the owner unfolds it.
 */
class FoldStore(private val prefs: SharedPreferences) {

    /** Whether the existing songs are folded. */
    var existingFolded: Boolean
        get() = prefs.getBoolean(KEY, true)
        set(value) = prefs.edit { putBoolean(KEY, value) }

    private companion object {
        const val KEY = "existing_folded"
    }
}

/** The store on the app's "settings" preferences. */
fun foldStore(context: Context) =
    FoldStore(context.getSharedPreferences("settings", Context.MODE_PRIVATE))
