package ng.tshia.tiggidytaggidy.genremood

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.database.sqlite.transaction
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase

/** Where a genre came from (SPEC-genre-mood rule 16: the song view names it). */
enum class GenreSource(val column: String) {
    MUSICBRAINZ("musicbrainz"),
    HEARD("heard"),
}

/**
 * Where one field (genre or mood) of a song stands. A model that failed is not a state: it is not
 * remembered, the song stays as it was and a later run tries again (rule 13).
 */
enum class FieldState(val column: String) {
    /** Nothing was asked or heard for this field. */
    NotYet("not_yet"),

    /** MusicBrainz was asked and had no genre: the listening is still to come (rule 3). */
    Asked("asked"),

    /**
     * Genres or moods were found and are not in the file yet: written from the memory (rule 11).
     */
    Found("found"),

    /** What was found is in the file; the values stay for the song view. */
    Written("written"),

    /**
     * A format without a decoder (Opus): not tried again until the file changes or Retry (rule 12).
     */
    CannotBeHeard("cannot_be_heard"),

    /**
     * A damaged file or a song under 3 s, heard to no end: not tried again until the file changes
     * or Retry (rule 12).
     */
    NothingHeard("nothing_heard"),
}

/**
 * One field's memory: its [state], what was found ([values], in order) and the genres' [source].
 */
data class Field(
    val state: FieldState = FieldState.NotYet,
    val values: List<String> = emptyList(),
    val source: GenreSource? = null,
) {
    /** Nothing more is asked or heard for this field on this file (a failed model is not this). */
    val settled: Boolean
        get() =
            state == FieldState.Found ||
                state == FieldState.Written ||
                state == FieldState.CannotBeHeard ||
                state == FieldState.NothingHeard

    companion object {
        /** [values] were found, from [source] for a genre. */
        fun found(values: List<String>, source: GenreSource? = null) =
            Field(FieldState.Found, values, source)

        /** MusicBrainz was asked and had no genre. */
        fun asked() = Field(FieldState.Asked)

        /** The song's format has no decoder. */
        fun cannotBeHeard() = Field(FieldState.CannotBeHeard)

        /** The song is damaged or too short: nothing was heard. */
        fun nothingHeard() = Field(FieldState.NothingHeard)
    }
}

/** What is remembered of a song's genre and mood for the file as it is. */
data class GenreMoodRecalled(val genre: Field = Field(), val mood: Field = Field()) {
    /** Something was found that is not in the file yet. */
    val stillToWrite: Boolean
        get() = genre.state == FieldState.Found || mood.state == FieldState.Found
}

/**
 * What `genre-mood` remembers per song and file (SPEC-genre-mood rule 11), in the queue's database.
 * An entry holds for the file as it was; the app's own writes and the undo move it along
 * ([follow]); a change from outside reads as nothing remembered. The attempts are `pipeline`'s
 * count (rule 13), not kept here.
 */
class GenreMoodMemory(private val db: QueueDatabase) {

    /** What is remembered for [uri] as the file is now ([stamp]). */
    fun recall(uri: Uri, stamp: FileStamp): GenreMoodRecalled =
        db.readableDatabase.recall(uri, stamp)

    /** Remembers [genre] and/or [mood] of [uri] as the file is ([stamp]); the other stays. */
    fun remember(uri: Uri, stamp: FileStamp, genre: Field? = null, mood: Field? = null) =
        change(uri, stamp) { GenreMoodRecalled(genre ?: it.genre, mood ?: it.mood) }

    /**
     * The [genre] and/or [mood] that was found for [uri] is now in the file ([stamp]): a found
     * field asked for becomes written; every other field and state stays as it is.
     */
    fun markWritten(uri: Uri, stamp: FileStamp, genre: Boolean = false, mood: Boolean = false) =
        change(uri, stamp) {
            GenreMoodRecalled(
                if (genre) it.genre.written() else it.genre,
                if (mood) it.mood.written() else it.mood,
            )
        }

