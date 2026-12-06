package ng.tshia.tiggidytaggidy.identify

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.identityFromJson
import ng.tshia.tiggidytaggidy.core.identityToJson
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase

/** What is remembered of a song's identity. */
sealed interface Recalled {
    /** Nothing, for the file as it is. */
    data object New : Recalled

    /** Recognised as [identity]. */
    data class Found(val identity: Identity) : Recalled

    /** Not found [misses] times, the last on [lastDay] (days since 1970-01-01). */
    data class NotFound(val misses: UInt, val lastDay: Long) : Recalled

    /** Unsure, for [reason]; nothing is written. */
    data class Unsure(val reason: String) : Recalled
}

/**
 * What `identify` remembers per song and file (SPEC-identify rule 8), in the queue's database. An
 * entry holds for the file as it was ([FileStamp]); a file changed from outside reads as
 * [Recalled.New]. The app's own write moves the entry along ([follow]).
 */
class IdentityMemory(private val db: QueueDatabase) {

    /** What is remembered for [uri] as the file is now ([stamp]). */
    fun recall(uri: Uri, stamp: FileStamp): Recalled =
        db.readableDatabase
            .rawQuery(
                "SELECT outcome, identity, misses, last_day FROM $TABLE WHERE uri = ? AND $SAME_FILE",
                arrayOf(uri.toString()) + stamp.args(),
            )
            .use { if (it.moveToFirst()) it.toRecalled() else Recalled.New }

    /** Remembers [recalled] for [uri] as the file is ([stamp]); [Recalled.New] forgets the song. */
    fun remember(uri: Uri, stamp: FileStamp, recalled: Recalled) {
        if (recalled is Recalled.New) return forget(uri)
        val row = ContentValues()
        row.put("uri", uri.toString())
        row.put("size", stamp.size)
        row.put("date_modified", stamp.dateModified)
        row.put("generation_modified", stamp.generationModified)
        when (recalled) {
            is Recalled.Found -> {
                row.put("outcome", FOUND)
                row.put("identity", identityToJson(recalled.identity))
            }
            is Recalled.NotFound -> {
                row.put("outcome", NOT_FOUND)
                row.put("misses", recalled.misses.toLong())
                row.put("last_day", recalled.lastDay)
            }
            is Recalled.Unsure -> {
                row.put("outcome", UNSURE)
                row.put("identity", recalled.reason)
            }
            Recalled.New -> Unit
        }
        db.writableDatabase.insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /**
     * The app's own write changed the file of [uri] from [before] to [after]: what was remembered
     * for the file before holds for it after (the song is not identified again). A memory of
     * another file stays where it is.
     */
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

    /** Forgets [uri] (Retry): the next run identifies the song anew. */
    fun forget(uri: Uri) {
        db.writableDatabase.delete(TABLE, "uri = ?", arrayOf(uri.toString()))
    }

    /**
     * The AcoustID key was entered or changed: every song not found gets a new chance. Returns how
     * many songs that is.
     */
    fun newChanceForNotFound(): Int =
        db.writableDatabase.delete(TABLE, "outcome = ?", arrayOf(NOT_FOUND))

    private fun FileStamp.args() =
        arrayOf(size.toString(), dateModified.toString(), generationModified.toString())

    private fun Cursor.toRecalled(): Recalled =
        when (getString(0)) {
            FOUND -> identityFromJson(getString(1))?.let { Recalled.Found(it) } ?: Recalled.New
            NOT_FOUND -> Recalled.NotFound(getLong(2).toUInt(), getLong(3))
            UNSURE -> Recalled.Unsure(getString(1).orEmpty())
            else -> Recalled.New
        }

    private companion object {
        const val TABLE = "identity"
        const val SAME_FILE = "size = ? AND date_modified = ? AND generation_modified = ?"
        const val FOUND = "found"
        const val NOT_FOUND = "not_found"
        const val UNSURE = "unsure"
    }
}
