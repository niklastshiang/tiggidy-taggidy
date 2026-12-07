package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** The order of the list (SPEC-long-list 9). */
enum class ListOrder {
    /** Newest first, in weeks, days or months. */
    TIME,

    /** A–Z, by artist and title. */
    NAME,
}

/**
 * Whether the list's group of existing songs is folded to one line (SPEC-app-shell, *The list*),
 * and the list's order (SPEC-long-list 9). Kept across starts next to the settings, in the same
 * preferences, but they are the list's own state and not settings the owner finds on the settings
 * screen. Folded until the owner unfolds it, by time until they choose A–Z.
 */
class FoldStore(private val prefs: SharedPreferences) {

    /** Whether the existing songs are folded. */
    var existingFolded: Boolean
        get() = prefs.getBoolean(KEY, true)
        set(value) = prefs.edit { putBoolean(KEY, value) }

    /** The order the owner chose last. */
    var order: ListOrder
        get() =
            prefs.getString(ORDER, null).let { name -> ListOrder.entries.find { it.name == name } }
                ?: ListOrder.TIME
        set(value) = prefs.edit { putString(ORDER, value.name) }

    private companion object {
        const val KEY = "existing_folded"
        const val ORDER = "list_order"
    }
}

/** The store on the app's "settings" preferences. */
fun foldStore(context: Context) =
    FoldStore(context.getSharedPreferences("settings", Context.MODE_PRIVATE))
