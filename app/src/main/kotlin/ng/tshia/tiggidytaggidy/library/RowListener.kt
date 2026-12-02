package ng.tshia.tiggidytaggidy.library

import android.net.Uri

/**
 * Hears which in-scope songs a run found new or changed, and which are gone
 * (SPEC-library-existing-songs, 2); `app-shell`'s index implements it. A failure is logged by the
 * run and never stops it.
 */
fun interface RowListener {
    suspend fun rowsChanged(changed: List<Song>, gone: List<Uri>)

    companion object {
        /** Hears nothing: the default until the index exists. */
        val NONE = RowListener { _, _ -> }
    }
}
