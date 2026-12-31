package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import java.time.LocalDate
import java.time.ZoneOffset
import ng.tshia.tiggidytaggidy.backup.AwaitedSongs
import ng.tshia.tiggidytaggidy.backup.BackupSong
import ng.tshia.tiggidytaggidy.backup.RestoreStep
import ng.tshia.tiggidytaggidy.backup.RestoreSteps
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.TrackGain
import ng.tshia.tiggidytaggidy.duplicates.SoundPrintMemory
import ng.tshia.tiggidytaggidy.identify.NamesKept
import ng.tshia.tiggidytaggidy.loudness.LoudnessMemory
import ng.tshia.tiggidytaggidy.loudness.Measured
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.quality.Examined
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.askAgainOn
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.tempo.Heard
import ng.tshia.tiggidytaggidy.tempo.TempoMemory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Versions 15 to 26 of the database: the table `genre_mood` (SPEC-genre-mood 11) and the names the
 * owner kept (SPEC-names 8) in release 5, the tables `quality_check` (SPEC-quality-check 1, 5) and
 * `covers_found` (SPEC-cover 13) in release 6, the tables `suggestions` and `declined`
 * (SPEC-suggestions 1, 9) in release 7, to which the names kept moved; added to a database that has
 * songs in it; the columns `pipeline.later_failures` and `pipeline.later_day`
 * (SPEC-lyrics-artist-fallback 9) in release 8, and the table `run_journal` (SPEC-status 9,
 * library-33), and the column `undo.changes` (SPEC-changes-shown 1, library-84); the table
 * `loudness` and the columns for it and the disc (SPEC-more-tags) and the column `songs.seen`
 * (SPEC-new-songs-badge) in release 10; the tables `restore_waiting` and `restore_step`
 * (SPEC-backup) and those of the duplicates (SPEC-duplicates) in release 12; the count of the
 * Wrap-Up (SPEC-wrap-up) in release 15.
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
    fun aNewDatabaseHasTheTablesOfVersionTwentyNine() {
        assertEquals(29, db.readableDatabase.version)
        // How often the owner's taps put a song back in the queue (review fix F3), and whether he
        // has seen it in the list (SPEC-new-songs-badge).
        assertEquals(
            listOf("requeues INTEGER notnull=1 pk=0", "seen INTEGER notnull=1 pk=0"),
            columns(db, "songs").takeLast(2),
        )
        assertEquals(emptyList<String>(), columns(db, "names_kept"))
        assertEquals(
            listOf(
                "uri TEXT notnull=1 pk=1",
                "item TEXT notnull=1 pk=2",
                "size INTEGER notnull=1 pk=0",
                "date_modified INTEGER notnull=1 pk=0",
                "generation_modified INTEGER notnull=1 pk=0",
                "kind TEXT notnull=1 pk=0",
                "before TEXT notnull=0 pk=0",
                "after TEXT notnull=1 pk=0",
                "source TEXT notnull=0 pk=0",
                "ticked INTEGER notnull=1 pk=0",
                "cover_notes TEXT notnull=0 pk=0",
            ),
            columns(db, "suggestions"),
        )
        assertEquals(
            listOf(
                "uri TEXT notnull=1 pk=1",
                "item TEXT notnull=1 pk=2",
                "value TEXT notnull=0 pk=3",
                "file_said TEXT notnull=1 pk=0",
            ),
            columns(db, "declined"),
        )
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
        // The change record of a step: JSON text, null for a step of an older version.
        assertEquals(
            listOf(
                "id INTEGER notnull=0 pk=1",
                "uri TEXT notnull=1 pk=0",
                "part TEXT notnull=0 pk=0",
                "prefix INTEGER notnull=1 pk=0",
                "size_before INTEGER notnull=1 pk=0",
                "size_after INTEGER notnull=1 pk=0",
                "sha_before TEXT notnull=1 pk=0",
                "sha_after TEXT notnull=1 pk=0",
                "after_size INTEGER notnull=0 pk=0",
                "after_date_modified INTEGER notnull=0 pk=0",
                "after_generation_modified INTEGER notnull=0 pk=0",
                "lrc TEXT notnull=1 pk=0",
                "lrc_text TEXT notnull=0 pk=0",
                "run INTEGER notnull=1 pk=0",
                "created_at INTEGER notnull=1 pk=0",
                "changes TEXT notnull=0 pk=0",
            ),
            columns(db, "undo"),
        )
        assertEquals(
            listOf(
                "id INTEGER notnull=0 pk=1",
                "kind TEXT notnull=1 pk=0",
                "started INTEGER notnull=1 pk=0",
                "ended INTEGER notnull=1 pk=0",
                "manual INTEGER notnull=1 pk=0",
                "outcome TEXT notnull=1 pk=0",
                "stop TEXT notnull=0 pk=0",
                "done INTEGER notnull=1 pk=0",
                "queued INTEGER notnull=0 pk=0",
                "to_align INTEGER notnull=0 pk=0",
                "to_check INTEGER notnull=0 pk=0",
                "tempo INTEGER notnull=0 pk=0",
                "quality INTEGER notnull=0 pk=0",
                "genre_mood INTEGER notnull=0 pk=0",
                "set_aside INTEGER notnull=0 pk=0",
                "waiting_for_app INTEGER notnull=0 pk=0",
                "follow_up TEXT notnull=1 pk=0",
                "why_not TEXT notnull=0 pk=0",
                "closed TEXT notnull=1 pk=0",
                "loudness INTEGER notnull=0 pk=0",
            ),
            columns(db, "run_journal"),
        )
    }

    private fun count(table: String): Long =
        db.readableDatabase.rawQuery("SELECT COUNT(*) FROM $table", null).use {
            it.moveToFirst()
            it.getLong(0)
        }

    /** The table of the names kept, as version 15 made it. */
    private val namesKeptAsVersionFifteenMadeIt =
        "CREATE TABLE names_kept (uri TEXT PRIMARY KEY, title TEXT NOT NULL, artist TEXT NOT NULL)"

    private fun upgradeFromSixteen(prepare: () -> Unit) {
        val w = db.writableDatabase
        w.execSQL("DROP TABLE suggestions")
        w.execSQL("DROP TABLE declined")
        w.execSQL("DROP TABLE run_journal")
        w.execSQL("ALTER TABLE undo DROP COLUMN changes")
        w.execSQL("ALTER TABLE songs DROP COLUMN requeues")
        dropLeftOut(w)
        dropMoreTags(w)
        w.execSQL("ALTER TABLE pipeline DROP COLUMN later_failures")
        w.execSQL("ALTER TABLE pipeline DROP COLUMN later_day")
        w.execSQL(namesKeptAsVersionFifteenMadeIt)
        prepare()
        w.version = 16
        db.close()
        db = QueueDatabase(context, name)
    }

    @Test
    fun theUpgradeFromVersionSixteenMovesTheNamesKeptAndKeepsSongsMemoriesAndUndoSteps() {
        val fresh = listOf("suggestions", "declined").associateWith { columns(db, it) }
        val two = Uri.parse("content://media/external/audio/media/2")
        SongQueue(db)
            .enqueue("external", listOf(Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)), 7)
        TempoMemory(db).remember(uri, stamp, Heard.Measured(98.0))
        QualityMemory(db).remember(uri, stamp, DeepCheck.Checked(16_100u, 1u, false))
        PipelineMemory(db).remember(uri, stamp, Memory.Failed)
        db.writableDatabase.execSQL(
            "INSERT INTO undo (uri, part, prefix, size_before, size_after, sha_before, sha_after, " +
                "lrc, run, created_at) VALUES ('$uri', 'p', 1, 2, 3, 'aa', 'bb', 'none', 1, 5)",
        )
        db.writableDatabase.execSQL("INSERT INTO counters VALUES ('run', 4)")
        val tables = listOf("songs", "tempo", "quality_check", "pipeline", "undo", "counters")
        val before = tables.associateWith { count(it) }
        upgradeFromSixteen {
            db.writableDatabase.execSQL("INSERT INTO names_kept VALUES ('$uri', 'T', 'A')")
            db.writableDatabase.execSQL("INSERT INTO names_kept VALUES ('$two', 'U', 'B')")
        }

        assertEquals(29, db.readableDatabase.version)
        assertEquals(before, tables.associateWith { count(it) })
        assertEquals(Heard.Measured(98.0), TempoMemory(db).recall(uri, stamp).heard)
        assertEquals(
            Examined.Done(DeepCheck.Checked(16_100u, 1u, false)),
            QualityMemory(db).recall(uri, stamp),
        )
        assertEquals(Memory.Failed, PipelineMemory(db).recall(uri, stamp))
        // The names the owner kept are noes of the item name, for the song and for those names
        // only.
        assertEquals(emptyList<String>(), columns(db, "names_kept"))
        assertEquals(2L, count("declined"))
        val kept = NamesKept(db)
        assertTrue(kept.isKept(uri, "T", "A"))
        assertTrue(kept.isKept(two, "U", "B"))
        assertFalse(kept.isKept(uri, "U", "B"))
        assertFalse(kept.isKept(uri, "T", "A!"))
        assertTrue(
            Declined(db)
                .isDeclined(uri, SuggestionItem.NAME, "whatever", Declined.nameSaid("T", "A")),
        )
        assertEquals(0L, count("suggestions"))
        for ((table, expected) in fresh) assertEquals(table, expected, columns(db, table))
    }

    @Test
    fun theUpgradeFromVersionSixteenWithNothingKeptAddsBothTablesEmpty() {
        upgradeFromSixteen {}
        assertEquals(29, db.readableDatabase.version)
        assertEquals(0L, count("declined"))
        assertEquals(0L, count("suggestions"))
        assertEquals(emptyList<String>(), columns(db, "names_kept"))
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
        w.execSQL(namesKeptAsVersionFifteenMadeIt)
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
        w.execSQL("DROP TABLE suggestions")
        w.execSQL("DROP TABLE declined")
        w.execSQL("DROP TABLE run_journal")
        w.execSQL("ALTER TABLE undo DROP COLUMN changes")
        w.execSQL("ALTER TABLE songs DROP COLUMN requeues")
        dropLeftOut(w)
        dropMoreTags(w)
        w.execSQL("ALTER TABLE pipeline DROP COLUMN later_failures")
        w.execSQL("ALTER TABLE pipeline DROP COLUMN later_day")
        w.version = 15
        db.close()

        db = QueueDatabase(context, name)
        assertEquals(29, db.readableDatabase.version)
        assertEquals(
            before - "names_kept",
            (before - "names_kept").keys.associateWith { count(it) },
        )
        assertEquals(1L, count("genre_mood"))
        // The name the owner kept is a no of the item name now, and the old table is gone.
        assertEquals(emptyList<String>(), columns(db, "names_kept"))
        assertTrue(NamesKept(db).isKept(uri, "T", "A"))
        assertEquals(Heard.Measured(98.0), TempoMemory(db).recall(uri, stamp).heard)
        assertEquals(0L, count("quality_check"))
        assertEquals(0L, count("covers_found"))
        for ((table, expected) in fresh) assertEquals(table, expected, columns(db, table))
    }

    @Test
    fun theUpgradeFromVersionFourteenKeepsTheSongsAndAddsTheTables() {
        val fresh =
            listOf("genre_mood", "suggestions", "declined").associateWith { columns(db, it) }
        SongQueue(db)
            .enqueue("external", listOf(Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)), 7)
        TempoMemory(db).remember(uri, stamp, Heard.Measured(98.0))
        db.writableDatabase.execSQL("DROP TABLE IF EXISTS genre_mood")
        db.writableDatabase.execSQL("DROP TABLE IF EXISTS quality_check")
        db.writableDatabase.execSQL("DROP TABLE IF EXISTS covers_found")
        db.writableDatabase.execSQL("DROP TABLE IF EXISTS suggestions")
        db.writableDatabase.execSQL("DROP TABLE IF EXISTS declined")
        db.writableDatabase.execSQL("DROP TABLE run_journal")
        db.writableDatabase.execSQL("ALTER TABLE undo DROP COLUMN changes")
        db.writableDatabase.execSQL("ALTER TABLE songs DROP COLUMN requeues")
        dropLeftOut(db.writableDatabase)
        dropMoreTags(db.writableDatabase)
        db.writableDatabase.execSQL("ALTER TABLE pipeline DROP COLUMN later_failures")
        db.writableDatabase.execSQL("ALTER TABLE pipeline DROP COLUMN later_day")
        db.writableDatabase.version = 14
        db.close()

        db = QueueDatabase(context, name)
        assertEquals(29, db.readableDatabase.version)
        assertEquals(listOf(uri), SongQueue(db).all().map { it.uri })
        assertEquals(Heard.Measured(98.0), TempoMemory(db).recall(uri, stamp).heard)
        for ((table, expected) in fresh) assertEquals(table, expected, columns(db, table))
    }

    @Test
    fun aNewDatabaseHasTheCountOfFurtherFailuresInPipeline() {
        assertTrue("later_failures INTEGER notnull=1 pk=0" in columns(db, "pipeline"))
        assertTrue("later_day INTEGER notnull=1 pk=0" in columns(db, "pipeline"))
    }

    @Test
    fun theUpgradeFromVersionSeventeenAddsTheCountToEveryRowAsZero() {
        val memory = PipelineMemory(db)
        memory.remember(uri, stamp, Memory.Waiting("words"))
        val two = Uri.parse("content://media/external/audio/media/2")
        memory.remember(two, stamp, Memory.NoLyrics(2u, 20_000))
        val w = db.writableDatabase
        w.execSQL("DROP TABLE run_journal")
        w.execSQL("ALTER TABLE undo DROP COLUMN changes")
        w.execSQL("ALTER TABLE songs DROP COLUMN requeues")
        dropLeftOut(w)
        dropMoreTags(w)
        w.execSQL("ALTER TABLE pipeline DROP COLUMN later_failures")
        w.execSQL("ALTER TABLE pipeline DROP COLUMN later_day")
        w.version = 17
        db.close()

        db = QueueDatabase(context, name)
        assertEquals(29, db.readableDatabase.version)
        assertEquals(2L, count("pipeline"))
        val again = PipelineMemory(db)
        assertEquals(Memory.Waiting("words"), again.recall(uri, stamp))
        assertEquals(Memory.NoLyrics(2u, 20_000), again.recall(two, stamp))
        assertEquals(
            listOf(0, 0),
            db.readableDatabase
                .rawQuery("SELECT later_failures FROM pipeline ORDER BY uri", null)
                .use { rows ->
                    generateSequence { if (rows.moveToNext()) rows.getInt(0) else null }.toList()
                },
        )
        // And the count works on the upgraded database, one failure a day.
        again.beginAttempt(uri, stamp)
        assertEquals(0, again.countFurtherFailure(uri, stamp, 20_000L))
        assertEquals(1, again.countFurtherFailure(uri, stamp, 20_001L))
    }

    @Test
    fun theUpgradeFromVersionEighteenKeepsTheCountAndGivesEveryRowNoDay() {
        val memory = PipelineMemory(db)
        val two = Uri.parse("content://media/external/audio/media/2")
        memory.beginAttempt(uri, stamp)
        memory.countFurtherFailure(uri, stamp, 20_000L)
        memory.countFurtherFailure(uri, stamp, 20_001L)
        memory.endAttempt(uri)
        memory.remember(two, stamp, Memory.NoLyrics(2u, 19_000))
        val w = db.writableDatabase
        w.execSQL("DROP TABLE run_journal")
        w.execSQL("ALTER TABLE undo DROP COLUMN changes")
        w.execSQL("ALTER TABLE songs DROP COLUMN requeues")
        dropLeftOut(w)
        dropMoreTags(w)
        w.execSQL("ALTER TABLE pipeline DROP COLUMN later_day")
        w.version = 18
        db.close()

        db = QueueDatabase(context, name)
        assertEquals(29, db.readableDatabase.version)
        val again = PipelineMemory(db)
        assertEquals(Memory.NoLyrics(2u, 19_000), again.recall(two, stamp))
        assertEquals(
            listOf(2 to 0L, 0 to 0L),
            db.readableDatabase
                .rawQuery("SELECT later_failures, later_day FROM pipeline ORDER BY uri", null)
                .use { rows ->
                    generateSequence {
                        if (rows.moveToNext()) rows.getInt(0) to rows.getLong(1) else null
                    }
                        .toList()
                },
        )
        // The count goes on from the two counted, on any day.
        again.beginAttempt(uri, stamp)
        assertEquals(2, again.countFurtherFailure(uri, stamp, 20_001L))
    }

    @Test
    fun theUpgradeFromVersionNineteenKeepsEveryTableAndAddsTheJournalEmpty() {
        val two = Uri.parse("content://media/external/audio/media/2")
        SongQueue(db)
            .enqueue("external", listOf(Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)), 7)
        TempoMemory(db).remember(uri, stamp, Heard.Measured(98.0))
        QualityMemory(db).remember(uri, stamp, DeepCheck.Checked(16_100u, 1u, false))
        PipelineMemory(db).remember(two, stamp, Memory.NoLyrics(2u, 19_000))
        db.writableDatabase.execSQL(
            "INSERT INTO undo (uri, part, prefix, size_before, size_after, sha_before, sha_after, " +
                "lrc, run, created_at) VALUES ('$uri', 'p', 1, 2, 3, 'aa', 'bb', 'none', 1, 5)",
        )
        db.writableDatabase.execSQL("INSERT INTO counters VALUES ('run', 4)")
        val tables = listOf("songs", "tempo", "quality_check", "pipeline", "undo", "counters")
        val before = tables.associateWith { count(it) }
        val w = db.writableDatabase
        w.execSQL("DROP TABLE run_journal")
        w.execSQL("ALTER TABLE undo DROP COLUMN changes")
        w.execSQL("ALTER TABLE songs DROP COLUMN requeues")
        dropLeftOut(w)
        dropMoreTags(w)
        w.version = 19
        db.close()

        db = QueueDatabase(context, name)
        assertEquals(29, db.readableDatabase.version)
        assertEquals(before, tables.associateWith { count(it) })
        assertEquals(Memory.NoLyrics(2u, 19_000), PipelineMemory(db).recall(two, stamp))
        assertEquals(0L, count("run_journal"))
        // And the journal works on the upgraded database.
        val journal = RunJournal(db)
        assertTrue(
            journal.append(
                JournalRow(JournalKind.JOB, 1, 2, manual = false, outcome = "QueuedOnly"),
            ),
        )
        assertEquals(1, journal.last(5).size)
    }

    @Test
    fun theUpgradeFromVersionTwentyKeepsEveryTableAndReadsAnOldStepWithoutARecord() {
        SongQueue(db)
            .enqueue("external", listOf(Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)), 7)
        PipelineMemory(db).remember(uri, stamp, Memory.NoLyrics(2u, 19_000))
        db.writableDatabase.execSQL(
            "INSERT INTO undo (uri, part, prefix, size_before, size_after, sha_before, sha_after, " +
                "after_size, lrc, lrc_text, run, created_at) VALUES ('$uri', 'p', 1, 2, 3, 'aa', " +
                "'bb', 9, 'CHANGED', 'old', 4, 5)",
        )
        db.writableDatabase.execSQL("INSERT INTO counters VALUES ('run', 4)")
        RunJournal(db)
            .append(JournalRow(JournalKind.JOB, 1, 2, manual = false, outcome = "QueuedOnly"))
        val tables = listOf("songs", "pipeline", "undo", "counters", "run_journal")
        val before = tables.associateWith { count(it) }
        db.writableDatabase.execSQL("ALTER TABLE undo DROP COLUMN changes")
        db.writableDatabase.execSQL("ALTER TABLE songs DROP COLUMN requeues")
        dropLeftOut(db.writableDatabase)
        dropMoreTags(db.writableDatabase)
        db.writableDatabase.version = 20
        db.close()

        db = QueueDatabase(context, name)
        assertEquals(29, db.readableDatabase.version)
        assertEquals(before, tables.associateWith { count(it) })
        val old = UndoSteps(db).newest(uri)!!
        assertEquals("p", old.part)
        assertEquals("old", old.lrcText)
        assertEquals(null, old.changes)
        // The step written by the new code keeps its record next to the old one.
        UndoSteps(db).add(uri, "q", null, changes = """{"v":1}""")
        assertEquals("""{"v":1}""", UndoSteps(db).newest(uri)!!.changes)
        assertEquals(null, UndoSteps(db).all().first().changes)
    }

    @Test
    fun theUpgradeFromVersionTwentyOneKeepsEverySongAndStartsItsCounterAtZero() {
        val queue = SongQueue(db)
        val other = Uri.parse("content://media/external/audio/media/2")
        queue.enqueue(
            "external",
            listOf(
                Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1),
                Song(other, "Music/", "b.mp3", "audio/mpeg", 1, 2),
            ),
            7,
        )
        queue.markDone(Song(other, "Music/", "b.mp3", "audio/mpeg", 1, 2))
        queue.setAside(listOf(Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)))
        PipelineMemory(db).remember(uri, stamp, Memory.NoLyrics(2u, 19_000))
        val tables = listOf("songs", "pipeline", "undo", "counters", "run_journal")
        val before = tables.associateWith { count(it) }
        // The old table as version 21 made it: without the column.
        db.writableDatabase.execSQL("ALTER TABLE songs DROP COLUMN requeues")
        dropLeftOut(db.writableDatabase)
        dropMoreTags(db.writableDatabase)
        db.writableDatabase.version = 21
        db.close()

        db = QueueDatabase(context, name)
        assertEquals(29, db.readableDatabase.version)
        assertEquals(before, tables.associateWith { count(it) })
        val again = SongQueue(db)
        assertEquals(
            QueueState.QUEUED,
            again.state(Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)),
        )
        assertEquals(
            QueueState.DONE,
            again.state(Song(other, "Music/", "b.mp3", "audio/mpeg", 1, 2)),
        )
        assertEquals(1, again.setAsideCount())
        assertEquals(0, again.requeues(uri))
        assertEquals(0, again.requeues(other))
        assertEquals(Memory.NoLyrics(2u, 19_000), PipelineMemory(db).recall(uri, stamp))
        // The counter works on the upgraded database.
        db.writableDatabase.beginTransaction()
        assertEquals(1, again.requeueIn(db.writableDatabase, other))
        db.writableDatabase.setTransactionSuccessful()
        db.writableDatabase.endTransaction()
        assertEquals(1, again.requeues(other))
        assertEquals(0, again.requeues(uri))
    }

    @Test
    fun theUpgradeFromVersionTwentyTwoKeepsEverythingAndLeavesNothingOut() {
        val tables = columns(db, "left_out") to columns(db, "generations")
        val song = Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)
        SongQueue(db).enqueue("external", listOf(song), 7)
        dropLeftOut(db.writableDatabase)
        dropMoreTags(db.writableDatabase)
        db.writableDatabase.version = 22
        db.close()

        db = QueueDatabase(context, name)
        assertEquals(29, db.readableDatabase.version)
        assertEquals(tables, columns(db, "left_out") to columns(db, "generations"))
        val queue = SongQueue(db)
        assertEquals(listOf(song), queue.all())
        assertEquals(7L, queue.storedGeneration("external"))
        assertEquals(0, queue.rereads("external"))
        assertEquals(emptyList<String>(), LeftOut(db).folders())
        // What was left out works on the upgraded database, there and back.
        assertEquals(listOf(uri), LeftOut(db).leaveOutFolder("Music/"))
        assertEquals(emptyList<Song>(), queue.all())
        LeftOut(db).takeInFolder("Music/")
        assertEquals(1, queue.rereads("external"))
    }

    @Test
    fun theUpgradeFromVersionTwentyThreeAddsTheLoudnessAndTheDisc() {
        val now = listOf("loudness", "song_index", "run_journal").associateWith { columns(db, it) }
        val song = Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)
        SongQueue(db).enqueue("external", listOf(song), 7)
        RunJournal(db).append(JournalRow(JournalKind.JOB, 1, 2, false, "HandedOver", "EMPTY", 1))
        SongIndex(db, readVersion = 5).put(TestRows.complete(1))
        dropMoreTags(db.writableDatabase)
        db.writableDatabase.version = 23
        db.close()

        db = QueueDatabase(context, name)
        assertEquals(29, db.readableDatabase.version)
        assertEquals(now, now.keys.associateWith { columns(db, it) })
        assertEquals(listOf(song), SongQueue(db).all())
        // Not counted then: unknown, not zero.
        assertEquals(null, RunJournal(db).last(1).single().left.loudness)
        // The row stays and is read again for what it does not have.
        assertEquals(null, SongIndex(db).get(uri)?.trackGain)
        assertFalse(SongIndex(db).isCurrent(uri, TestRows.stamp))
        val gain = Measured.Loudness(TrackGain(-650, 988_553u))
        LoudnessMemory(db).remember(uri, stamp, gain)
        assertEquals(gain, LoudnessMemory(db).recall(uri, stamp))
    }

    @Test
    fun theUpgradeFromVersionTwentyFourAnnouncesNoSongThatWasThere() {
        val now = columns(db, "songs")
        val there = Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 8)
        val later = there.copy(uri = Uri.parse("content://media/external/audio/media/2"))
        SongQueue(db).enqueue("external", emptyList(), 7)
        SongQueue(db).enqueue("external", listOf(there), 8)
        assertEquals(Origin.NEW, SongQueue(db).origin(there))
        dropSeen(db.writableDatabase)
        db.writableDatabase.version = 24
        db.close()

        db = QueueDatabase(context, name)
        assertEquals(29, db.readableDatabase.version)
        assertEquals(now, columns(db, "songs"))
        val queue = SongQueue(db)
        assertEquals(listOf(there), queue.all())
        assertEquals(emptySet<Uri>(), queue.unseen())
        // One that comes after the update is new.
        queue.enqueue("external", listOf(later), 9)
        assertEquals(setOf(later.uri), queue.unseen())
    }

    @Test
    fun theUpgradeFromVersionTwentyFiveAddsWhatARestoreKeeps() {
        val now = listOf("restore_waiting", "restore_step").associateWith { columns(db, it) }
        val song = Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 8)
        SongQueue(db).enqueue("external", listOf(song), 7, mapOf(uri to stamp))
        dropDuplicates(db.writableDatabase)
        dropRestore(db.writableDatabase)
        db.writableDatabase.version = 25
        db.close()

        db = QueueDatabase(context, name)
        assertEquals(29, db.readableDatabase.version)
        assertEquals(now, now.keys.associateWith { columns(db, it) })
        assertEquals(listOf(song), SongQueue(db).all())
        assertEquals(emptyList<RestoreStep>(), RestoreSteps(db).all())
        AwaitedSongs(db).replace(listOf(BackupSong("Music/", "b.mp3", 9, 9)))
        assertEquals(listOf("b.mp3"), AwaitedSongs(db).names())
    }

    @Test
    fun theUpgradeFromVersionTwentySixAddsTheDuplicatesTables() {
        val tables = listOf("sound_print", "kept_duplicates", "trashed")
        val now = tables.associateWith { columns(db, it) }
        val song = Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)
        SongQueue(db).enqueue("external", listOf(song), 7)
        dropDuplicates(db.writableDatabase)
        db.writableDatabase.version = 26
        db.close()

        db = QueueDatabase(context, name)
        assertEquals(29, db.readableDatabase.version)
        assertEquals(now, tables.associateWith { columns(db, it) })
        assertEquals(listOf(song), SongQueue(db).all())
        for (table in tables) assertEquals(0L, count(table))
        val prints = SoundPrintMemory(db)
        prints.remember(uri, stamp, byteArrayOf(1))
        assertTrue(prints.knows(uri, stamp))
    }

    @Test
    fun theUpgradeFromVersionTwentySevenAsksOnceMoreForWhatWasNotFound() {
        val now = columns(db, "owners_lyrics")
        assertEquals(
            listOf(
                "uri TEXT notnull=0 pk=1",
                "text TEXT notnull=1 pk=0",
                "state TEXT notnull=1 pk=0",
                "since INTEGER notnull=1 pk=0",
                "attempts INTEGER notnull=1 pk=0",
            ),
            now,
        )
        val songs =
            (1..5L).map { id ->
                val file = Uri.parse("content://media/external/audio/media/$id")
                Song(file, "Music/", "$id.mp3", "audio/mpeg", 1, id)
            }
        SongQueue(db).enqueue("external", songs, 7)
        val yesterday = LocalDate.now(ZoneOffset.UTC).toEpochDay() - 1
        val before =
            listOf(
                Memory.NoLyrics(1u, yesterday),
                Memory.NoLyrics(2u, yesterday),
                Memory.NoLyrics(3u, yesterday),
                Memory.Waiting("la"),
                Memory.Failed,
            )
        songs.zip(before).forEach { (song, memory) ->
            PipelineMemory(db).remember(song.uri, stamp, memory)
        }
        dropOwnLyrics(db.writableDatabase)
        db.writableDatabase.version = 27
        db.close()

        val earliest = LocalDate.now(ZoneOffset.UTC)
        db = QueueDatabase(context, name)
        assertEquals(29, db.readableDatabase.version)
        val latest = LocalDate.now(ZoneOffset.UTC)
        assertEquals(now, columns(db, "owners_lyrics"))
        val after = songs.map { PipelineMemory(db).recall(it.uri, stamp) }
        // Due today, whatever the wait was; a third miss gets one more look and then none again.
        assertEquals(
            listOf(1u, 2u, 2u),
            after.take(3).map { (it as Memory.NoLyrics).misses },
        )
        for (memory in after.take(3)) {
            val due = (memory as Memory.NoLyrics).let { askAgainOn(it.misses, it.lastDay) }
            assertTrue("$due", due == earliest || due == latest)
        }
        assertEquals(before.drop(3), after.drop(3))
    }

    @Test
    fun theUpgradeFromVersionTwentyEightCountsTheStepsThereAreOnceInTheBackground() {
        // SPEC-wrap-up 5.
        val tables = listOf("wrap_counts", "wrap_share")
        val now = tables.associateWith { columns(db, it) }
        assertEquals(
            listOf(
                "day INTEGER notnull=1 pk=1",
                "kind TEXT notnull=1 pk=2",
                "n INTEGER notnull=1 pk=0",
            ),
            now.getValue("wrap_counts"),
        )
        val record =
            ChangeRecord(listOf(ChangedItem(ChangeItem.BPM, null, ChangeValue.Number(120))))
        UndoSteps(db) { 0L }.add(uri, null, null, changes = record.toJson())
        dropWrapUp(db.writableDatabase)
        db.writableDatabase.version = 28
        db.close()

        db = QueueDatabase(context, name)
        assertEquals(29, db.readableDatabase.version)
        assertEquals(now, tables.associateWith { columns(db, it) })
        for (table in tables) assertEquals(0L, count(table))
        val counts = WrapCounts(db)
        counts.catchUp()
        counts.catchUp()
        val epoch = LocalDate.ofEpochDay(0)
        assertEquals(
            mapOf(WrapKind.BPM to 1),
            counts.between(epoch.minusDays(2), epoch.plusDays(2)),
        )
        assertEquals(1, UndoSteps(db).all().size)
    }
}
