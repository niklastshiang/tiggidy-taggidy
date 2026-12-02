package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * The setting "Also work on existing songs" (SPEC-library-existing-songs, 1): whether the songs the
 * first scan found (origin [Origin.BACKLOG]) are handed to `pipeline`. On by default.
 */
class ExistingSongsStore(private val prefs: SharedPreferences) {

    /** Whether existing songs are worked on. */
    var workOnExisting: Boolean
        get() = prefs.getBoolean(KEY, true)
        set(value) = prefs.edit { putBoolean(KEY, value) }

    private companion object {
        const val KEY = "work_on_existing_songs"
    }
}

/** The store on the app's "library" preferences, next to the check interval. */
fun existingSongsStore(context: Context) =
    ExistingSongsStore(context.getSharedPreferences("library", Context.MODE_PRIVATE))
