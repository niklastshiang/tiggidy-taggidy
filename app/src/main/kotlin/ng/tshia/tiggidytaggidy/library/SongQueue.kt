package ng.tshia.tiggidytaggidy.library

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.database.sqlite.transaction

/** Where a queued song came from. */
enum class Origin {
    BACKLOG,
    NEW,
}

/** Progress of a song through the pipeline. */
enum class QueueState {
    QUEUED,
    DONE,
    SKIPPED,
}

/** The persistent song queue: new songs first, then the backlog (SPEC-library). */
class SongQueue(private val db: QueueDatabase) {

    /** The generation stored for [volume], or null when it was never filled. */
    fun storedGeneration(volume: String): Long? =
        db.readableDatabase
            .rawQuery("SELECT generation FROM generations WHERE volume = ?", arrayOf(volume))
            .use { if (it.moveToFirst()) it.getLong(0) else null }

    /**
     * Queues [songs] of [volume] and moves the stored generation to [newGeneration], in one
     * transaction. The first fill is all backlog; on later fills every song whose URI is unknown is
     * new, whatever its generationAdded (a download that was pending in an earlier run). A known
     * URI whose song is done is queued again, its origin kept: its file changed, and `pipeline`
     * looks at it once more (SPEC-library, "A known song whose file changed"). Queued and skipped
     * songs stay as they are.
     */
    fun enqueue(volume: String, songs: List<Song>, newGeneration: Long) {
        db.writableDatabase.transaction {
            val stored = storedGeneration(volume)
            val origin = if (stored == null) Origin.BACKLOG else Origin.NEW
            for (song in songs) insert(this, volume, song, origin)
            val row = ContentValues()
            row.put("volume", volume)
            row.put("generation", newGeneration)
            insertWithOnConflict("generations", null, row, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    /**
     * Up to [limit] queued songs: all new before any backlog, oldest generation first; without
     * [includeBacklog], new songs only (SPEC-library-existing-songs, 1).
     */
    fun next(limit: Int, includeBacklog: Boolean = true): List<Song> =
        db.readableDatabase
            .rawQuery(
                """
                SELECT uri, relative_path, display_name, mime_type, duration_ms, generation_added
                FROM songs WHERE state = ? AND (origin = ? OR ? = '1')
                ORDER BY CASE origin WHEN ? THEN 0 ELSE 1 END, generation_added, uri
                LIMIT ?
                """
                    .trimIndent(),
                arrayOf(
                    QueueState.QUEUED.name,
                    Origin.NEW.name,
                    if (includeBacklog) "1" else "0",
                    Origin.NEW.name,
                    limit.toString(),
                ),
            )
            .use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            Song(
                                Uri.parse(cursor.getString(0)),
                                cursor.getString(1),
                                cursor.getString(2),
                                cursor.getString(3),
                                cursor.getLong(4),
                                cursor.getLong(5),
                            ),
                        )
                    }
                }
            }

    /** Every song the queue holds, in any state: the in-scope songs the app knows of. */
    fun all(): List<Song> =
        db.readableDatabase
            .rawQuery(
                """
                SELECT uri, relative_path, display_name, mime_type, duration_ms, generation_added
                FROM songs ORDER BY generation_added, uri
                """
                    .trimIndent(),
                null,
            )
            .use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            Song(
                                Uri.parse(cursor.getString(0)),
                                cursor.getString(1),
                                cursor.getString(2),
                                cursor.getString(3),
                                cursor.getLong(4),
                                cursor.getLong(5),
                            ),
                        )
                    }
                }
            }

    /** Marks [song] as processed. */
    fun markDone(song: Song) = setState(song, QueueState.DONE)

    /** Marks [song] as skipped. */
    fun markSkipped(song: Song) = setState(song, QueueState.SKIPPED)

    /**
     * Deletes [song] from the queue, and `pipeline`'s memory of it; its state and origin then read
     * as null.
     */
    fun remove(song: Song) {
        val uri = arrayOf(song.uri.toString())
        db.writableDatabase.transaction {
            delete("songs", "uri = ?", uri)
            delete("pipeline", "uri = ?", uri)
        }
    }

    /**
     * Drops `pipeline`'s memory rows of songs the queue does not know (left by songs that went
     * before the memory left with them). The two share the database, not their classes.
     */
    fun forgetOrphanedMemory() {
        db.writableDatabase.execSQL("DELETE FROM pipeline WHERE uri NOT IN (SELECT uri FROM songs)")
    }

    /** Puts [song] back in the queue; its origin stays. */
    fun requeue(song: Song) = setState(song, QueueState.QUEUED)

    /** Puts every skipped song back in the queue. */
    fun requeueSkipped() {
        val row = ContentValues()
        row.put("state", QueueState.QUEUED.name)
        db.writableDatabase.update("songs", row, "state = ?", arrayOf(QueueState.SKIPPED.name))
    }

    /** The state of [song], or null when it is unknown. */
    fun state(song: Song): QueueState? = column(song, "state")?.let(QueueState::valueOf)

    /** The origin of [song], or null when it is unknown. */
    fun origin(song: Song): Origin? = column(song, "origin")?.let(Origin::valueOf)

    /** The URIs of the songs waiting in the queue (the app marks them "queued"). */
    fun queuedUris(): Set<Uri> =
        db.readableDatabase
            .rawQuery("SELECT uri FROM songs WHERE state = ?", arrayOf(QueueState.QUEUED.name))
            .use { cursor ->
                buildSet { while (cursor.moveToNext()) add(Uri.parse(cursor.getString(0))) }
            }

    /** Number of songs waiting in the queue. */
    fun queuedCount(): Int =
        db.readableDatabase
            .rawQuery("SELECT COUNT(*) FROM songs WHERE state = ?", arrayOf(QueueState.QUEUED.name))
            .use {
                it.moveToFirst()
                it.getInt(0)
            }

    private fun insert(writable: SQLiteDatabase, volume: String, song: Song, origin: Origin) {
        val row = ContentValues()
        row.put("uri", song.uri.toString())
        row.put("volume", volume)
        row.put("relative_path", song.relativePath)
        row.put("display_name", song.displayName)
        row.put("mime_type", song.mimeType)
        row.put("duration_ms", song.durationMs)
        row.put("generation_added", song.generationAdded)
        row.put("origin", origin.name)
        row.put("state", QueueState.QUEUED.name)
        val inserted =
            writable.insertWithOnConflict("songs", null, row, SQLiteDatabase.CONFLICT_IGNORE)
        if (inserted == -1L) {
            val again = ContentValues()
            again.put("state", QueueState.QUEUED.name)
            writable.update(
                "songs",
                again,
                "uri = ? AND state = ?",
                arrayOf(song.uri.toString(), QueueState.DONE.name),
            )
        }
    }

    private fun setState(song: Song, state: QueueState) {
        val row = ContentValues()
        row.put("state", state.name)
        db.writableDatabase.update("songs", row, "uri = ?", arrayOf(song.uri.toString()))
    }

    private fun column(song: Song, name: String): String? =
        db.readableDatabase
            .rawQuery("SELECT $name FROM songs WHERE uri = ?", arrayOf(song.uri.toString()))
            .use { if (it.moveToFirst()) it.getString(0) else null }
}