    /**
     * A new name was taken over for [uri] ([stamp]): a genre that MusicBrainz was asked for and had
     * none is forgotten, so it is asked with the new name (rule 11). Every other state stays. Says
     * whether something was forgotten.
     */
    fun forgetAskedGenre(uri: Uri, stamp: FileStamp): Boolean {
        if (recall(uri, stamp).genre.state != FieldState.Asked) return false
        change(uri, stamp) { GenreMoodRecalled(Field(), it.mood) }
        return true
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

    /**
     * Every song whose genre MusicBrainz gave and the file does not hold yet, with the file it is
     * remembered for (SPEC-suggestions 3, genre-mood-11).
     */
    fun foundFromMusicBrainz(): Map<Uri, FileStamp> =
        db.readableDatabase
            .rawQuery(
                "SELECT uri, size, date_modified, generation_modified FROM $TABLE " +
                    "WHERE genre_outcome = ? AND genre_source = ?",
                arrayOf(FieldState.Found.column, GenreSource.MUSICBRAINZ.column),
            )
            .use { rows ->
                buildMap {
                    while (rows.moveToNext()) {
                        put(
                            Uri.parse(rows.getString(0)),
                            FileStamp(rows.getLong(1), rows.getLong(2), rows.getLong(3)),
                        )
                    }
                }
            }

    /** Forgets [uri] (Retry). */
    fun forget(uri: Uri) {
        db.writableDatabase.delete(TABLE, "uri = ?", arrayOf(uri.toString()))
    }

    private fun Field.written() =
        if (state == FieldState.Found) copy(state = FieldState.Written) else this

    private fun change(uri: Uri, stamp: FileStamp, to: (GenreMoodRecalled) -> GenreMoodRecalled) {
        db.writableDatabase.transaction {
            val before = recall(uri, stamp)
            val now = to(before)
            if (now == before) return@transaction
            val row = ContentValues()
            row.put("uri", uri.toString())
            row.put(stamp)
            row.put("genre_outcome", now.genre.state.column)
            row.put("genres", now.genre.values.takeIf { it.isNotEmpty() }?.joinToString(JOIN))
            row.put("genre_source", now.genre.source?.column)
            row.put("mood_outcome", now.mood.state.column)
            row.put("moods", now.mood.values.takeIf { it.isNotEmpty() }?.joinToString(JOIN))
            insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    private fun SQLiteDatabase.recall(uri: Uri, stamp: FileStamp): GenreMoodRecalled =
        rawQuery(
                "SELECT genre_outcome, genres, genre_source, mood_outcome, moods " +
                    "FROM $TABLE WHERE uri = ? AND $SAME_FILE",
                arrayOf(uri.toString()) + stamp.args(),
            )
            .use {
                if (!it.moveToFirst()) {
                    GenreMoodRecalled()
                } else {
                    GenreMoodRecalled(
                        Field(
                            state(it.getString(0)),
                            split(it.getString(1)),
                            GenreSource.entries.firstOrNull { s -> s.column == it.getString(2) },
                        ),
                        Field(state(it.getString(3)), split(it.getString(4))),
                    )
                }
            }

    private fun state(column: String) =
        FieldState.entries.firstOrNull { it.column == column } ?: FieldState.NotYet

    private fun split(text: String?) = text?.split(JOIN)?.filter { it.isNotEmpty() } ?: emptyList()

    private fun ContentValues.put(stamp: FileStamp) {
        put("size", stamp.size)
        put("date_modified", stamp.dateModified)
        put("generation_modified", stamp.generationModified)
    }

    private fun FileStamp.args() =
        arrayOf(size.toString(), dateModified.toString(), generationModified.toString())

    private companion object {
        const val TABLE = "genre_mood"
        const val SAME_FILE = "size = ? AND date_modified = ? AND generation_modified = ?"
        const val JOIN = "; "
    }
}
