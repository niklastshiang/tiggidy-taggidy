package ng.tshia.tiggidytaggidy.quality

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase

/** What the deep check of a song's file came to, for the file as it is. */
sealed interface Examined {
    /** The file was not checked yet (or changed since): the song is due (SPEC-quality-check 6). */
    data object NotYet : Examined

    /** The core listened to the file and found [deep]. */
    data class Done(val deep: DeepCheck.Checked) : Examined

    /** A format the core cannot check (rule 7); not tried again. */
    data object Unsupported : Examined
}

/**
 * What `quality` remembers per song and file (SPEC-quality-check rules 1, 5 and 6), in the queue's
 * database. An entry holds for the file as it was; the app's own writes and the undo move it along
 * ([follow]); a change from outside reads as nothing remembered, so the song is due again.
 */
class QualityMemory(private val db: QueueDatabase) {

    /** What is remembered for [uri] as the file is now ([stamp]). */
    fun recall(uri: Uri, stamp: FileStamp): Examined =
        db.readableDatabase
            .rawQuery(
                "SELECT cutoff_hz, damaged, unreadable, unsupported FROM $TABLE " +
                    "WHERE uri = ? AND $SAME_FILE",
                arrayOf(uri.toString()) + stamp.args(),
            )
            .use {
                when {
                    !it.moveToFirst() -> Examined.NotYet
                    it.getInt(3) == 1 -> Examined.Unsupported
                    else ->
                        Examined.Done(
                            DeepCheck.Checked(
                                if (it.isNull(0)) null else it.getLong(0).toUInt(),
                                it.getLong(1).toUInt(),
                                it.getInt(2) == 1,
                            ),
                        )
                }
            }

    /** The check to give `quality_verdict` for [uri] as the file is now: none when not checked. */
    fun deep(uri: Uri, stamp: FileStamp): DeepCheck =
        (recall(uri, stamp) as? Examined.Done)?.deep ?: DeepCheck.NotChecked

    /** Remembers that the core found [deep] in [uri] as the file is ([stamp]). */
    fun remember(uri: Uri, stamp: FileStamp, deep: DeepCheck.Checked) =
        put(uri, stamp, deep.cutoffHz?.toLong(), deep.damaged.toLong(), deep.unreadable, false)

    /** Remembers that [uri] cannot be checked for its format, as the file is ([stamp]). */
    fun rememberUnsupported(uri: Uri, stamp: FileStamp) = put(uri, stamp, null, 0, false, true)

    /** The app's own write changed the file from [before] to [after]: the memory goes along. */
    fun follow(uri: Uri, before: FileStamp, after: FileStamp) {
        db.writableDatabase.update(
            TABLE,
            ContentValues().apply {
                put("size", after.size)
                put("date_modified", after.dateModified)
                put("generation_modified", after.generationModified)
            },
            "uri = ? AND $SAME_FILE",
            arrayOf(uri.toString()) + before.args(),
        )
    }

    /** Forgets [uri] (Retry, or the song left the library). */
    fun forget(uri: Uri) {
        db.writableDatabase.delete(TABLE, "uri = ?", arrayOf(uri.toString()))
    }

    private fun put(
        uri: Uri,
        stamp: FileStamp,
        cutoffHz: Long?,
        damaged: Long,
        unreadable: Boolean,
        unsupported: Boolean,
    ) {
        val row = ContentValues()
        row.put("uri", uri.toString())
        row.put("size", stamp.size)
        row.put("date_modified", stamp.dateModified)
        row.put("generation_modified", stamp.generationModified)
        row.put("cutoff_hz", cutoffHz)
        row.put("damaged", damaged)
        row.put("unreadable", if (unreadable) 1 else 0)
        row.put("unsupported", if (unsupported) 1 else 0)
        db.writableDatabase.insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun FileStamp.args() =
        arrayOf(size.toString(), dateModified.toString(), generationModified.toString())

    private companion object {
        const val TABLE = "quality_check"
        const val SAME_FILE = "size = ? AND date_modified = ? AND generation_modified = ?"
    }
}
