package ng.tshia.tiggidytaggidy.cover

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase

/** What is remembered of a song's cover. */
sealed interface CoverRecalled {
    /** Nothing, for the file as it is. */
    data object New : CoverRecalled

    /** The cover is good and right, or was written; [replaced] names a wrong one replaced. */
    data class Done(val replaced: String?) : CoverRecalled

    /** The cover written is [release]'s, for want of one of the song's own album (rule 4). */
    data class StandIn(val release: String) : CoverRecalled

    /** No cover found [misses] times, the last on [lastDay] (days since 1970-01-01). */
    data class NoneFound(val misses: UInt, val lastDay: Long) : CoverRecalled

    /** The cover is [release]'s, and the right one has none at the archive. */
    data class FromAnotherRelease(val release: String) : CoverRecalled

    /** The owner chose this cover (rule 13): the job leaves it. */
    data object KeptByOwner : CoverRecalled
}

/**
 * The owner's sizes a cover was done for: the step ([minSide], 0 when it is not known) and the
 * limit ([maxSide], null when there was none or it is not known).
 */
data class DoneFor(val minSide: UInt, val maxSide: UInt?) {
    companion object {
        val UNKNOWN = DoneFor(0u, null)
    }
}

/**
 * What `cover` remembers per song and file (SPEC-cover rule 11), in the queue's database. An entry
 * holds for the file as it was; the app's own write moves it along ([follow]); a change from
 * outside reads as [CoverRecalled.New].
 */
class CoverMemory(private val db: QueueDatabase) {

    /** What is remembered for [uri] as the file is now ([stamp]). */
    fun recall(uri: Uri, stamp: FileStamp): CoverRecalled =
        db.readableDatabase
            .rawQuery(
                "SELECT outcome, note, misses, last_day FROM $TABLE WHERE uri = ? AND $SAME_FILE",
                arrayOf(uri.toString()) + stamp.args(),
            )
            .use { if (it.moveToFirst()) it.toRecalled() else CoverRecalled.New }

    /**
     * For which of the owner's sizes the cover of [uri] was done or a stand-in written, the file
     * being as it is now ([stamp]) (SPEC-cover-steps 3 and 7); [DoneFor.UNKNOWN] in every row from
     * before release 10 and for every other outcome.
     */
    fun doneFor(uri: Uri, stamp: FileStamp): DoneFor =
        db.readableDatabase
            .rawQuery(
                "SELECT misses, last_day FROM $TABLE WHERE uri = ? AND $SAME_FILE " +
                    "AND outcome IN (?, ?)",
                arrayOf(uri.toString()) + stamp.args() + arrayOf(DONE, STAND_IN),
            )
            .use {
                if (it.moveToFirst()) {
                    val maxSide = it.getLong(1).toUInt()
                    DoneFor(it.getLong(0).toUInt(), maxSide.takeIf { max -> max > 0u })
                } else {
                    DoneFor.UNKNOWN
                }
            }

    /**
     * Remembers [recalled] for [uri] as the file is ([stamp]); [CoverRecalled.New] forgets. With
     * [CoverRecalled.Done] and [CoverRecalled.StandIn] go the owner's sizes they are [doneFor].
     */
    fun remember(
        uri: Uri,
        stamp: FileStamp,
        recalled: CoverRecalled,
        doneFor: DoneFor = DoneFor.UNKNOWN,
    ) {
        if (recalled is CoverRecalled.New) return forget(uri)
        val row = ContentValues()
        row.put("uri", uri.toString())
        row.put("size", stamp.size)
        row.put("date_modified", stamp.dateModified)
        row.put("generation_modified", stamp.generationModified)
        when (recalled) {
            is CoverRecalled.Done -> {
                row.put("outcome", DONE)
                row.put(doneFor)
                row.put("note", recalled.replaced)
            }
            is CoverRecalled.StandIn -> {
                row.put("outcome", STAND_IN)
                row.put(doneFor)
                row.put("note", recalled.release)
            }
            is CoverRecalled.NoneFound -> {
                row.put("outcome", NONE_FOUND)
                row.put("misses", recalled.misses.toLong())
                row.put("last_day", recalled.lastDay)
            }
            is CoverRecalled.FromAnotherRelease -> {
                row.put("outcome", FROM_ANOTHER)
                row.put("note", recalled.release)
            }
            CoverRecalled.KeptByOwner -> row.put("outcome", KEPT)
            CoverRecalled.New -> Unit
        }
        db.writableDatabase.insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /**
     * The release whose cover stands in for [uri]'s own, null when none does. Asked of the album's
     * other songs, whose files may have a newer stamp than their rows in the index: whatever the
     * stamp, for a picture taken for a stand-in by mistake is only not spread.
     */
    fun standIn(uri: Uri): String? =
        db.readableDatabase
            .rawQuery(
                "SELECT note FROM $TABLE WHERE uri = ? AND outcome = ?",
                arrayOf(uri.toString(), STAND_IN),
            )
            .use { if (it.moveToFirst()) it.getString(0) else null }

    /** The app's own write changed the file from [before] to [after]: the memory goes along. */
    fun follow(uri: Uri, before: FileStamp, after: FileStamp) {
        val moved = ContentValues()
        moved.put("size", after.size)
        moved.put("date_modified", after.dateModified)
        moved.put("generation_modified", after.generationModified)
        db.writableDatabase.update(
            TABLE,
            moved,
            "uri = ? AND $SAME_FILE",
            arrayOf(uri.toString()) + before.args(),
        )
    }

    /** Every song whose cover the owner chose, with the file it is remembered for. */
    fun keptByOwner(): Map<Uri, FileStamp> =
        db.readableDatabase
            .rawQuery(
                "SELECT uri, size, date_modified, generation_modified FROM $TABLE " +
                    "WHERE outcome = ?",
                arrayOf(KEPT),
            )
            .use { rows ->
                buildMap {
                    while (rows.moveToNext()) {
                        val stamp = FileStamp(rows.getLong(1), rows.getLong(2), rows.getLong(3))
                        put(Uri.parse(rows.getString(0)), stamp)
                    }
                }
            }

    /** Forgets [uri] (Retry). */
    fun forget(uri: Uri) {
        db.writableDatabase.delete(TABLE, "uri = ?", arrayOf(uri.toString()))
    }

    /** In the columns that only a cover not found uses otherwise; 0: not known, or no limit. */
    private fun ContentValues.put(doneFor: DoneFor) {
        put("misses", doneFor.minSide.toLong())
        put("last_day", (doneFor.maxSide ?: 0u).toLong())
    }

    private fun FileStamp.args() =
        arrayOf(size.toString(), dateModified.toString(), generationModified.toString())

    private fun Cursor.toRecalled(): CoverRecalled =
        when (getString(0)) {
            DONE -> CoverRecalled.Done(getString(1))
            STAND_IN -> CoverRecalled.StandIn(getString(1).orEmpty())
            NONE_FOUND -> CoverRecalled.NoneFound(getLong(2).toUInt(), getLong(3))
            FROM_ANOTHER -> CoverRecalled.FromAnotherRelease(getString(1).orEmpty())
            KEPT -> CoverRecalled.KeptByOwner
            else -> CoverRecalled.New
        }

    private companion object {
        const val TABLE = "cover"
        const val SAME_FILE = "size = ? AND date_modified = ? AND generation_modified = ?"
        const val DONE = "done"
        const val STAND_IN = "stand_in"
        const val NONE_FOUND = "none_found"
        const val FROM_ANOTHER = "from_another"
        const val KEPT = "kept"
    }
}
