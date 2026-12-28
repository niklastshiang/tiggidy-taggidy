package ng.tshia.tiggidytaggidy.duplicates

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.database.sqlite.transaction
import ng.tshia.tiggidytaggidy.core.KeptPair
import ng.tshia.tiggidytaggidy.library.QueueDatabase

/**
 * The files the owner keeps both of (SPEC-duplicates 13): the app does not ask about them again. A
 * pair is not tied to a file's stamp, and it stays when one of the two is gone: it says nothing
 * then.
 */
class KeptDuplicates(private val db: QueueDatabase) {

    /** Every pair, in the order of the owner's taps. */
    fun all(): List<KeptPair> =
        db.readableDatabase.rawQuery("SELECT a, b FROM $TABLE ORDER BY rowid", null).use {
            buildList { while (it.moveToNext()) add(KeptPair(it.getString(0), it.getString(1))) }
        }

    /** The owner keeps all of [uris]: every two of them are a pair. */
    fun keep(uris: Collection<Uri>) {
        val keys = uris.map { it.toString() }.distinct().sorted()
        db.writableDatabase.transaction {
            keys.forEachIndexed { at, a ->
                for (b in keys.drop(at + 1)) {
                    val row = ContentValues()
                    row.put("a", a)
                    row.put("b", b)
                    insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_IGNORE)
                }
            }
        }
    }

    /** The app is to ask about [pair] again. */
    fun askAgain(pair: KeptPair) {
        db.writableDatabase.delete(TABLE, "a = ? AND b = ?", arrayOf(pair.a, pair.b))
    }

    private companion object {
        const val TABLE = "kept_duplicates"
    }
}
