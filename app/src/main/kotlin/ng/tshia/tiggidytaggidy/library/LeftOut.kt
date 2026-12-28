package ng.tshia.tiggidytaggidy.library

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.database.sqlite.transaction

/** A song left out by itself, with the [title] and [artist] it had then. */
data class LeftOutSong(val uri: Uri, val title: String, val artist: String?)

/**
 * The folders and songs the owner left out (SPEC-leave-out). They are outside the app's scope, like
 * a file outside `Music/` and `Download/`: [SongQueue.enqueue] asks [holds] inside its transaction,
 * and leaving out takes the queue's rows with it in one, so no refresh going on at the same time
 * brings a song back. A folder is its `RELATIVE_PATH` (`Music/Books/`) and holds the folders in it.
 */
class LeftOut(private val db: QueueDatabase) {

    /** The folders left out, by path. */
    fun folders(): List<String> =
        db.readableDatabase
            .rawQuery("SELECT key FROM $TABLE WHERE kind = ? ORDER BY key", arrayOf(FOLDER))
            .use { rows -> buildList { while (rows.moveToNext()) add(rows.getString(0)) } }

    /** The songs left out by themselves, by title. */
    fun songs(): List<LeftOutSong> =
        db.readableDatabase
            .rawQuery(
                "SELECT key, title, artist FROM $TABLE WHERE kind = ? " +
                    "ORDER BY title COLLATE NOCASE, key",
                arrayOf(SONG),
            )
            .use { rows ->
                buildList {
                    while (rows.moveToNext()) {
                        add(
                            LeftOutSong(
                                Uri.parse(rows.getString(0)),
                                rows.getString(1).orEmpty(),
                                rows.getString(2),
                            ),
                        )
                    }
                }
            }

    /** Whether the song at [uri] in the folder [relativePath] is left out. */
    fun holds(uri: Uri, relativePath: String): Boolean =
        holdsIn(db.readableDatabase, uri, relativePath)

    /**
     * The song at [uri] as [media] has it now when it is left out, whom the queue no longer knows
     * (SPEC-leave-out 5); null for every other song, and for one that is gone.
     */
    fun songOf(uri: Uri, media: MediaSource): Song? =
        media.song(uri)?.takeIf { holds(uri, it.relativePath) }

    /** Leaves the folder [path] out; the URIs of the queue's songs that left with it. */
    fun leaveOutFolder(path: String): List<Uri> {
        require(path.endsWith("/")) { "a folder's path ends with a slash" }
        return leaveOut(FOLDER, path, null, null) { row -> row.relativePath.startsWith(path) }
    }

    /** Leaves [song] out; the URIs of the queue's songs that left with it (one, or none). */
    fun leaveOutSong(song: LeftOutSong): List<Uri> =
        leaveOut(SONG, song.uri.toString(), song.title, song.artist) { it.uri == song.uri }

    /** Takes the folder [path] back in; its songs come with the next [MediaIndex.readAgain]. */
    fun takeInFolder(path: String) = takeIn(FOLDER, path)

    /** Takes the song at [uri] back in; it comes with the next [MediaIndex.readAgain]. */
    fun takeInSong(uri: Uri) = takeIn(SONG, uri.toString())

    private fun leaveOut(
        kind: String,
        key: String,
        title: String?,
        artist: String?,
        goes: (Placed) -> Boolean,
    ): List<Uri> =
        db.writableDatabase.transaction {
            val row = ContentValues()
            row.put("kind", kind)
            row.put("key", key)
            row.put("title", title)
            row.put("artist", artist)
            insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_REPLACE)
            val gone = placed(this).filter(goes)
            for (song in gone) {
                val uri = arrayOf(song.uri.toString())
                delete("songs", "uri = ?", uri)
                delete("pipeline", "uri = ?", uri)
            }
            gone.map { it.uri }
        }

    private fun takeIn(kind: String, key: String) {
        db.writableDatabase.transaction {
            if (delete(TABLE, "kind = ? AND key = ?", arrayOf(kind, key)) > 0) {
                // The rows below a volume's generation are seen only when it is read in full.
                execSQL("UPDATE generations SET reread = reread + 1")
            }
        }
    }

    private class Placed(val uri: Uri, val relativePath: String)

    private fun placed(from: SQLiteDatabase): List<Placed> =
        from.rawQuery("SELECT uri, relative_path FROM songs", null).use { rows ->
            buildList {
                while (rows.moveToNext()) {
                    add(Placed(Uri.parse(rows.getString(0)), rows.getString(1).orEmpty()))
                }
            }
        }

    companion object {
        private const val TABLE = "left_out"
        private const val FOLDER = "folder"
        private const val SONG = "song"

        /** [holds] on [from], for a caller that asks inside its own transaction. */
        internal fun holdsIn(from: SQLiteDatabase, uri: Uri, relativePath: String): Boolean =
            from
                .rawQuery(
                    // substr, not LIKE: "_" and "%" are letters of a folder's name.
                    "SELECT 1 FROM $TABLE WHERE (kind = ? AND key = ?) " +
                        "OR (kind = ? AND substr(?, 1, length(key)) = key) LIMIT 1",
                    arrayOf(SONG, uri.toString(), FOLDER, relativePath),
                )
                .use { it.moveToFirst() }
    }
}
