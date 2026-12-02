package ng.tshia.tiggidytaggidy.pipeline

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.database.sqlite.transaction
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song

/** A song waiting for alignment: the song as queued, the file it was read as, and the text. */
data class WaitingSong(val song: Song, val stamp: FileStamp, val text: String)

/**
 * What `pipeline` remembers per song (SPEC-pipeline, *Memory*), in the queue's database. An entry
 * holds for the file as it was ([FileStamp]); a changed file reads as [Memory.New].
 */
class PipelineMemory(private val db: QueueDatabase) {

    /** What is remembered for [uri] as the file is now ([stamp]). */
    fun recall(uri: Uri, stamp: FileStamp): Memory =
        db.readableDatabase
            .rawQuery(
                """
                SELECT outcome, misses, last_day, text FROM pipeline
                WHERE uri = ? AND size = ? AND date_modified = ? AND generation_modified = ?
                """
                    .trimIndent(),
                arrayOf(
                    uri.toString(),
                    stamp.size.toString(),
                    stamp.dateModified.toString(),
                    stamp.generationModified.toString(),
                ),
            )
            .use { if (it.moveToFirst()) it.toMemory() else Memory.New }

    /** Remembers [memory] for [uri] as the file is ([stamp]); [Memory.New] forgets the song. */
    fun remember(uri: Uri, stamp: FileStamp, memory: Memory) {
        db.writableDatabase.transaction {
            if (memory is Memory.New) {
                delete(TABLE, "uri = ?", arrayOf(uri.toString()))
                return@transaction
            }
            val row = ContentValues()
            row.put("uri", uri.toString())
            row.put("size", stamp.size)
            row.put("date_modified", stamp.dateModified)
            row.put("generation_modified", stamp.generationModified)
            row.put("outcome", memory.outcome())
            if (memory is Memory.NoLyrics) {
                row.put("misses", memory.misses.toLong())
                row.put("last_day", memory.lastDay)
            }
            if (memory is Memory.Waiting) {
                row.put("text", memory.text)
                row.put("since", nextSince(this))
            }
            insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    /**
     * Forgets what is remembered for [uri] (Retry, SPEC-pipeline "For app-shell"): the next run
     * treats the song as new. A waiting text goes too.
     */
    fun forget(uri: Uri) {
        db.writableDatabase.delete(TABLE, "uri = ?", arrayOf(uri.toString()))
    }

    /**
     * The songs waiting for alignment: new songs before existing ones, each the longest waiting
     * first; without [includeBacklog] new songs only (SPEC-pipeline, "For app-shell").
     */
    fun waiting(includeBacklog: Boolean = true): List<WaitingSong> =
        db.readableDatabase
            .rawQuery(
                """
                SELECT s.uri, s.relative_path, s.display_name, s.mime_type, s.duration_ms,
                       s.generation_added, p.size, p.date_modified, p.generation_modified, p.text
                FROM pipeline p JOIN songs s ON s.uri = p.uri
                WHERE p.outcome = ? AND (s.origin = ? OR ? = '1')
                ORDER BY CASE s.origin WHEN ? THEN 0 ELSE 1 END, p.since, p.uri
                """
                    .trimIndent(),
                arrayOf(
                    WAITING,
                    Origin.NEW.name,
                    if (includeBacklog) "1" else "0",
                    Origin.NEW.name,
                ),
            )
            .use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val song =
                            Song(
                                Uri.parse(cursor.getString(0)),
                                cursor.getString(1),
                                cursor.getString(2),
                                cursor.getString(3),
                                cursor.getLong(4),
                                cursor.getLong(5),
                            )
                        val stamp =
                            FileStamp(cursor.getLong(6), cursor.getLong(7), cursor.getLong(8))
                        add(WaitingSong(song, stamp, cursor.getString(9)))
                    }
                }
            }

    private fun nextSince(writable: SQLiteDatabase): Long =
        writable.rawQuery("SELECT COALESCE(MAX(since), 0) + 1 FROM $TABLE", null).use {
            it.moveToFirst()
            it.getLong(0)
        }

    private fun android.database.Cursor.toMemory(): Memory =
        when (getString(0)) {
            NO_LYRICS -> Memory.NoLyrics(getLong(1).toUInt(), getLong(2))
            WAITING -> Memory.Waiting(getString(3))
            else -> Memory.Failed
        }

    private fun Memory.outcome(): String =
        when (this) {
            is Memory.NoLyrics -> NO_LYRICS
            is Memory.Waiting -> WAITING
            else -> FAILED
        }

    private companion object {
        const val TABLE = "pipeline"
        const val NO_LYRICS = "no_lyrics"
        const val WAITING = "waiting"
        const val FAILED = "failed"
    }
}
