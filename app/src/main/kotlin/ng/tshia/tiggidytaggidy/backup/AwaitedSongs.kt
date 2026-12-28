package ng.tshia.tiggidytaggidy.backup

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import org.json.JSONObject

/** The songs of a backup that are not on the phone yet (SPEC-backup 10). */
class AwaitedSongs(private val db: QueueDatabase) {

    /** Keeps [songs] in the place of those that waited before. */
    fun replace(songs: List<BackupSong>) {
        db.writableDatabase.delete(TABLE, null, null)
        for (song in songs) {
            val row = ContentValues()
            row.put("name", song.name)
            row.put("size", song.size)
            row.put("song", BackupCodec.songJson(song).toString())
            db.writableDatabase.insertOrThrow(TABLE, null, row)
        }
    }

    /** The file names of the songs that wait, in alphabetical order. */
    fun names(): List<String> =
        db.readableDatabase
            .rawQuery("SELECT name FROM $TABLE ORDER BY name COLLATE NOCASE", null)
            .use { rows -> buildList { while (rows.moveToNext()) add(rows.getString(0)) } }

    /**
     * [song], which the queue does not know, arrived with [stamp]: when a waiting one is it (by the
     * same rule as when restoring), what the backup says is applied and it waits no longer. On [w],
     * inside the transaction that queues the song.
     */
    fun arrived(w: SQLiteDatabase, song: Song, stamp: FileStamp) {
        val near = candidates(w, song, stamp)
        if (near.isEmpty()) return
        val file =
            PhoneFile(song.uri, song.relativePath, song.displayName, song.durationMs, stamp)
        val found = findSongs(near.values.toList(), listOf(file)).found.keys.singleOrNull() ?: return
        // No turn has a song that was never queued: nothing to remember for the end of one.
        SongDecisions(db).apply(found, song.uri, stamp)
        val id = near.entries.first { it.value === found }.key
        w.delete(TABLE, "id = ?", arrayOf("$id"))
    }

    private fun candidates(w: SQLiteDatabase, song: Song, stamp: FileStamp): Map<Long, BackupSong> =
        w.rawQuery(
                "SELECT id, song FROM $TABLE WHERE name = ? OR size = CAST(? AS INTEGER)",
                arrayOf(song.displayName, "${stamp.size}"),
            )
            .use { rows ->
                buildMap {
                    while (rows.moveToNext()) {
                        put(rows.getLong(0), BackupCodec.songOf(JSONObject(rows.getString(1))))
                    }
                }
            }

    private companion object {
        const val TABLE = "restore_waiting"
    }
}
