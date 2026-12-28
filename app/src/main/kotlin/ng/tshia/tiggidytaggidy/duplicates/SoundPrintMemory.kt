package ng.tshia.tiggidytaggidy.duplicates

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Sound
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase

/**
 * The fingerprints of the songs' sound (SPEC-duplicates 9 to 11), in the queue's database. An entry
 * holds for the file as it was; every write of the app and the undo move it along ([follow]); a
 * change from outside reads as nothing remembered.
 */
class SoundPrintMemory(private val db: QueueDatabase) {

    /** Whether [uri] was listened to as the file is now ([stamp]), whatever came of it. */
    fun knows(uri: Uri, stamp: FileStamp): Boolean =
        db.readableDatabase
            .rawQuery(
                "SELECT 1 FROM $TABLE WHERE uri = ? AND $SAME_FILE",
                arrayOf(uri.toString()) + stamp.args(),
            )
            .use { it.moveToFirst() }

    /** What is known of the sound of each of [songs], a file with its stamp. */
    fun sounds(songs: Map<Uri, FileStamp>): Map<Uri, Sound> {
        val known = HashMap<Uri, Sound>()
        db.readableDatabase
            .rawQuery(
                "SELECT uri, size, date_modified, generation_modified, print FROM $TABLE",
                null,
            )
            .use {
                while (it.moveToNext()) {
                    val uri = Uri.parse(it.getString(0))
                    val stamp = FileStamp(it.getLong(1), it.getLong(2), it.getLong(3))
                    if (songs[uri] != stamp) continue
                    known[uri] = if (it.isNull(4)) Sound.None else Sound.Print(it.getBlob(4))
                }
            }
        return songs.keys.associateWith { known[it] ?: Sound.NotYet }
    }

    /** Remembers the fingerprint of [uri] as the file is ([stamp]); null: it cannot be compared. */
    fun remember(uri: Uri, stamp: FileStamp, print: ByteArray?) {
        val row = ContentValues()
        row.put("uri", uri.toString())
        row.put(stamp)
        row.put("print", print)
        db.writableDatabase.insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** The app's own write changed the file from [before] to [after]: the memory goes along. */
    fun follow(uri: Uri, before: FileStamp, after: FileStamp) {
        db.writableDatabase.update(
            TABLE,
            ContentValues().apply { put(after) },
            "uri = ? AND $SAME_FILE",
            arrayOf(uri.toString()) + before.args(),
        )
    }

    /** Forgets [uri] ("Start over", or the song left the library). */
    fun forget(uri: Uri) {
        db.writableDatabase.delete(TABLE, "uri = ?", arrayOf(uri.toString()))
    }

    private fun ContentValues.put(stamp: FileStamp) {
        put("size", stamp.size)
        put("date_modified", stamp.dateModified)
        put("generation_modified", stamp.generationModified)
    }

    private fun FileStamp.args() =
        arrayOf(size.toString(), dateModified.toString(), generationModified.toString())

    private companion object {
        const val TABLE = "sound_print"
        const val SAME_FILE = "size = ? AND date_modified = ? AND generation_modified = ?"
    }
}
