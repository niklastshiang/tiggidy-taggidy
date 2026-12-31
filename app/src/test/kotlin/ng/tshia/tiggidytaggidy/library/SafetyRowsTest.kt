package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SafetyRowsTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "safety-test-${System.nanoTime()}.db"
    private var db = QueueDatabase(context, name)
    private val stamp = FileStamp(1_000, 1_700_000_000, 42)
    private val uri = Uri.parse("content://media/external/audio/media/7")

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    @Test
    fun aRowIsKeptWithTheStampAtReadingAndIsDeletedByItsId() {
        val rows = SafetyRows(db) { 5L }
        val first = rows.begin(uri, "a.copy", stamp)
        val second = rows.begin(uri, "b.copy", stamp.copy(size = 5))
        assertEquals(
            listOf(
                SafetyRow(first, uri, "a.copy", stamp, SafetyRows.WRITING),
                SafetyRow(second, uri, "b.copy", stamp.copy(size = 5), SafetyRows.WRITING),
            ),
            rows.writing(),
        )
        assertEquals(setOf("a.copy", "b.copy"), rows.copyNames())
        rows.delete(first)
        assertEquals(listOf(second), rows.writing().map { it.id })
    }

    @Test
    fun onlyRowsOfWritesThatHaveNotEndedAreListedAsWriting() {
        val rows = SafetyRows(db)
        val id = rows.begin(uri, "a.copy", stamp)
        // Release 2's undo keeps copies under another state; the restore must not touch those.
        db.writableDatabase.execSQL("UPDATE safety SET state = 'kept' WHERE id = $id")
        assertEquals(emptyList<SafetyRow>(), rows.writing())
        assertEquals(setOf("a.copy"), rows.copyNames())
    }

    @Test
    fun aRowKeepsTheChecksumOfTheFileBeforeAndLearnsTheOneAfter() {
        val rows = SafetyRows(db) { 5L }
        val id = rows.begin(uri, "a.copy", stamp, shaBefore = "aa")
        assertEquals(
            SafetyRow(id, uri, "a.copy", stamp, SafetyRows.WRITING, "aa", null),
            rows.writing().single(),
        )
        rows.setAfter(id, "bb")
        assertEquals("bb", rows.writing().single().shaAfter)
        val both = rows.begin(uri, "b.copy", stamp, "cc", "dd")
        assertEquals("cc" to "dd", rows.writing().last().let { it.shaBefore to it.shaAfter })
        assertEquals(both, rows.writing().last().id)
    }

    @Test
    fun theUpgradeFromVersionNineKeepsTheSafetyRowsWithoutChecksums() {
        db.close()
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { v9 ->
            createVersionThreeIndex(v9)
            v9.execSQL(
                """
                CREATE TABLE safety (id INTEGER PRIMARY KEY AUTOINCREMENT, uri TEXT NOT NULL,
                    copy TEXT NOT NULL, size INTEGER NOT NULL, date_modified INTEGER NOT NULL,
                    generation_modified INTEGER NOT NULL, state TEXT NOT NULL,
                    created_at INTEGER NOT NULL)
                """
                    .trimIndent(),
            )
            v9.execSQL(
                "INSERT INTO safety VALUES (3, '$uri', 'a.copy', 1000, 1700000000, 42, " +
                    "'writing', 5)",
            )
            createVersionTenPipeline(v9)
            // Version 9 is the one that made the undo table; the column `changes` came in 21.
            v9.execSQL(
                """
                CREATE TABLE undo (id INTEGER PRIMARY KEY AUTOINCREMENT, uri TEXT NOT NULL,
                    part TEXT, prefix INTEGER NOT NULL, size_before INTEGER NOT NULL,
                    size_after INTEGER NOT NULL, sha_before TEXT NOT NULL,
                    sha_after TEXT NOT NULL, after_size INTEGER, after_date_modified INTEGER,
                    after_generation_modified INTEGER, lrc TEXT NOT NULL, lrc_text TEXT,
                    run INTEGER NOT NULL, created_at INTEGER NOT NULL)
                """
                    .trimIndent(),
            )
            v9.execSQL("CREATE TABLE counters (name TEXT PRIMARY KEY, value INTEGER NOT NULL)")
            // The table of the queue, as version 9 had it (the column `requeues` came in 22).
            v9.execSQL(
                """
                CREATE TABLE songs (uri TEXT PRIMARY KEY, volume TEXT NOT NULL,
                    relative_path TEXT, display_name TEXT, mime_type TEXT, duration_ms INTEGER,
                    generation_added INTEGER, origin TEXT NOT NULL, state TEXT NOT NULL,
                    kept_size INTEGER, kept_date_modified INTEGER, kept_generation_modified INTEGER,
                    set_aside INTEGER NOT NULL DEFAULT 0)
                """
                    .trimIndent(),
            )
            createOldGenerations(v9)
            v9.version = 9
        }
        db = QueueDatabase(context, name)
        val rows = SafetyRows(db)
        assertEquals(
            listOf(SafetyRow(3, uri, "a.copy", stamp, SafetyRows.WRITING, null, null)),
            rows.writing(),
        )
        rows.setAfter(3, "bb")
        assertEquals("bb", rows.writing().single().shaAfter)
    }

    @Test
    fun theUpgradeFromVersionSixKeepsEverythingAndAddsTheSafetyTable() {
        db.close()
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { v6 ->
            createVersionThreeIndex(v6)
            v6.execSQL(
                """
                CREATE TABLE songs (uri TEXT PRIMARY KEY, volume TEXT NOT NULL, relative_path TEXT,
                    display_name TEXT, mime_type TEXT, duration_ms INTEGER, generation_added INTEGER,
                    origin TEXT NOT NULL, state TEXT NOT NULL, kept_size INTEGER,
                    kept_date_modified INTEGER, kept_generation_modified INTEGER)
                """
                    .trimIndent(),
            )
            v6.execSQL(
                "CREATE TABLE generations (volume TEXT PRIMARY KEY, generation INTEGER NOT NULL)",
            )
            v6.execSQL(
                """
                CREATE TABLE pipeline (uri TEXT PRIMARY KEY, size INTEGER NOT NULL,
                    date_modified INTEGER NOT NULL, generation_modified INTEGER NOT NULL,
                    outcome TEXT NOT NULL, misses INTEGER NOT NULL DEFAULT 0,
                    last_day INTEGER NOT NULL DEFAULT 0, text TEXT,
                    since INTEGER NOT NULL DEFAULT 0, attempts INTEGER NOT NULL DEFAULT 0)
                """
                    .trimIndent(),
            )
            v6.execSQL(
                "INSERT INTO songs VALUES ('$uri', 'external_primary', 'Download/', 'song.mp3', " +
                    "'audio/mpeg', 180000, 1, 'NEW', 'QUEUED', NULL, NULL, NULL)",
            )
            v6.execSQL(
                "INSERT INTO pipeline VALUES ('$uri', 1000, 1700000000, 42, 'waiting', 0, 0, " +
                    "'words', 1, 2)",
            )
            v6.version = 6
        }
        db = QueueDatabase(context, name)
        // What was there is still there, the table is new and empty, and it takes a row.
        val songs = db.readableDatabase.rawQuery("SELECT COUNT(*) FROM songs", null)
        songs.use {
            it.moveToFirst()
            assertEquals(1, it.getInt(0))
        }
        val attempts = db.readableDatabase.rawQuery("SELECT attempts FROM pipeline", null)
        attempts.use {
            it.moveToFirst()
            assertEquals(2, it.getInt(0))
        }
        val rows = SafetyRows(db)
        assertEquals(emptyList<SafetyRow>(), rows.writing())
        rows.begin(uri, "a.copy", stamp)
        assertEquals(1, rows.writing().size)
    }
}
