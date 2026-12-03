package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * The fact "the last write was refused for lack of room" (SPEC-library, "A copy before every write,
 * a check after it"): set when a song is not written because its safety copy would not fit, cleared
 * by the next write that ends well. The list's notice reads it.
 */
class StorageShort(private val prefs: SharedPreferences) {

    /** Whether the last write was refused for lack of room. */
    var isShort: Boolean
        get() = prefs.getBoolean(KEY, false)
        set(value) = prefs.edit { putBoolean(KEY, value) }

    private companion object {
        const val KEY = "storage_short"
    }
}

/** The fact on the app's "library" preferences, next to the check interval. */
fun storageShort(context: Context) =
    StorageShort(context.getSharedPreferences("library", Context.MODE_PRIVATE))
