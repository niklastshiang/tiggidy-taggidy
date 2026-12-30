package ng.tshia.tiggidytaggidy.duplicates

import android.content.ContentValues
import android.net.Uri
import androidx.core.database.sqlite.transaction
import ng.tshia.tiggidytaggidy.library.QueueDatabase

/** A file on its way to the trash: what the log is to say of it. */
data class TrashedFile(
    val uri: Uri,
    val title: String,
    val artist: String?,
    /** Its folder and name. */
    val path: String,
)

/** A row of [TrashedFiles]: the [file], when the owner said so, and whether it is [done]. */
data class TrashedRow(val id: Long, val file: TrashedFile, val at: Long, val done: Boolean)

/**
 * The files the owner put into the trash (SPEC-duplicates 18 and 19). A row is kept before the
 * system is asked, and becomes [done] when the system says that the file is in the trash.
 */
class TrashedFiles(private val db: QueueDatabase) {

    /** Every row, the newest first. */
    fun all(): List<TrashedRow> =
        db.readableDatabase
            .rawQuery(
                "SELECT id, uri, title, artist, path, at, done FROM $TABLE " +
                    "ORDER BY at DESC, id DESC",
                null,
            )
            .use {
                buildList {
                    while (it.moveToNext()) {
                        val file =
                            TrashedFile(
                                Uri.parse(it.getString(1)),
                                it.getString(2),
                                it.getString(3),
                                it.getString(4),
                            )
                        add(TrashedRow(it.getLong(0), file, it.getLong(5), it.getInt(6) == 1))
                    }
                }
            }

    /** Keeps that the system is about to be asked for [files], in one transaction. */
    fun ask(files: List<TrashedFile>, at: Long) {
        db.writableDatabase.transaction {
            for (file in files) {
                val uri = file.uri.toString()
                // An older row of the same file says nothing any more: it is there again.
                delete(TABLE, "uri = ?", arrayOf(uri))
                val row = ContentValues()
                row.put("uri", uri)
                row.put("title", file.title)
                row.put("artist", file.artist)
                row.put("path", file.path)
                row.put("at", at)
                row.put("done", 0)
                insertOrThrow(TABLE, null, row)
            }
        }
    }

    /** The file of the row [id] is in the trash. */
    fun done(id: Long) {
        val row = ContentValues()
        row.put("done", 1)
        db.writableDatabase.update(TABLE, row, "id = ?", arrayOf("$id"))
    }

    /** The file of the row [id] never went. */
    fun drop(id: Long) {
        db.writableDatabase.delete(TABLE, "id = ?", arrayOf("$id"))
    }

    /**
     * The file of the row [id] is back: the row goes, and every volume is read in full at the next
     * [ng.tshia.tiggidytaggidy.library.MediaIndex.readAgain], which queues it; both or neither.
     */
    fun back(id: Long) {
        db.writableDatabase.transaction {
            if (delete(TABLE, "id = ?", arrayOf("$id")) > 0) {
                execSQL("UPDATE generations SET reread = reread + 1")
            }
        }
    }

    private companion object {
        const val TABLE = "trashed"
    }
}
