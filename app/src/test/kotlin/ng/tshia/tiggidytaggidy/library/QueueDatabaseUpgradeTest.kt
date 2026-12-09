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
 * Version 15 of the database (release 5): the table `genre_mood` (SPEC-genre-mood 11) and the names
 * the owner kept (SPEC-names 8), added to a database that has songs in it.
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
    fun aNewDatabaseHasTheTablesOfVersionFifteen() {
        assertEquals(15, db.readableDatabase.version)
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
    }

    @Test
    fun theUpgradeFromVersionFourteenKeepsTheSongsAndAddsBothTables() {
        val fresh = listOf("genre_mood", "names_kept").associateWith { columns(db, it) }
        SongQueue(db)
            .enqueue("external", listOf(Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)), 7)
        TempoMemory(db).remember(uri, stamp, Heard.Measured(98.0))
        db.writableDatabase.execSQL("DROP TABLE IF EXISTS genre_mood")
        db.writableDatabase.execSQL("DROP TABLE IF EXISTS names_kept")
        db.writableDatabase.version = 14
        db.close()

        db = QueueDatabase(context, name)
        assertEquals(15, db.readableDatabase.version)
        assertEquals(listOf(uri), SongQueue(db).all().map { it.uri })
        assertEquals(Heard.Measured(98.0), TempoMemory(db).recall(uri, stamp).heard)
        for ((table, expected) in fresh) assertEquals(table, expected, columns(db, table))
    }
}
