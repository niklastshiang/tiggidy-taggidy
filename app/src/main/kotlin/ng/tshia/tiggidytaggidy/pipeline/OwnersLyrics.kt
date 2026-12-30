package ng.tshia.tiggidytaggidy.pipeline

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.database.sqlite.transaction
import androidx.core.net.toUri
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.parseLrc
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.Suggestions

/** What became of a text the owner pasted for a song (SPEC-own-lyrics 4). */
enum class OwnTextState {
    /** It waits for the phone to set its times. */
    WAITING,

    /** It is not what the song sings: the owner changes it or saves it without times. */
    MISFIT,

    /** The phone cannot set times for it, or cannot write them. */
    CANNOT,

    /** The owner saved it without times; it is in the file, and the app looks for no other. */
    KEPT,
}

/** The [text] the owner pasted for a song, and where it stands. */
data class OwnText(val text: String, val state: OwnTextState)

/** A song whose own [text] waits for its times: the song as queued. */
data class OwnTextSong(val song: Song, val text: String)

/**
 * The texts the owner pasted (SPEC-own-lyrics), in the queue's database, one per song. A text
 * belongs to the song and not to its file as it is at one time: unlike the other memories it holds
 * no stamp, so no write of the app, no undo and no change from outside loses it. While a song has a
 * row here, `pipeline` looks up no lyrics for it, aligns no other text and writes no other lyrics;
 * [has] is what it asks. Every change of a row names the text it was made for, so what a long
 * alignment brings never settles a text the owner has changed meanwhile.
 *
 * A row goes when its timed lines are in the file, with the song, and, when it could not be timed,
 * with "Start over".
 */
class OwnersLyrics(private val db: QueueDatabase) {
    private val memory = PipelineMemory(db)

    /** The text pasted for [uri]; null when there is none. */
    fun of(uri: Uri): OwnText? =
        db.readableDatabase
            .rawQuery("SELECT text, state FROM $TABLE WHERE uri = ?", arrayOf(uri.toString()))
            .use {
                if (it.moveToFirst())
                    OwnText(it.getString(0), OwnTextState.valueOf(it.getString(1)))
                else null
            }

    /** Whether the lyrics of [uri] are the owner's, so that the app brings no others. */
    fun has(uri: Uri): Boolean = of(uri) != null

    /** Where every pasted text stands, by its song. */
    fun states(): Map<Uri, OwnTextState> =
        db.readableDatabase.rawQuery("SELECT uri, state FROM $TABLE", null).use {
            buildMap {
                while (it.moveToNext()) {
                    put(it.getString(0).toUri(), OwnTextState.valueOf(it.getString(1)))
                }
            }
        }

