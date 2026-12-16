package ng.tshia.tiggidytaggidy.library

import android.content.ContentValues
import android.net.Uri
import androidx.core.database.sqlite.transaction

/** One row of the `safety` table: a copy of a song made before a write. */
data class SafetyRow(
    val id: Long,
    val uri: Uri,
    /** The name of the copy in the safety folder. */
    val copy: String,
    /** The song's stamp at reading. */
    val stamp: FileStamp,
    /** [SafetyRows.WRITING], [SafetyRows.FOLLOWING], or release 2's `kept`. */
    val state: String,
    /** SHA-256 of the file before the write, hex; null in a row of an older version. */
    val shaBefore: String? = null,
    /** SHA-256 of the file after the write, hex; null until the edit has finished. */
    val shaAfter: String? = null,
)

/** The `safety` table of [QueueDatabase]: which copy belongs to which song (library-15). */
class SafetyRows(
    private val db: QueueDatabase,
    private val now: () -> Long = System::currentTimeMillis,
) {

    /**
     * Writes the row of a copy of [uri], whose file had [stamp], with the checksums of the file
     * before and, when it is known already, after the write; returns its id.
     */
    fun begin(
        uri: Uri,
        copy: String,
        stamp: FileStamp,
        shaBefore: String? = null,
        shaAfter: String? = null,
    ): Long {
        val row = ContentValues()
        row.put("uri", uri.toString())
        row.put("copy", copy)
        row.put("size", stamp.size)
        row.put("date_modified", stamp.dateModified)
        row.put("generation_modified", stamp.generationModified)
        row.put("state", WRITING)
        row.put("created_at", now())
        row.put("sha_before", shaBefore)
        row.put("sha_after", shaAfter)
        return db.writableDatabase.insertOrThrow(TABLE, null, row)
    }

    /** Says what the file of row [id] is after its edit: its SHA-256, hex; null: not the edit's. */
    fun setAfter(id: Long, sha: String?) {
        val row = ContentValues()
        row.put("sha_after", sha)
        db.writableDatabase.update(TABLE, row, "id = ?", arrayOf(id.toString()))
    }

    /**
     * The write of row [id] was good and its file is still there, so the copy is not needed: the
     * row becomes the small row of a follow that is pending ([FOLLOWING]): the song, the stamp its
     * rows are still at, and [sha], the checksum the file has now. No copy belongs to it any more.
     * Any other pending row of [uri] goes in the same transaction: at most one per song (the stamp
     * of a second one is the first one's, see [WriteGuard.settlePending]).
     */
    fun pend(id: Long, uri: Uri, sha: String, keepBefore: Boolean = false) {
        db.writableDatabase.transaction {
            delete(
                TABLE,
                "uri = ? AND state = ? AND id <> ?",
                arrayOf(uri.toString(), FOLLOWING, id.toString()),
            )
            val row = ContentValues()
            row.put("state", FOLLOWING)
            row.put("copy", "")
            // An undo's settling needs the row's "before" to know that the row is of an undo.
            if (!keepBefore) row.putNull("sha_before")
            row.put("sha_after", sha)
            update(TABLE, row, "id = ?", arrayOf(id.toString()))
        }
    }

    /** Deletes the pending rows of [uri]: what they waited for has followed. */
    fun deleteFollowing(uri: Uri) {
        db.writableDatabase.delete(
            TABLE,
            "uri = ? AND state = ?",
            arrayOf(uri.toString(), FOLLOWING),
        )
    }

    /** Deletes the row [id]. */
    fun delete(id: Long) {
        db.writableDatabase.delete(TABLE, "id = ?", arrayOf(id.toString()))
    }

    /** The rows of writes that have not ended, oldest first. */
    fun writing(): List<SafetyRow> = ofState(WRITING, null)

    /** The pending follows (state [FOLLOWING]) of [uri], or of every song, oldest first. */
    fun following(uri: Uri? = null): List<SafetyRow> = ofState(FOLLOWING, uri)

    private fun ofState(state: String, uri: Uri?): List<SafetyRow> =
        db.readableDatabase
            .rawQuery(
                """
                SELECT id, uri, copy, size, date_modified, generation_modified, state, sha_before,
                    sha_after
                FROM $TABLE WHERE state = ?${if (uri != null) " AND uri = ?" else ""} ORDER BY id
                """
                    .trimIndent(),
                if (uri != null) arrayOf(state, uri.toString()) else arrayOf(state),
            )
            .use {
                buildList {
                    while (it.moveToNext()) {
                        add(
                            SafetyRow(
                                it.getLong(0),
                                Uri.parse(it.getString(1)),
                                it.getString(2),
                                FileStamp(it.getLong(3), it.getLong(4), it.getLong(5)),
                                it.getString(6),
                                it.getString(7),
                                it.getString(8),
                            ),
                        )
                    }
                }
            }

    /** The names of every copy a row refers to, whatever its state. */
    fun copyNames(): Set<String> =
        db.readableDatabase.rawQuery("SELECT copy FROM $TABLE", null).use {
            buildSet { while (it.moveToNext()) add(it.getString(0)) }
        }

    companion object {
        /** A write that has not ended. */
        const val WRITING = "writing"

        /**
         * A write that was good and whose copy is gone, waiting for what is remembered of the song
         * to follow its new stamp: no copy, no way back, only the checksum of the file and the old
         * stamp (SPEC-suggestions, "Review of phase 2, races").
         */
        const val FOLLOWING = "following"
        private const val TABLE = "safety"
    }
}
