package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import ng.tshia.tiggidytaggidy.tempo.Heard
import ng.tshia.tiggidytaggidy.tempo.TempoMemory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Versions 15 and 16 of the database: the table `genre_mood` (SPEC-genre-mood 11) and the names the
 * owner kept (SPEC-names 8) in release 5, the tables `quality_check` (SPEC-quality-check 1, 5) and
 * `covers_found` (SPEC-cover 13) in release 6, added to a database that has songs in it.
 */
@RunWith(RobolectricTestRunner::class)
class QueueDatabaseUpgradeTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "upgrade-test-${System.nanoTime()}.db"
    private var db = QueueDatabase(context, name)
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val stamp = FileStamp(1, 2, 3)

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(name)
    }

    /** The columns of [table] with their types and whether they may be null, in their order. */
    private fun columns(db: QueueDatabase, table: String): List<String> =
        db.readableDatabase.rawQuery("PRAGMA table_info($table)", null).use { rows ->
            generateSequence { if (rows.moveToNext()) rows else null }
                .map {
                    "${it.getString(1)} ${it.getString(2)} notnull=${it.getInt(3)} pk=${it.getInt(5)}"
                }
                .toList()
        }

    @Test
    fun aNewDatabaseHasTheTablesOfVersionSixteen() {
        assertEquals(16, db.readableDatabase.version)
        assertEquals(
            listOf(
                "uri TEXT notnull=0 pk=1",
                "size INTEGER notnull=1 pk=0",
                "date_modified INTEGER notnull=1 pk=0",
                "generation_modified INTEGER notnull=1 pk=0",
                "genre_outcome TEXT notnull=1 pk=0",
                "genres TEXT notnull=0 pk=0",
                "genre_source TEXT notnull=0 pk=0",
                "mood_outcome TEXT notnull=1 pk=0",
                "moods TEXT notnull=0 pk=0",
            ),
            columns(db, "genre_mood"),
        )
        assertEquals(
            listOf(
                "uri TEXT notnull=0 pk=1",
                "title TEXT notnull=1 pk=0",
                "artist TEXT notnull=1 pk=0",
            ),
            columns(db, "names_kept"),
        )
        assertEquals(
            listOf(
                "uri TEXT notnull=0 pk=1",
                "size INTEGER notnull=1 pk=0",
                "date_modified INTEGER notnull=1 pk=0",
                "generation_modified INTEGER notnull=1 pk=0",
                "cutoff_hz INTEGER notnull=0 pk=0",
                "damaged INTEGER notnull=1 pk=0",
                "unreadable INTEGER notnull=1 pk=0",
                "unsupported INTEGER notnull=1 pk=0",
            ),
            columns(db, "quality_check"),
        )
        assertEquals(
            listOf(
                "uri TEXT notnull=1 pk=1",
                "position INTEGER notnull=1 pk=2",
                "size INTEGER notnull=1 pk=0",
                "date_modified INTEGER notnull=1 pk=0",
                "generation_modified INTEGER notnull=1 pk=0",
                "kind TEXT notnull=1 pk=0",
                "title TEXT notnull=0 pk=0",
                "year INTEGER notnull=0 pk=0",
                "compilation INTEGER notnull=1 pk=0",
                "path TEXT notnull=0 pk=0",
                "hash INTEGER notnull=0 pk=0",
                "width INTEGER notnull=0 pk=0",
                "height INTEGER notnull=0 pk=0",
                "thumbnail TEXT notnull=1 pk=0",
            ),
            columns(db, "covers_found"),
        )
    }

    private fun count(table: String): Long =
        db.readableDatabase.rawQuery("SELECT COUNT(*) FROM $table", null).use {
            it.moveToFirst()
            it.getLong(0)
        }

    @Test
    fun theUpgradeFromVersionFifteenKeepsEveryRowAndAddsBothTablesEmpty() {
        val fresh = listOf("quality_check", "covers_found").associateWith { columns(db, it) }
        SongQueue(db)
            .enqueue("external", listOf(Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)), 7)
        TempoMemory(db).remember(uri, stamp, Heard.Measured(98.0))
        val w = db.writableDatabase
        w.execSQL(
            "INSERT INTO genre_mood VALUES ('$uri', 1, 2, 3, 'done', 'Rock', 'heard', 'none', NULL)",
        )
        w.execSQL("INSERT INTO names_kept VALUES ('$uri', 'T', 'A')")
        val before =
            listOf("songs", "tempo", "genre_mood", "names_kept", "song_index", "identity", "cover")
                .filter { t ->
                    w.rawQuery("SELECT 1 FROM sqlite_master WHERE name = ?", arrayOf(t)).use {
                        it.count > 0
                    }
                }
                .associateWith { count(it) }
        w.execSQL("DROP TABLE quality_check")
        w.execSQL("DROP TABLE covers_found")
        w.version = 15
        db.close()

        db = QueueDatabase(context, name)
        assertEquals(16, db.readableDatabase.version)
        assertEquals(before, before.keys.associateWith { count(it) })
        assertEquals(1L, count("genre_mood"))
        assertEquals(1L, count("names_kept"))
        assertEquals(Heard.Measured(98.0), TempoMemory(db).recall(uri, stamp).heard)
        assertEquals(0L, count("quality_check"))
        assertEquals(0L, count("covers_found"))
        for ((table, expected) in fresh) assertEquals(table, expected, columns(db, table))
    }

    @Test
    fun theUpgradeFromVersionFourteenKeepsTheSongsAndAddsBothTables() {
        val fresh = listOf("genre_mood", "names_kept").associateWith { columns(db, it) }
        SongQueue(db)
            .enqueue("external", listOf(Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)), 7)
        TempoMemory(db).remember(uri, stamp, Heard.Measured(98.0))
        db.writableDatabase.execSQL("DROP TABLE IF EXISTS genre_mood")
        db.writableDatabase.execSQL("DROP TABLE IF EXISTS names_kept")
        db.writableDatabase.execSQL("DROP TABLE IF EXISTS quality_check")
        db.writableDatabase.execSQL("DROP TABLE IF EXISTS covers_found")
        db.writableDatabase.version = 14
        db.close()

        db = QueueDatabase(context, name)
        assertEquals(16, db.readableDatabase.version)
        assertEquals(listOf(uri), SongQueue(db).all().map { it.uri })
        assertEquals(Heard.Measured(98.0), TempoMemory(db).recall(uri, stamp).heard)
        for ((table, expected) in fresh) assertEquals(table, expected, columns(db, table))
    }
}