    /**
     * The owner pasted [text] for [uri], or changed the one before: it waits, and what `pipeline`
     * remembers of the song's lyrics is over, and so is a suggestion for them.
     */
    fun save(uri: Uri, text: String) {
        db.writableDatabase.transaction {
            val since =
                rawQuery("SELECT COALESCE(MAX(since), 0) + 1 FROM $TABLE", null).use {
                    it.moveToFirst()
                    it.getLong(0)
                }
            val row = ContentValues()
            row.put("uri", uri.toString())
            row.put("text", text)
            row.put("state", OwnTextState.WAITING.name)
            row.put("since", since)
            insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_REPLACE)
            memory.forgetLyrics(uri)
            // Lyrics the app only suggested are not written over his text later (SPEC-own-lyrics
            // 4).
            Suggestions.endItemIn(this, uri, SuggestionItem.LYRICS)
        }
    }

    /** The songs whose text waits for its times, the longest waiting first. */
    fun waiting(): List<OwnTextSong> =
        db.readableDatabase
            .rawQuery(
                """
                SELECT s.uri, s.relative_path, s.display_name, s.mime_type, s.duration_ms,
                       s.generation_added, o.text
                FROM $TABLE o JOIN songs s ON s.uri = o.uri
                WHERE o.state = '${OwnTextState.WAITING.name}'
                ORDER BY o.since
                """
                    .trimIndent(),
                null,
            )
            .use {
                buildList {
                    while (it.moveToNext()) {
                        val song =
                            Song(
                                it.getString(0).toUri(),
                                it.getString(1),
                                it.getString(2),
                                it.getString(3),
                                it.getLong(4),
                                it.getLong(5),
                            )
                        add(OwnTextSong(song, it.getString(6)))
                    }
                }
            }

    /** Whether [text] is still what waits for [uri]. */
    fun isWaiting(uri: Uri, text: String): Boolean = of(uri) == OwnText(text, OwnTextState.WAITING)

    /**
     * Counts an attempt before the step that can fail (SPEC-pipeline, "One song never stops the
     * others"); false when [PipelineMemory.MAX_ATTEMPTS] are counted already: the text is kept as
     * [OwnTextState.CANNOT] then, never dropped.
     */
    fun beginAttempt(uri: Uri, text: String): Boolean {
        val counted =
            db.readableDatabase
                .rawQuery(
                    "SELECT attempts FROM $TABLE WHERE uri = ? AND text = ?",
                    arrayOf(uri.toString(), text),
                )
                .use { if (it.moveToFirst()) it.getInt(0) else return false }
        if (counted >= PipelineMemory.MAX_ATTEMPTS) {
            settle(uri, text, OwnTextState.CANNOT)
            return false
        }
        count(uri, text, counted + 1)
        return true
    }

    /** The step has ended, whatever its result: no attempt is counted any more. */
    fun endAttempt(uri: Uri, text: String) = count(uri, text, 0)

    private fun count(uri: Uri, text: String, attempts: Int) {
        val row = ContentValues()
        row.put("attempts", attempts)
        db.writableDatabase.update(
            TABLE,
            row,
            "uri = ? AND text = ?",
            arrayOf(uri.toString(), text),
        )
    }

    /** [text] of [uri] has come to [state]; nothing happens when the owner changed it meanwhile. */
    fun settle(uri: Uri, text: String, state: OwnTextState) {
        val row = ContentValues()
        row.put("state", state.name)
        row.put("attempts", 0)
        db.writableDatabase.update(
            TABLE,
            row,
            "uri = ? AND text = ?",
            arrayOf(uri.toString(), text),
        )
    }

    /**
     * The timed lines of [text] are in the file of [uri]: the row goes, and with it whatever
     * `pipeline` came to remember of the song's lyrics meanwhile (a turn that had the song when the
     * text was pasted). A text the owner changed meanwhile stays and waits.
     */
    fun written(uri: Uri, text: String) {
        db.writableDatabase.transaction {
            memory.forgetLyrics(uri)
            delete(TABLE, "uri = ? AND text = ?", arrayOf(uri.toString(), text))
        }
    }

    /**
     * "Start over" (SPEC-own-lyrics 11): a text the phone could not time goes, and the app looks
     * for lyrics itself again. A text that waits and one saved without times stay: the tap is about
     * what the app missed, not about what the owner brought.
     */
    fun forgetMisses(uri: Uri) {
        db.writableDatabase.delete(
            TABLE,
            "uri = ? AND state IN ('${OwnTextState.MISFIT.name}', '${OwnTextState.CANNOT.name}')",
            arrayOf(uri.toString()),
        )
    }

    /**
     * "Start over" once a write without times was undone: a text saved so ([OwnTextState.KEPT]) is
     * his only while the file holds it. [inFile]: the plain lyrics the file has now, null: none.
     */
    fun forgetUndone(uri: Uri, inFile: String?) {
        val own = of(uri)?.takeIf { it.state == OwnTextState.KEPT } ?: return
        val words = parseLrc(own.text)?.lines?.map { it.text } ?: own.text.lines()
        if (words.sung() == inFile.orEmpty().lines().sung()) return
        db.writableDatabase.delete(TABLE, "uri = ? AND text = ?", arrayOf(uri.toString(), own.text))
    }

    /** The lines that say something, without what a tag's format may change at their ends. */
    private fun List<String>.sung() = map { it.trim() }.filter { it.isNotEmpty() }

    private companion object {
        const val TABLE = "owners_lyrics"
    }
}

/**
 * What the service's loop does with the owner's texts (SPEC-own-lyrics 5 to 9), as it needs it: the
 * writes go the way of an owner's tap, not through the gate of the app's own writes.
 */
interface OwnTexts {
    /**
     * The songs whose text can get its times now: the app may write to them, and the models are
     * there or the text brings its times along.
     */
    fun waiting(): List<OwnTextSong>

    /** Whether the owner brought a text for [song], whatever became of it. */
    fun has(song: Song): Boolean

    /** Counts an attempt; false when the text has used up its attempts. */
    fun begin(own: OwnTextSong): Boolean

    /** The attempt is over. */
    fun end(own: OwnTextSong)

    /** The text came to [state] without a write. */
    fun settle(own: OwnTextSong, state: OwnTextState)

    /**
     * Writes [lines], timed for the file as it was ([stamp]), when the text still waits; true when
     * the phone has no room for the safety copy, so that the next songs would fare no better.
     */
    suspend fun write(own: OwnTextSong, stamp: FileStamp, lines: List<TimedLine>): Boolean
}
