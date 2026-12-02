package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PipelineMemoryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "memory-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var memory: PipelineMemory

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        memory = PipelineMemory(db)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun song(id: Int) =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            "Download/",
            "song$id.mp3",
            "audio/mpeg",
            180_000L,
            id.toLong(),
        )

    private val stamp = FileStamp(1_000, 1_700_000_000, 42)

    @Test
    fun anUnknownSongIsNew() {
        assertEquals(Memory.New, memory.recall(song(1).uri, stamp))
    }

    @Test
    fun everyKindOfMemoryIsReadBackForTheSameFile() {
        val kinds = listOf(Memory.NoLyrics(2u, 20_123), Memory.Waiting("la la\nla"), Memory.Failed)
        for (kind in kinds) {
            memory.remember(song(1).uri, stamp, kind)
            assertEquals(kind, memory.recall(song(1).uri, stamp))
        }
    }

    @Test
    fun aChangedFileStartsOver() {
        memory.remember(song(1).uri, stamp, Memory.NoLyrics(1u, 20_000))
        for (changed in
            listOf(
                stamp.copy(size = 1_001),
                stamp.copy(dateModified = 1),
                stamp.copy(generationModified = 43),
            )) {
            assertEquals(Memory.New, memory.recall(song(1).uri, changed))
        }
    }

    @Test
    fun rememberingNewForgetsTheSong() {
        memory.remember(song(1).uri, stamp, Memory.Failed)
        memory.remember(song(1).uri, stamp, Memory.New)
        assertEquals(Memory.New, memory.recall(song(1).uri, stamp))
    }

    @Test
    fun theWaitingListHoldsQueuedWaitingSongsInTheOrderTheyStartedWaiting() {
        SongQueue(db).enqueue("external_primary", listOf(song(1), song(2), song(3), song(4)), 4)
        memory.remember(song(3).uri, stamp, Memory.Waiting("third"))
        memory.remember(song(1).uri, stamp, Memory.Waiting("first"))
        memory.remember(song(2).uri, stamp, Memory.NoLyrics(1u, 20_000))
        memory.remember(song(4).uri, stamp, Memory.Failed)
        // Not in the queue: not listed.
        memory.remember(song(9).uri, stamp, Memory.Waiting("gone"))

        assertEquals(
            listOf(WaitingSong(song(3), stamp, "third"), WaitingSong(song(1), stamp, "first")),
            memory.waiting(),
        )
    }

    @Test
    fun aSongNoLongerWaitingLeavesTheList() {
        SongQueue(db).enqueue("external_primary", listOf(song(1)), 1)
        memory.remember(song(1).uri, stamp, Memory.Waiting("text"))
        memory.remember(song(1).uri, stamp, Memory.Failed)
        assertEquals(emptyList<WaitingSong>(), memory.waiting())
    }

    @Test
    fun theMemorySurvivesANewDatabaseObject() {
        memory.remember(song(1).uri, stamp, Memory.NoLyrics(3u, 19_000))
        db.close()
        db = QueueDatabase(context, name)
        assertEquals(Memory.NoLyrics(3u, 19_000), PipelineMemory(db).recall(song(1).uri, stamp))
    }

    @Test
    fun theUpgradeFromVersionOneKeepsTheQueueAndAddsTheMemory() {
        db.close()
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { v1 ->
            v1.execSQL(
                """
                CREATE TABLE songs (uri TEXT PRIMARY KEY, volume TEXT NOT NULL, relative_path TEXT,
                    display_name TEXT, mime_type TEXT, duration_ms INTEGER, generation_added INTEGER,
                    origin TEXT NOT NULL, state TEXT NOT NULL)
                """
                    .trimIndent(),
            )
            v1.execSQL(
                "CREATE TABLE generations (volume TEXT PRIMARY KEY, generation INTEGER NOT NULL)",
            )
            v1.execSQL(
                "INSERT INTO songs VALUES " +
                    "('${song(1).uri}', 'external_primary', 'Download/', 'song1.mp3', " +
                    "'audio/mpeg', 180000, 1, 'BACKLOG', 'QUEUED')",
            )
            v1.execSQL("INSERT INTO generations VALUES ('external_primary', 7)")
            v1.version = 1
        }

        db = QueueDatabase(context, name)
        val queue = SongQueue(db)
        assertEquals(listOf(song(1)), queue.next(10))
        assertEquals(7L, queue.storedGeneration("external_primary"))
        memory = PipelineMemory(db)
        memory.remember(song(1).uri, stamp, Memory.Waiting("after the upgrade"))
        assertEquals(listOf(WaitingSong(song(1), stamp, "after the upgrade")), memory.waiting())
    }

    private val theirs =
        listOf(TimedLine(1_500u, "one"), TimedLine(null, "two"), TimedLine(9_000u, ""))

    @Test
    fun aCheckHoldsLrclibsLinesForTheFileAsItIs() {
        SongQueue(db).enqueue("external_primary", listOf(song(1)), 1)
        memory.rememberCheck(song(1).uri, stamp, theirs)

        assertEquals(listOf(CheckSong(song(1), stamp, theirs)), memory.checks())
    }

    @Test
    fun aCheckReadsAsNewToTheJobAndIsNeitherWaitingNorForAChangedFile() {
        SongQueue(db).enqueue("external_primary", listOf(song(1)), 1)
        memory.rememberCheck(song(1).uri, stamp, theirs)

        assertEquals(Memory.New, memory.recall(song(1).uri, stamp))
        assertEquals(emptyList<WaitingSong>(), memory.waiting())
        // Another stamp is another file: the check is not for it (the loop looks at the stamp).
        assertEquals(Memory.New, memory.recall(song(1).uri, stamp.copy(generationModified = 43)))
    }

    @Test
    fun theChecksListNewSongsFirstThenTheLongestWaitingAndLeavesOutTheBacklogOnRequest() {
        val queue = SongQueue(db)
        queue.enqueue("external_primary", listOf(song(1), song(2)), 2)
        queue.enqueue("external_primary", listOf(song(3), song(4)), 4)
        memory.rememberCheck(song(1).uri, stamp, theirs)
        memory.rememberCheck(song(4).uri, stamp, theirs)
        memory.rememberCheck(song(3).uri, stamp, theirs)
        memory.rememberCheck(song(2).uri, stamp, theirs)
        // Not in the queue: not listed.
        memory.rememberCheck(song(9).uri, stamp, theirs)

        assertEquals(listOf(4, 3, 1, 2), memory.checks().map { it.song.generationAdded.toInt() })
        assertEquals(
            listOf(4, 3),
            memory
                .checks(includeBacklog = false)
                .map { it.song.uri }
                .map {
                    it.lastPathSegment!!.toInt()
                },
        )
    }

    @Test
    fun settlingDropsAMemoryButKeepsACheckOfTheFileAsItIs() {
        SongQueue(db).enqueue("external_primary", listOf(song(1), song(2)), 2)
        memory.rememberCheck(song(1).uri, stamp, theirs)
        memory.remember(song(2).uri, stamp, Memory.NoLyrics(1u, 20_000))

        memory.settle(song(1).uri, stamp)
        memory.settle(song(2).uri, stamp)
        assertEquals(listOf(CheckSong(song(1), stamp, theirs)), memory.checks())
        assertEquals(Memory.New, memory.recall(song(2).uri, stamp))

        // A check of an older file goes.
        memory.settle(song(1).uri, stamp.copy(size = 2_000))
        assertEquals(emptyList<CheckSong>(), memory.checks())
    }

    @Test
    fun aCheckIsForgottenLikeAnyMemoryAndReplacedByAnotherOutcome() {
        SongQueue(db).enqueue("external_primary", listOf(song(1), song(2)), 2)
        memory.rememberCheck(song(1).uri, stamp, theirs)
        memory.rememberCheck(song(2).uri, stamp, theirs)
        memory.forget(song(1).uri)
        memory.remember(song(2).uri, stamp, Memory.Failed)
        assertEquals(emptyList<CheckSong>(), memory.checks())
    }

    @Test
    fun theWorkToAlignCountsWaitingSongsAndChecks() {
        val queue = SongQueue(db)
        queue.enqueue("external_primary", listOf(song(1), song(2)), 2)
        queue.enqueue("external_primary", listOf(song(3), song(4)), 4)
        memory.remember(song(1).uri, stamp, Memory.Waiting("old"))
        memory.rememberCheck(song(2).uri, stamp, theirs)
        memory.remember(song(3).uri, stamp, Memory.Waiting("new"))
        memory.rememberCheck(song(4).uri, stamp, theirs)

        assertEquals(4, memory.toAlign())
        assertEquals(2, memory.toAlign(includeBacklog = false))
    }
}
