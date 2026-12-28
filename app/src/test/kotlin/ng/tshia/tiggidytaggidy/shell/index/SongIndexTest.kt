package ng.tshia.tiggidytaggidy.shell.index

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.ItemState
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.checkBar
import ng.tshia.tiggidytaggidy.core.qualityMet
import ng.tshia.tiggidytaggidy.core.qualityVerdict
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.createVersionThreeIndex
import ng.tshia.tiggidytaggidy.library.dropLeftOut
import ng.tshia.tiggidytaggidy.library.dropMoreTags
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.WaitingSong
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SongIndexTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "index-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var index: SongIndex

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        index = SongIndex(db)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun uri(id: Int): Uri = Uri.parse("content://media/external/audio/media/$id")

    private fun song(id: Int) =
        Song(uri(id), "Download/", "song$id.mp3", "audio/mpeg", 180_000L, id.toLong())

    private val stamp = FileStamp(1_000, 1_700_000_000, 42)

    private fun full(id: Int, dateAdded: Long = 1_700_000_000L + id) =
        IndexedSong(
            uri = uri(id),
            stamp = stamp,
            displayName = "song$id.mp3",
            title = "Title $id",
            artist = "Artist",
            album = "Album",
            albumArtist = "Album Artist",
            year = 1999u.toUShort(),
            trackNumber = 7u,
            genre = "Rock/Shoegaze",
            mood = "Calm",
            bpm = 120u,
            durationMs = 215_000uL,
            cover = CoverInfo(1200u, 1180u, "image/jpeg"),
            lyrics = LyricsStatus.SYNCED,
            syncedLines = listOf(TimedLine(1000u, "one"), TimedLine(null, "two")),
            plainText = "one\ntwo",
            explicit = true,
            file = FileFacts(Codec.FLAC, 900u, 44_100u, 16u.toUByte(), 2u.toUByte()),
            light = Light.GREEN,
            dateAdded = dateAdded,
            origin = Origin.NEW,
            thumbnail = "thumb-$id.jpg",
            discNumber = 1u,
            trackGain = -650,
        )

    private fun bare(id: Int) =
        IndexedSong(
            uri = uri(id),
            stamp = stamp,
            displayName = "bare$id.mp3",
            title = null,
            artist = null,
            album = null,
            albumArtist = null,
            year = null,
            trackNumber = null,
            genre = null,
            mood = null,
            bpm = null,
            durationMs = 0uL,
            cover = null,
            lyrics = LyricsStatus.NONE,
            syncedLines = null,
            plainText = null,
            explicit = false,
            file = FileFacts(Codec.OTHER, null, null, null, null),
            light = Light.RED,
            dateAdded = 5L,
            origin = Origin.BACKLOG,
            thumbnail = null,
        )

    @Test
    fun aFullRowRoundTrips() {
        index.put(full(1))
        assertEquals(full(1), index.get(uri(1)))
    }

    @Test
    fun aRowWithEveryOptionalFieldMissingRoundTrips() {
        index.put(bare(1))
        assertEquals(bare(1), index.get(uri(1)))
    }

    @Test
    fun aCoverWithoutKnownSizeRoundTrips() {
        val row = full(1).copy(cover = CoverInfo(null, null, null))
        index.put(row)
        assertEquals(row, index.get(uri(1)))
    }

    @Test
    fun everyLyricsStatusAndOriginRoundTrips() {
        LyricsStatus.entries.forEachIndexed { i, status ->
            index.put(full(i).copy(lyrics = status))
            assertEquals(status, index.get(uri(i))!!.lyrics)
        }
        Origin.entries.forEachIndexed { i, origin ->
            index.put(full(i).copy(origin = origin))
            assertEquals(origin, index.get(uri(i))!!.origin)
        }
    }

    @Test
    fun anUnknownUriReadsAsNull() {
        assertNull(index.get(uri(9)))
    }

    @Test
    fun putReplacesTheRowOfTheSameUri() {
        index.put(full(1))
        val changed = full(1).copy(title = "New", stamp = FileStamp(2, 3, 4), thumbnail = null)
        index.put(changed)
        assertEquals(changed, index.get(uri(1)))
        assertEquals(listOf(changed), index.all())
    }

    @Test
    fun aNewStampIsDetected() {
        assertFalse(index.isCurrent(uri(1), stamp))
        index.put(full(1))
        assertTrue(index.isCurrent(uri(1), stamp))
        assertFalse(index.isCurrent(uri(1), stamp.copy(size = 1_001)))
        assertFalse(index.isCurrent(uri(1), stamp.copy(dateModified = 1)))
        assertFalse(index.isCurrent(uri(1), stamp.copy(generationModified = 43)))
        assertFalse(index.isCurrent(uri(2), stamp))
    }

    @Test
    fun aRowOfAnotherReadVersionIsNotCurrent() {
        SongIndex(db, readVersion = 1).put(full(1))
        assertFalse(index.isCurrent(uri(1), stamp))
        assertTrue(SongIndex(db, readVersion = 1).isCurrent(uri(1), stamp))
        index.put(full(1))
        assertTrue(index.isCurrent(uri(1), stamp))
        assertFalse(SongIndex(db, readVersion = INDEX_READ_VERSION + 1).isCurrent(uri(1), stamp))
    }

    @Test
    fun rowsAreWrittenWithTheCurrentReadVersionByDefault() {
        assertEquals(6, INDEX_READ_VERSION)
        index.put(full(1))
        assertEquals(INDEX_READ_VERSION, index.readVersionOf(uri(1)))
        assertNull(index.readVersionOf(uri(9)))
    }

    @Test
    fun aRowFromBeforeTheDiscAndTheLoudnessIsReadAgain() {
        SongIndex(db, readVersion = 5).put(full(1))
        assertFalse(index.isCurrent(uri(1), stamp))
        index.put(full(1).copy(discNumber = 2u, trackGain = -650))
        assertTrue(index.isCurrent(uri(1), stamp))
        assertEquals(2u, index.get(uri(1))?.discNumber)
        assertEquals(-650, index.get(uri(1))?.trackGain)
        assertEquals(-650, index.get(uri(1))?.toDetails()?.trackGain)
        assertEquals(2u, index.get(uri(1))?.toDetails()?.discNumber)
    }

    @Test
    fun deleteRemovesTheRowAndIgnoresUnknownUris() {
        index.put(full(1))
        index.put(full(2))
        index.delete(uri(1))
        index.delete(uri(9))
        assertNull(index.get(uri(1)))
        assertEquals(listOf(full(2)), index.all())
    }

    @Test
    fun allIsOrderedByDateAddedNewestFirst() {
        index.put(full(1, dateAdded = 100))
        index.put(full(2, dateAdded = 300))
        index.put(full(3, dateAdded = 200))
        assertEquals(listOf(2, 3, 1), index.all().map { it.uri.lastPathSegment!!.toInt() })
    }

    @Test
    fun allIsEmptyWithoutRows() {
        assertEquals(emptyList<IndexedSong>(), index.all())
    }

    @Test
    fun rowsSurviveANewDatabaseObjectOnTheSameFile() {
        index.put(full(1))
        index.put(bare(2))
        db.close()
        db = QueueDatabase(context, name)
        index = SongIndex(db)
        assertEquals(listOf(full(1), bare(2)).sortedByDescending { it.dateAdded }, index.all())
    }

    @Test
    fun theBarCanBeCheckedFromARowWithoutTheFile() {
        val details = full(1).toDetails()
        val verdict = qualityVerdict(details.file, DeepCheck.NotChecked)
        assertEquals(Light.GREEN, verdict.light)
        val result = checkBar(details, qualityMet(verdict), BarItem.entries, 600u)
        assertTrue(result.meets)
        val missing = checkBar(bare(1).toDetails(), false, BarItem.entries, 600u)
        assertFalse(missing.meets)
        assertTrue(missing.items.all { it.state == ItemState.MISSING })
    }

    @Test
    fun theDetailsOfARowCarryEveryStoredFact() {
        val details = full(1).toDetails()
        assertEquals("Title 1", details.tags.title)
        assertEquals(215_000uL, details.tags.durationMs)
        assertEquals(1999u.toUShort(), details.year)
        assertEquals(CoverInfo(1200u, 1180u, "image/jpeg"), details.cover)
        assertEquals(full(1).syncedLines, details.tags.lyrics.synced)
        assertEquals("one\ntwo", details.tags.lyrics.plain)
        assertFalse(details.tags.lyrics.instrumental)
        assertNull(bare(1).toDetails().tags.lyrics.synced)
        val instrumental = full(1).copy(lyrics = LyricsStatus.INSTRUMENTAL).toDetails()
        assertTrue(instrumental.tags.lyrics.instrumental)
    }

    @Test
    fun linesRoundTripExactlyWhateverTheyHold() {
        val odd =
            listOf(
                TimedLine(0u, ""),
                TimedLine(UInt.MAX_VALUE, "quote \" backslash \\ newline\n tab\t émoji 🎵"),
                TimedLine(null, "[00:01.00] looks like lrc"),
            )
        index.put(full(1).copy(syncedLines = odd, plainText = "plain \"text\"\r\n"))
        val back = checkNotNull(index.get(uri(1)))
        assertEquals(odd, back.syncedLines)
        assertEquals("plain \"text\"\r\n", back.plainText)
    }

    @Test
    fun aLongTextOfAFewHundredLinesRoundTrips() {
        val lines =
            List(400) {
                TimedLine(if (it % 50 == 0) null else it.toUInt() * 1500u, "line number $it")
            }
        val text = lines.joinToString("\n") { it.text }
        index.put(full(1).copy(syncedLines = lines, plainText = text))
        val back = checkNotNull(index.get(uri(1)))
        assertEquals(lines, back.syncedLines)
        assertEquals(text, back.plainText)
        assertEquals(lines, back.toDetails().tags.lyrics.synced)
    }

    @Test
    fun aFreshFileHasTheEmptyIndexTableWithTheVersionColumn() {
        assertEquals(0, count(db.readableDatabase, "song_index"))
        db.readableDatabase.rawQuery("SELECT read_version FROM song_index", null).use {
            assertEquals(0, it.count)
        }
    }

    @Test
    fun theUpgradeFromVersionFourKeepsEverythingAndLeavesNoKeptStamps() {
        val file = freshFile()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { v4 ->
            createVersionOne(v4)
            createPipelineTable(v4)
            v4.execSQL(
                "INSERT INTO pipeline VALUES ('${uri(1)}', 1000, 1700000000, 42, " +
                    "'waiting', 0, 0, 'words', 1)",
            )
            createVersionThreeIndex(v4)
            v4.execSQL("ALTER TABLE song_index ADD COLUMN read_version INTEGER NOT NULL DEFAULT 1")
            v4.execSQL(
                "INSERT INTO song_index (uri, size, date_modified, generation_modified, " +
                    "display_name, duration_ms, has_cover, lyrics, codec, light, date_added, " +
                    "origin, read_version) VALUES ('${uri(1)}', 1000, 1700000000, 42, " +
                    "'song1.mp3', 1, 0, 'NONE', 'MP3', 'GREEN', 5, 'NEW', 1)",
            )
            v4.version = 4
        }
        val upgraded = QueueDatabase(context, name)
        db = upgraded
        assertKept(upgraded)
        assertEquals(1, count(upgraded.readableDatabase, "song_index"))
        assertEquals(1, SongIndex(upgraded).readVersionOf(uri(1)))
        val queue = SongQueue(upgraded)
        assertNull(queue.keptStamp(uri(1)))
        queue.keep(uri(1), stamp)
        assertEquals(stamp, queue.keptStamp(uri(1)))
        assertEquals(listOf(song(1)), queue.next(10))
    }

    @Test
    fun theUpgradeFromVersionElevenKeepsTheRowsUnmarkedAndReadsThemAgain() {
        index.put(full(1).copy(explicit = true))
        db.writableDatabase.execSQL("UPDATE song_index SET read_version = 2")
        db.writableDatabase.execSQL("ALTER TABLE song_index DROP COLUMN explicit")
        db.writableDatabase.execSQL("DROP TABLE tempo")
        db.writableDatabase.execSQL("DROP TABLE genre_mood")
        db.writableDatabase.execSQL("DROP TABLE suggestions")
        db.writableDatabase.execSQL("DROP TABLE declined")
        db.writableDatabase.execSQL("DROP TABLE run_journal")
        db.writableDatabase.execSQL("ALTER TABLE undo DROP COLUMN changes")
        db.writableDatabase.execSQL("ALTER TABLE songs DROP COLUMN requeues")
        dropLeftOut(db.writableDatabase)
        dropMoreTags(db.writableDatabase)
        db.writableDatabase.execSQL("DROP TABLE quality_check")
        db.writableDatabase.execSQL("DROP TABLE covers_found")
        db.writableDatabase.execSQL("ALTER TABLE pipeline DROP COLUMN later_failures")
        db.writableDatabase.execSQL("ALTER TABLE pipeline DROP COLUMN later_day")
        db.writableDatabase.version = 11
        db.close()
        db = QueueDatabase(context, name)
        val upgraded = SongIndex(db)
        // The columns that came later are empty until the file is read again.
        val old = full(1).copy(explicit = false, discNumber = null, trackGain = null)
        assertEquals(old, upgraded.get(uri(1)))
        assertFalse(upgraded.isCurrent(uri(1), stamp))
        upgraded.put(full(1))
        assertEquals(true, upgraded.get(uri(1))?.explicit)
        assertTrue(upgraded.isCurrent(uri(1), stamp))
    }

    @Test
    fun theUpgradeFromVersionThreeKeepsEverythingAndMarksOldRowsVersionOne() {
        val file = freshFile()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { v3 ->
            createVersionOne(v3)
            createPipelineTable(v3)
            v3.execSQL(
                "INSERT INTO pipeline VALUES ('${uri(1)}', 1000, 1700000000, 42, " +
                    "'waiting', 0, 0, 'words', 1)",
            )
            createVersionThreeIndex(v3)
            v3.execSQL(
                "INSERT INTO song_index (uri, size, date_modified, generation_modified, " +
                    "display_name, duration_ms, has_cover, lyrics, codec, light, date_added, " +
                    "origin) VALUES ('${uri(1)}', 1000, 1700000000, 42, 'song1.mp3', 1, 0, " +
                    "'NONE', 'MP3', 'GREEN', 5, 'NEW')",
            )
            v3.version = 3
        }
        val upgraded = QueueDatabase(context, name)
        db = upgraded
        assertKept(upgraded)
        assertEquals(1, count(upgraded.readableDatabase, "song_index"))
        val old = SongIndex(upgraded)
        assertEquals("song1.mp3", checkNotNull(old.get(uri(1))).displayName)
        assertEquals(1, old.readVersionOf(uri(1)))
        assertFalse(old.isCurrent(uri(1), stamp))
        old.put(full(1))
        assertEquals(INDEX_READ_VERSION, old.readVersionOf(uri(1)))
        assertTrue(old.isCurrent(uri(1), stamp))
    }

    @Test
    fun theUpgradeFromVersionTwoKeepsQueueGenerationsAndMemory() {
        val file = freshFile()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { v2 ->
            createVersionOne(v2)
            createPipelineTable(v2)
            v2.execSQL(
                "INSERT INTO pipeline VALUES ('${uri(1)}', 1000, 1700000000, 42, " +
                    "'waiting', 0, 0, 'words', 1)",
            )
            v2.version = 2
        }
        val upgraded = QueueDatabase(context, name)
        db = upgraded
        assertKept(upgraded)
        assertEquals(0, count(upgraded.readableDatabase, "song_index"))
        SongIndex(upgraded).put(full(1))
        assertEquals(full(1), SongIndex(upgraded).get(uri(1)))
    }

    @Test
    fun theUpgradeFromVersionOneKeepsTheQueueAndAddsMemoryAndIndex() {
        val file = freshFile()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { v1 ->
            createVersionOne(v1)
            v1.version = 1
        }
        val upgraded = QueueDatabase(context, name)
        db = upgraded
        assertEquals(listOf(song(1)), SongQueue(upgraded).next(10))
        assertEquals(7L, SongQueue(upgraded).storedGeneration("external_primary"))
        assertEquals(0, count(upgraded.readableDatabase, "song_index"))
        assertEquals(0, count(upgraded.readableDatabase, "pipeline"))
        SongIndex(upgraded).put(bare(1))
        assertEquals(bare(1), SongIndex(upgraded).get(uri(1)))
    }

    private fun assertKept(upgraded: QueueDatabase) {
        assertEquals(listOf(song(1)), SongQueue(upgraded).next(10))
        assertEquals(7L, SongQueue(upgraded).storedGeneration("external_primary"))
        assertEquals(
            listOf(WaitingSong(song(1), stamp, "words", Origin.BACKLOG)),
            PipelineMemory(upgraded).waiting(),
        )
        assertEquals(Memory.Waiting("words"), PipelineMemory(upgraded).recall(uri(1), stamp))
    }

    private fun freshFile(): java.io.File {
        db.close()
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        return file
    }

    private fun createVersionOne(v: SQLiteDatabase) {
        v.execSQL(
            """
            CREATE TABLE songs (uri TEXT PRIMARY KEY, volume TEXT NOT NULL, relative_path TEXT,
                display_name TEXT, mime_type TEXT, duration_ms INTEGER, generation_added INTEGER,
                origin TEXT NOT NULL, state TEXT NOT NULL)
            """
                .trimIndent(),
        )
        v.execSQL("CREATE TABLE generations (volume TEXT PRIMARY KEY, generation INTEGER NOT NULL)")
        v.execSQL(
            "INSERT INTO songs VALUES ('${uri(1)}', 'external_primary', 'Download/', " +
                "'song1.mp3', 'audio/mpeg', 180000, 1, 'BACKLOG', 'QUEUED')",
        )
        v.execSQL("INSERT INTO generations VALUES ('external_primary', 7)")
    }

    private fun createPipelineTable(v: SQLiteDatabase) {
        v.execSQL(
            """
            CREATE TABLE pipeline (uri TEXT PRIMARY KEY, size INTEGER NOT NULL,
                date_modified INTEGER NOT NULL, generation_modified INTEGER NOT NULL,
                outcome TEXT NOT NULL, misses INTEGER NOT NULL DEFAULT 0,
                last_day INTEGER NOT NULL DEFAULT 0, text TEXT, since INTEGER NOT NULL DEFAULT 0)
            """
                .trimIndent(),
        )
    }

    private fun count(readable: SQLiteDatabase, table: String): Int =
        readable.rawQuery("SELECT COUNT(*) FROM $table", null).use {
            it.moveToFirst()
            it.getInt(0)
        }
}
