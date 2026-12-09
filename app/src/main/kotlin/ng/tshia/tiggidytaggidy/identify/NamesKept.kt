package ng.tshia.tiggidytaggidy.identify

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import ng.tshia.tiggidytaggidy.library.QueueDatabase

/**
 * The songs whose own name the owner kept when another was suggested (SPEC-names 8): the answer
 * holds while the song has exactly that title and artist, and Retry does not clear it.
 */
class NamesKept(private val db: QueueDatabase) {
    /** The owner keeps [title] and [artist] for the song at [uri]. */
    fun keep(uri: Uri, title: String, artist: String) {
        val row = ContentValues()
        row.put("uri", uri.toString())
        row.put("title", title)
        row.put("artist", artist)
        db.writableDatabase.insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Whether the owner kept exactly [title] and [artist] for the song at [uri]. */
    fun isKept(uri: Uri, title: String, artist: String): Boolean =
        db.readableDatabase
            .rawQuery(
                "SELECT 1 FROM $TABLE WHERE uri = ? AND title = ? AND artist = ?",
                arrayOf(uri.toString(), title, artist),
            )
            .use { it.moveToFirst() }

    private companion object {
        const val TABLE = "names_kept"
    }
}
