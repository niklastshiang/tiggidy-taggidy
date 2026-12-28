package ng.tshia.tiggidytaggidy.loudness

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.TrackGain
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase

/** What measuring a song's loudness came to (SPEC-more-tags 10 and 11). */
sealed interface Measured {
    /** The song was not measured yet. */
    data object NotYet : Measured

    /** Its loudness, as what turns it to the loudness of all others. */
    data class Loudness(val gain: TrackGain) : Measured

    /** A song without anything loud enough to measure, or a damaged file. */
    data object None : Measured

    /** A format the core does not decode. */
    data object Unsupported : Measured
}

/**
 * What `loudness` remembers per song and file (SPEC-more-tags 11), in the queue's database. An
 * entry holds for the file as it was; every write of the app and the undo move it along ([follow]);
 * a change from outside reads as nothing remembered.
 */
class LoudnessMemory(private val db: QueueDatabase) {

    /** What is remembered for [uri] as the file is now ([stamp]). */
    fun recall(uri: Uri, stamp: FileStamp): Measured =
        db.readableDatabase
            .rawQuery(
                "SELECT outcome, gain, peak FROM $TABLE WHERE uri = ? AND $SAME_FILE",
                arrayOf(uri.toString()) + stamp.args(),
            )
            .use { if (it.moveToFirst()) it.toMeasured() else Measured.NotYet }

    /** Remembers what was [measured] of [uri] as the file is ([stamp]). */
    fun remember(uri: Uri, stamp: FileStamp, measured: Measured) {
        if (measured == Measured.NotYet) return forget(uri)
        val gain = (measured as? Measured.Loudness)?.gain
        val row = ContentValues()
        row.put("uri", uri.toString())
        row.put(stamp)
        row.put(
            "outcome",
            when (measured) {
                is Measured.Loudness -> MEASURED
                Measured.Unsupported -> UNSUPPORTED
                Measured.None,
                Measured.NotYet -> NONE
            },
        )
        row.put("gain", gain?.gain)
        row.put("peak", gain?.peak?.toLong())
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

    /** Forgets [uri] ("Start over"). */
    fun forget(uri: Uri) {
        db.writableDatabase.delete(TABLE, "uri = ?", arrayOf(uri.toString()))
    }

    private fun Cursor.toMeasured(): Measured =
        when (getString(0)) {
            MEASURED -> Measured.Loudness(TrackGain(getInt(1), getLong(2).toUInt()))
            UNSUPPORTED -> Measured.Unsupported
            else -> Measured.None
        }

    private fun ContentValues.put(stamp: FileStamp) {
        put("size", stamp.size)
        put("date_modified", stamp.dateModified)
        put("generation_modified", stamp.generationModified)
    }

    private fun FileStamp.args() =
        arrayOf(size.toString(), dateModified.toString(), generationModified.toString())

    private companion object {
        const val TABLE = "loudness"
        const val SAME_FILE = "size = ? AND date_modified = ? AND generation_modified = ?"
        const val MEASURED = "measured"
        const val NONE = "none"
        const val UNSUPPORTED = "unsupported"
    }
}
