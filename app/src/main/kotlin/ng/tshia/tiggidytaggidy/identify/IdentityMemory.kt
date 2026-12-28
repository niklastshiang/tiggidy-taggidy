package ng.tshia.tiggidytaggidy.identify

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.util.Log
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.SongClues
import ng.tshia.tiggidytaggidy.core.Suggestion
import ng.tshia.tiggidytaggidy.core.SuggestionKind
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.core.identityFromJson
import ng.tshia.tiggidytaggidy.core.identityToJson
import ng.tshia.tiggidytaggidy.core.suggestHeard
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import org.json.JSONException
import org.json.JSONObject

/** What is remembered of a song's identity. */
sealed interface Recalled {
    /** Nothing, for the file as it is. */
    data object New : Recalled

    /** Recognised as [identity]. */
    data class Found(val identity: Identity) : Recalled

    /**
     * Not found [misses] times, the last on [lastDay] (days since 1970-01-01); [suggestion] is the
     * name MusicBrainz knows when the song's seems swapped or misspelt (SPEC-names 6).
     */
    data class NotFound(
        val misses: UInt,
        val lastDay: Long,
        val suggestion: Suggestion? = null,
    ) : Recalled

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
                // The column a found song's identity is in: a song not found has none.
                row.put("identity", recalled.suggestion?.let(::suggestionToJson))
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

    /**
     * The songs that may have a name to suggest (SPEC-names 9), each with the file it is remembered
     * for: those not found that have a suggestion, and those recognised by their sound alone.
     */
    fun suggesting(): Map<Uri, Pair<FileStamp, Recalled>> =
        db.readableDatabase
            .rawQuery(
                "SELECT outcome, identity, misses, last_day, uri, size, date_modified, " +
                    "generation_modified FROM $TABLE " +
                    "WHERE outcome = ? OR (outcome = ? AND identity IS NOT NULL)",
                arrayOf(FOUND, NOT_FOUND),
            )
            .use { rows ->
                buildMap {
                    while (rows.moveToNext()) {
                        val recalled = rows.toRecalled()
                        val heard = (recalled as? Recalled.Found)?.identity?.via == Via.FINGERPRINT
                        if (heard || (recalled as? Recalled.NotFound)?.suggestion != null) {
                            val stamp = FileStamp(rows.getLong(5), rows.getLong(6), rows.getLong(7))
                            put(Uri.parse(rows.getString(4)), stamp to recalled)
                        }
                    }
                }
            }

    /** Every song recognised, with the file it is remembered for (SPEC-suggestions 3). */
    fun found(): Map<Uri, Pair<FileStamp, Identity>> =
        db.readableDatabase
            .rawQuery(
                "SELECT outcome, identity, misses, last_day, uri, size, date_modified, " +
                    "generation_modified FROM $TABLE WHERE outcome = ?",
                arrayOf(FOUND),
            )
            .use { rows ->
                buildMap {
                    while (rows.moveToNext()) {
                        val identity = (rows.toRecalled() as? Recalled.Found)?.identity ?: continue
                        val stamp = FileStamp(rows.getLong(5), rows.getLong(6), rows.getLong(7))
                        put(Uri.parse(rows.getString(4)), stamp to identity)
                    }
                }
            }

    /**
     * Puts [to] (null: nothing) in the place of [from] for [uri], whatever its file is by now; does
     * nothing when something else is remembered (SPEC-backup 15). Says whether it did.
     */
    fun exchange(uri: Uri, from: Identity, to: Identity?): Boolean {
        val where = "uri = ? AND outcome = ? AND identity = ?"
        val args = arrayOf(uri.toString(), FOUND, identityToJson(from))
        if (to == null) return db.writableDatabase.delete(TABLE, where, args) > 0
        val row = ContentValues()
        row.put("identity", identityToJson(to))
        return db.writableDatabase.update(TABLE, row, where, args) > 0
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
            NOT_FOUND ->
                Recalled.NotFound(getLong(2).toUInt(), getLong(3), suggestionFromJson(getString(1)))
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

/**
 * The title and artist to suggest for a song with the tags of [clues], from what is remembered of
 * it (SPEC-names 6): the name found for a swapped or misspelt one, or the name the song was
 * recognised under by its sound alone when its tags say otherwise. Null: nothing to suggest.
 */
fun Recalled.suggestion(clues: SongClues): Suggestion? =
    when (this) {
        is Recalled.NotFound -> suggestion
        is Recalled.Found -> suggestHeard(clues, identity)
        else -> null
    }

private fun suggestionToJson(suggestion: Suggestion): String =
    JSONObject()
        .put("title", suggestion.title)
        .put("artist", suggestion.artist)
        .put("kind", suggestion.kind.name)
        .toString()

/** The suggestion [json] holds; null for none, or for one this version cannot read. */
private fun suggestionFromJson(json: String?): Suggestion? {
    if (json == null) return null
    return try {
        val read = JSONObject(json)
        val kind = SuggestionKind.entries.firstOrNull { it.name == read.getString("kind") }
        kind?.let { Suggestion(read.getString("title"), read.getString("artist"), it) }
    } catch (e: JSONException) {
        Log.w("TiggidyIdentify", "a remembered suggestion cannot be read: $e")
        null
    }
}
