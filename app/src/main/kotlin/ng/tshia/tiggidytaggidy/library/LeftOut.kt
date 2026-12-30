package ng.tshia.tiggidytaggidy.library

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.database.sqlite.transaction

/** A song left out by itself, with the [title] and [artist] it had then. */
data class LeftOutSong(val uri: Uri, val title: String, val artist: String?)

/**
 * The folders and songs the owner left out (SPEC-leave-out), and the folders taken in inside a
 * left-out one (SPEC-folders): the nearest folder he decided about wins. They are outside the app's
 * scope, like a file outside `Music/` and `Download/`: [SongQueue.enqueue] asks [holds] inside its
 * transaction, and leaving out takes the queue's rows with it in one, so no refresh going on at the
 * same time brings a song back. A folder is its `RELATIVE_PATH` (`Music/Books/`) and holds the
 * folders in it. The same folder is never both left out and taken in.
 */
class LeftOut(private val db: QueueDatabase) {

    /** The folders left out, by path. */
    fun folders(): List<String> = keys(FOLDER)

    /** The folders taken in, by path. */
    fun taken(): List<String> = keys(TAKEN)

    /** Everything decided about folders. */
    fun choices(): FolderChoices =
        db.readableDatabase
            .rawQuery(
                "SELECT kind, key FROM $TABLE WHERE kind IN (?, ?)",
                arrayOf(FOLDER, TAKEN),
            )
            .use { rows ->
                val found = buildList {
                    while (rows.moveToNext()) add(rows.getString(0) to rows.getString(1))
                }
                val (out, taken) = found.partition { (kind, _) -> kind == FOLDER }
                FolderChoices(out.map { it.second }.toSet(), taken.map { it.second }.toSet())
            }

    private fun keys(kind: String): List<String> =
        db.readableDatabase
            .rawQuery("SELECT key FROM $TABLE WHERE kind = ? ORDER BY key", arrayOf(kind))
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

    /**
     * Leaves the folder [path] out, but for the folders taken in inside it; the URIs of the queue's
     * songs that left with it.
     */
    fun leaveOutFolder(path: String): List<Uri> {
        requireFolder(path)
        return db.writableDatabase.transaction {
            delete(TABLE, "kind = ? AND key = ?", arrayOf(TAKEN, path))
            put(this, FOLDER, path)
            dropHeld(this) { it.relativePath.startsWith(path) }
        }
    }

    /** Leaves [song] out; the URIs of the queue's songs that left with it (one, or none). */
    fun leaveOutSong(song: LeftOutSong): List<Uri> =
        db.writableDatabase.transaction {
            put(this, SONG, song.uri.toString(), song.title, song.artist)
            dropHeld(this) { it.uri == song.uri }
        }

    /**
     * The folders [paths] and everything in them are left out from now on, in one transaction
     * (SPEC-folders 5): what was taken in inside them goes, and one left out inside them stays
     * kept. Returns the URIs of the queue's songs that left.
     */
    fun settleOut(paths: Collection<String>): List<Uri> {
        paths.forEach(::requireFolder)
        return db.writableDatabase.transaction {
            for (path in paths) {
                deleteIn(this, TAKEN, path)
                if (!holdsFolder(this, path)) put(this, FOLDER, path)
            }
            dropHeld(this) { song -> paths.any(song.relativePath::startsWith) }
        }
    }

    /**
     * The app works on the folders [paths] and everything in them from now on, in one transaction
     * (SPEC-folders 5): every decision inside them goes. Their songs come with the next
     * [MediaIndex.readAgain].
     */
    fun settleIn(paths: Collection<String>) {
        paths.forEach(::requireFolder)
        db.writableDatabase.transaction {
            for (path in paths) {
                deleteIn(this, FOLDER, path)
                deleteIn(this, TAKEN, path)
                if (holdsFolder(this, path)) put(this, TAKEN, path)
            }
            markReread(this)
        }
    }

