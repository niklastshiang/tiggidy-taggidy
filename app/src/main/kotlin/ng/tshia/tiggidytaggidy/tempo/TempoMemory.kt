package ng.tshia.tiggidytaggidy.tempo

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.database.sqlite.transaction
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase

/** What listening to a song for its tempo came to. */
sealed interface Heard {
    /** The song was not measured yet. */
    data object NotYet : Heard

    /** Its tempo is [bpm]. */
    data class Measured(val bpm: Double) : Heard

    /** A song without a beat that can be found, or a damaged file (rule 11). */
    data object NoTempo : Heard

    /** A format the core does not decode (rule 11). */
    data object Unsupported : Heard
}

/**
 * What is remembered of a song's tempo: what was [heard], and the value the owner chose ([owners]).
 * It is theirs as long as the file has that value; an undo brings the old one back, which is then
 * compared again.
 */
data class TempoRecalled(val heard: Heard = Heard.NotYet, val owners: UInt? = null)

/**
 * What `tempo` remembers per song and file (SPEC-tempo rule 10), in the queue's database. An entry
 * holds for the file as it was; the app's own writes and the undo move it along ([follow]); a
 * change from outside reads as nothing remembered.
 */
class TempoMemory(private val db: QueueDatabase) {

    /** What is remembered for [uri] as the file is now ([stamp]). */
    fun recall(uri: Uri, stamp: FileStamp): TempoRecalled = db.readableDatabase.recall(uri, stamp)

    /** Remembers what was [heard] of [uri] as the file is ([stamp]); the owner's value stays. */
    fun remember(uri: Uri, stamp: FileStamp, heard: Heard) =
        change(uri, stamp) { it.copy(heard = heard) }

    /** The owner chose [bpm] for [uri], which the file has as it is now ([stamp]). */
    fun rememberOwners(uri: Uri, stamp: FileStamp, bpm: UInt) =
        change(uri, stamp) { it.copy(owners = bpm) }

    /** Every tempo the owner chose, with the file it is remembered for. */
    fun owners(): Map<Uri, Pair<FileStamp, UInt>> =
        db.readableDatabase
            .rawQuery(
                "SELECT uri, size, date_modified, generation_modified, owners FROM $TABLE " +
                    "WHERE owners IS NOT NULL",
                null,
            )
            .use { rows ->
                buildMap {
                    while (rows.moveToNext()) {
                        val stamp = FileStamp(rows.getLong(1), rows.getLong(2), rows.getLong(3))
                        put(Uri.parse(rows.getString(0)), stamp to rows.getLong(4).toUInt())
                    }
                }
            }

    /**
     * Puts [to] (null: none) in the place of the owner's tempo [from] for [uri], whatever its file
     * is by now; does nothing when another one is remembered (SPEC-backup 15).
     */
    fun exchangeOwners(uri: Uri, from: UInt, to: UInt?) {
        val row = ContentValues()
        row.put("owners", to?.toLong())
        db.writableDatabase.update(
            TABLE,
            row,
            "uri = ? AND owners = CAST(? AS INTEGER)",
            arrayOf(uri.toString(), "$from"),
        )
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

    /** Forgets [uri] (Retry). */
    fun forget(uri: Uri) {
        db.writableDatabase.delete(TABLE, "uri = ?", arrayOf(uri.toString()))
    }

    private fun change(uri: Uri, stamp: FileStamp, to: (TempoRecalled) -> TempoRecalled) {
        db.writableDatabase.transaction {
            val now = to(recall(uri, stamp))
            val row = ContentValues()
            row.put("uri", uri.toString())
            row.put(stamp)
            row.put(
                "outcome",
                when (now.heard) {
                    Heard.NotYet -> NOT_YET
                    is Heard.Measured -> MEASURED
                    Heard.NoTempo -> NO_TEMPO
                    Heard.Unsupported -> UNSUPPORTED
                },
            )
            row.put("measured", (now.heard as? Heard.Measured)?.bpm)
            row.put("owners", now.owners?.toLong())
            insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    private fun SQLiteDatabase.recall(uri: Uri, stamp: FileStamp): TempoRecalled =
        rawQuery(
                "SELECT outcome, measured, owners FROM $TABLE WHERE uri = ? AND $SAME_FILE",
                arrayOf(uri.toString()) + stamp.args(),
            )
            .use { if (it.moveToFirst()) it.toRecalled() else TempoRecalled() }

    private fun Cursor.toRecalled() =
        TempoRecalled(
            when (getString(0)) {
                MEASURED -> Heard.Measured(getDouble(1))
                NO_TEMPO -> Heard.NoTempo
                UNSUPPORTED -> Heard.Unsupported
                else -> Heard.NotYet
            },
            if (isNull(2)) null else getLong(2).toUInt(),
        )

    private fun ContentValues.put(stamp: FileStamp) {
        put("size", stamp.size)
        put("date_modified", stamp.dateModified)
        put("generation_modified", stamp.generationModified)
    }

    private fun FileStamp.args() =
        arrayOf(size.toString(), dateModified.toString(), generationModified.toString())

    private companion object {
        const val TABLE = "tempo"
        const val SAME_FILE = "size = ? AND date_modified = ? AND generation_modified = ?"
        const val NOT_YET = "not_yet"
        const val MEASURED = "measured"
        const val NO_TEMPO = "no_tempo"
        const val UNSUPPORTED = "unsupported"
    }
}