    /**
     * Keeps that the folder [path] is taken in, whatever holds around it; does nothing for one that
     * is left out itself. Its songs come with the next [MediaIndex.readAgain].
     */
    fun keepTaken(path: String) {
        requireFolder(path)
        db.writableDatabase.transaction {
            if (path !in folders()) {
                put(this, TAKEN, path)
                markReread(this)
            }
        }
    }

    /**
     * Forgets that the folder [path] was taken in; the URIs of the queue's songs that left with
     * that, because a folder around it is left out.
     */
    fun forgetTaken(path: String): List<Uri> =
        db.writableDatabase.transaction {
            delete(TABLE, "kind = ? AND key = ?", arrayOf(TAKEN, path))
            dropHeld(this) { it.relativePath.startsWith(path) }
        }

    /** Takes the folder [path] back in; its songs come with the next [MediaIndex.readAgain]. */
    fun takeInFolder(path: String) = takeIn(FOLDER, path)

    /** Takes the song at [uri] back in; it comes with the next [MediaIndex.readAgain]. */
    fun takeInSong(uri: Uri) = takeIn(SONG, uri.toString())

    private fun requireFolder(path: String) =
        require(path.endsWith("/")) { "a folder's path ends with a slash" }

    private fun put(
        to: SQLiteDatabase,
        kind: String,
        key: String,
        title: String? = null,
        artist: String? = null,
    ) {
        val row = ContentValues()
        row.put("kind", kind)
        row.put("key", key)
        row.put("title", title)
        row.put("artist", artist)
        to.insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Deletes what was said as [kind] about [path] and the folders in it. */
    private fun deleteIn(from: SQLiteDatabase, kind: String, path: String) {
        // substr, not LIKE, as in [holdsIn].
        from.delete(TABLE, "kind = ? AND substr(key, 1, length(?)) = ?", arrayOf(kind, path, path))
    }

    /**
     * Takes the songs among those that [may] have been left out just now out of the queue and of
     * `pipeline`'s memory, when they are; their URIs.
     */
    private fun dropHeld(from: SQLiteDatabase, may: (Placed) -> Boolean): List<Uri> {
        val gone = placed(from).filter { may(it) && holdsIn(from, it.uri, it.relativePath) }
        for (song in gone) {
            val uri = arrayOf(song.uri.toString())
            from.delete("songs", "uri = ?", uri)
            from.delete("pipeline", "uri = ?", uri)
        }
        return gone.map { it.uri }
    }

    private fun takeIn(kind: String, key: String) {
        db.writableDatabase.transaction {
            if (delete(TABLE, "kind = ? AND key = ?", arrayOf(kind, key)) > 0) markReread(this)
        }
    }

    /** The rows below a volume's generation are seen only when it is read in full. */
    private fun markReread(on: SQLiteDatabase) {
        on.execSQL("UPDATE generations SET reread = reread + 1")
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
        private const val TAKEN = "folder_in"
        private const val SONG = "song"

        /** [holds] on [from], for a caller that asks inside its own transaction. */
        internal fun holdsIn(from: SQLiteDatabase, uri: Uri, relativePath: String): Boolean =
            from
                .rawQuery(
                    "SELECT 1 FROM $TABLE WHERE kind = ? AND key = ?",
                    arrayOf(SONG, uri.toString()),
                )
                .use { it.moveToFirst() } || holdsFolder(from, relativePath)

        /** Whether the nearest folder decided about, [path] or one around it, is left out. */
        private fun holdsFolder(from: SQLiteDatabase, path: String): Boolean =
            from
                .rawQuery(
                    // substr, not LIKE: "_" and "%" are letters of a folder's name.
                    "SELECT kind FROM $TABLE WHERE kind IN (?, ?) " +
                        "AND substr(?, 1, length(key)) = key ORDER BY length(key) DESC LIMIT 1",
                    arrayOf(FOLDER, TAKEN, path),
                )
                .use { it.moveToFirst() && it.getString(0) == FOLDER }
    }
}
