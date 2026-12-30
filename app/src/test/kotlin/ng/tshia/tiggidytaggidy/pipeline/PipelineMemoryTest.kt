package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.createVersionThreeIndex
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private const val DAY = 20_000L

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
    fun aSongTakenBackIsLeftAloneUntilItChangesOrIsForgotten() {
        val uri = song(1).uri
        memory.rememberTakenBack(uri, stamp)
        assertEquals(Memory.Failed, memory.recall(uri, stamp))
        assertEquals(true, memory.isTakenBack(uri, stamp))
        // A change of the file from outside: new again.
        val changed = stamp.copy(generationModified = 43)
        assertEquals(Memory.New, memory.recall(uri, changed))
        assertEquals(false, memory.isTakenBack(uri, changed))
        // Retry forgets.
        memory.forget(uri)
        assertEquals(Memory.New, memory.recall(uri, stamp))
        assertEquals(false, memory.isTakenBack(uri, stamp))
    }

    @Test
    fun anUndoThatBeganIsTakenBackForTheFirstStampTheJobFindsAndThenOnlyForThatOne() {
        val uri = song(1).uri
        memory.remember(uri, stamp, Memory.Waiting("la la"))
        memory.rememberTakingBack(uri)
        // Before the job has seen the song, the screens show it taken back as it is.
        assertEquals(true, memory.isTakenBack(uri, stamp.copy(size = 7)))
        assertEquals(emptyList<WaitingSong>(), memory.waiting())
        val after = stamp.copy(size = 900)
        memory.settleTakingBack(uri, after)
        assertEquals(Memory.Failed, memory.recall(uri, after))
        assertEquals(true, memory.isTakenBack(uri, after))
        assertEquals(false, memory.isTakenBack(uri, stamp.copy(size = 7)))
        // Settled once, a later stamp is a change from outside.
        memory.settleTakingBack(uri, stamp.copy(size = 901))
        assertEquals(Memory.New, memory.recall(uri, stamp.copy(size = 901)))
        assertEquals(Memory.Failed, memory.recall(uri, after))
        // The stamp the undo reports replaces the waiting one, as before.
        memory.rememberTakingBack(song(2).uri)
        memory.rememberTakenBack(song(2).uri, after)
        assertEquals(false, memory.isTakenBack(song(2).uri, stamp.copy(size = 7)))
        assertEquals(true, memory.isTakenBack(song(2).uri, after))
        // Retry forgets a waiting one too.
        memory.rememberTakingBack(uri)
        memory.forget(uri)
        assertEquals(false, memory.isTakenBack(uri, after))
    }

    @Test
    fun settlingASongWithoutAnUndoThatBeganChangesNothing() {
        val uri = song(1).uri
        memory.remember(uri, stamp, Memory.Waiting("la la"))
        memory.settleTakingBack(uri, stamp.copy(size = 900))
        assertEquals(Memory.Waiting("la la"), memory.recall(uri, stamp))
    }

    @Test
    fun aSongTakenBackIsNotTheSameAsAFailedOne() {
        memory.remember(song(1).uri, stamp, Memory.Failed)
        assertEquals(false, memory.isTakenBack(song(1).uri, stamp))
    }

    @Test
    fun takingASongBackDropsItsWaitingTextAndItsCheck() {
        val queue = SongQueue(db)
        queue.enqueue("external_primary", listOf(song(1), song(2)), 2)
        memory.remember(song(1).uri, stamp, Memory.Waiting("la la"))
        memory.rememberCheck(song(2).uri, stamp, listOf(TimedLine(1_000u, "one")))
        assertEquals(2, memory.toAlign())
        memory.rememberTakenBack(song(1).uri, stamp.copy(size = 900))
        memory.rememberTakenBack(song(2).uri, stamp.copy(size = 900))
        assertEquals(0, memory.toAlign())
        assertEquals(emptyList<WaitingSong>(), memory.waiting())
        assertEquals(emptyList<CheckSong>(), memory.checks())
    }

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
    fun theWaitingListSaysWhetherASongIsNewOrExisting() {
        SongQueue(db).enqueue("external_primary", listOf(song(1)), 1)
        SongQueue(db).enqueue("external_primary", listOf(song(2)), 2)
        memory.remember(song(1).uri, stamp, Memory.Waiting("old"))
        memory.remember(song(2).uri, stamp, Memory.Waiting("fresh"))
        assertEquals(
            listOf(Origin.NEW, Origin.BACKLOG),
            memory.waiting().map { it.origin },
        )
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
            listOf(
                WaitingSong(song(3), stamp, "third", Origin.BACKLOG),
                WaitingSong(song(1), stamp, "first", Origin.BACKLOG),
            ),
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
        assertEquals(
            listOf(WaitingSong(song(1), stamp, "after the upgrade", Origin.BACKLOG)),
            memory.waiting(),
        )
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

    // Counted attempts (SPEC-pipeline, "One song never stops the others").

    private fun attempts(id: Int): Int =
        db.readableDatabase
            .rawQuery(
                "SELECT attempts FROM pipeline WHERE uri = ?",
                arrayOf(song(id).uri.toString()),
            )
            .use { if (it.moveToFirst()) it.getInt(0) else 0 }

    @Test
    fun anAttemptIsCountedForTheSongAndTheFileAsItIsAndLeavesNoMemoryBehind() {
        val uri = song(1).uri
        assertEquals(true, memory.beginAttempt(uri, stamp))
        assertEquals(1, attempts(1))
        assertEquals(Memory.New, memory.recall(uri, stamp))
        assertEquals(emptyList<WaitingSong>(), memory.waiting())

        memory.endAttempt(uri)
        assertEquals(0, attempts(1))
        // The placeholder row is gone altogether.
        assertEquals(
            0,
            db.readableDatabase.rawQuery("SELECT COUNT(*) FROM pipeline", null).use {
                it.moveToFirst()
                it.getInt(0)
            },
        )
    }

    @Test
    fun endingAnAttemptKeepsTheOutcomeItWasCountedOn() {
        SongQueue(db).enqueue("external_primary", listOf(song(1), song(2)), 2)
        memory.remember(song(1).uri, stamp, Memory.Waiting("text"))
        memory.rememberCheck(song(2).uri, stamp, theirs)
        for (id in 1..2) {
            assertEquals(true, memory.beginAttempt(song(id).uri, stamp))
            assertEquals(1, attempts(id))
            memory.endAttempt(song(id).uri)
            assertEquals(0, attempts(id))
        }
        assertEquals(listOf(WaitingSong(song(1), stamp, "text", Origin.BACKLOG)), memory.waiting())
        assertEquals(listOf(CheckSong(song(2), stamp, theirs)), memory.checks())
    }

    @Test
    fun theThirdCountedAttemptIsTheLastAndTheNextFindsTheSongFailed() {
        val uri = song(1).uri
        repeat(3) { assertEquals("attempt ${it + 1}", true, memory.beginAttempt(uri, stamp)) }
        assertEquals(3, attempts(1))
        assertEquals(false, memory.beginAttempt(uri, stamp))
        assertEquals(Memory.Failed, memory.recall(uri, stamp))
        assertEquals(0, attempts(1))
    }

    @Test
    fun aSongFoundWithThreeCountedAttemptsLosesItsWaitingTextToo() {
        SongQueue(db).enqueue("external_primary", listOf(song(1)), 1)
        memory.remember(song(1).uri, stamp, Memory.Waiting("text"))
        repeat(3) { memory.beginAttempt(song(1).uri, stamp) }
        assertEquals(false, memory.beginAttempt(song(1).uri, stamp))
        assertEquals(emptyList<WaitingSong>(), memory.waiting())
        assertEquals(Memory.Failed, memory.recall(song(1).uri, stamp))
    }

    @Test
    fun aFailedAttemptStaysCountedAndTheThirdParksTheSong() {
        val uri = song(1).uri
        repeat(2) {
            memory.beginAttempt(uri, stamp)
            memory.attemptFailed(uri, stamp)
            assertEquals(Memory.New, memory.recall(uri, stamp))
        }
        assertEquals(2, attempts(1))
        memory.beginAttempt(uri, stamp)
        memory.attemptFailed(uri, stamp)
        assertEquals(Memory.Failed, memory.recall(uri, stamp))
    }

    @Test
    fun anAttemptOnAChangedFileStartsOver() {
        val uri = song(1).uri
        repeat(3) { memory.beginAttempt(uri, stamp) }
        val changed = stamp.copy(size = 2_000)
        assertEquals(true, memory.beginAttempt(uri, changed))
        assertEquals(1, attempts(1))
        assertEquals(Memory.New, memory.recall(uri, changed))
    }

    @Test
    fun retryAndRemovingTheSongForgetTheCountedAttempts() {
        val queue = SongQueue(db)
        queue.enqueue("external_primary", listOf(song(1), song(2)), 2)
        repeat(2) { memory.beginAttempt(song(1).uri, stamp) }
        repeat(2) { memory.beginAttempt(song(2).uri, stamp) }
        memory.forget(song(1).uri)
        queue.remove(song(2))
        assertEquals(0, attempts(1))
        assertEquals(0, attempts(2))
        assertEquals(true, memory.beginAttempt(song(1).uri, stamp))
        assertEquals(1, attempts(1))
    }

    @Test
    fun theUpgradeFromVersionFiveKeepsTheMemoryAndStartsWithoutCountedAttempts() {
        db.close()
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { v5 ->
            createVersionThreeIndex(v5)
            v5.execSQL(
                """
                CREATE TABLE songs (uri TEXT PRIMARY KEY, volume TEXT NOT NULL, relative_path TEXT,
                    display_name TEXT, mime_type TEXT, duration_ms INTEGER, generation_added INTEGER,
                    origin TEXT NOT NULL, state TEXT NOT NULL, kept_size INTEGER,
                    kept_date_modified INTEGER, kept_generation_modified INTEGER)
                """
                    .trimIndent(),
            )
            v5.execSQL(
                "CREATE TABLE generations (volume TEXT PRIMARY KEY, generation INTEGER NOT NULL)",
            )
            v5.execSQL(
                """
                CREATE TABLE pipeline (uri TEXT PRIMARY KEY, size INTEGER NOT NULL,
                    date_modified INTEGER NOT NULL, generation_modified INTEGER NOT NULL,
                    outcome TEXT NOT NULL, misses INTEGER NOT NULL DEFAULT 0,
                    last_day INTEGER NOT NULL DEFAULT 0, text TEXT,
                    since INTEGER NOT NULL DEFAULT 0)
                """
                    .trimIndent(),
            )
            v5.execSQL(
                "INSERT INTO songs VALUES ('${song(1).uri}', 'external_primary', 'Download/', " +
                    "'song1.mp3', 'audio/mpeg', 180000, 1, 'NEW', 'QUEUED', NULL, NULL, NULL)",
            )
            v5.execSQL(
                "INSERT INTO pipeline VALUES ('${song(1).uri}', 1000, 1700000000, 42, " +
                    "'waiting', 0, 0, 'words', 1)",
            )
            v5.version = 5
        }

        db = QueueDatabase(context, name)
        memory = PipelineMemory(db)
        assertEquals(listOf(WaitingSong(song(1), stamp, "words", Origin.NEW)), memory.waiting())
        assertEquals(0, attempts(1))
        assertEquals(true, memory.beginAttempt(song(1).uri, stamp))
        assertEquals(1, attempts(1))
    }

    @Test
    fun anAttemptTakenBackIsNotCounted() {
        val uri = song(1).uri
        memory.beginAttempt(uri, stamp)
        memory.takeBackAttempt(uri)
        // Nothing is left of it: three more attempts are allowed.
        repeat(3) { assertEquals(true, memory.beginAttempt(uri, stamp)) }
        assertEquals(false, memory.beginAttempt(uri, stamp))
    }

    @Test
    fun takingBackKeepsWhatIsRememberedForTheSong() {
        val uri = song(1).uri
        memory.remember(uri, stamp, Memory.NoLyrics(1u, 20_000))
        memory.beginAttempt(uri, stamp)
        memory.takeBackAttempt(uri)
        assertEquals(Memory.NoLyrics(1u, 20_000), memory.recall(uri, stamp))
        repeat(3) { assertEquals(true, memory.beginAttempt(uri, stamp)) }
    }

    @Test
    fun theAttemptThatParkedTheSongIsTakenBackAndTheSongIsNewAgain() {
        val uri = song(1).uri
        repeat(3) { memory.beginAttempt(uri, stamp) }
        memory.attemptFailed(uri, stamp)
        assertEquals(Memory.Failed, memory.recall(uri, stamp))
        memory.takeBackAttempt(uri)
        assertEquals(Memory.New, memory.recall(uri, stamp))
        // Two attempts remain counted: one more is allowed, then the song is parked.
        assertEquals(true, memory.beginAttempt(uri, stamp))
        assertEquals(false, memory.beginAttempt(uri, stamp))
    }

    @Test
    fun takingBackForAnUnknownSongDoesNothing() {
        memory.takeBackAttempt(song(9).uri)
        assertEquals(Memory.New, memory.recall(song(9).uri, stamp))
    }

    @Test
    fun theAppsOwnWriteOfTagsOrCoverMovesAWaitingSongAndANoLyricsSongAlong() {
        val waiting = song(1).uri
        val missing = song(2).uri
        val written = FileStamp(1_200, 1_700_000_100, 43)
        memory.remember(waiting, stamp, Memory.Waiting("words"))
        memory.remember(missing, stamp, Memory.NoLyrics(2u, 20_000))
        memory.follow(waiting, stamp, written)
        memory.follow(missing, stamp, written)
        assertEquals(Memory.Waiting("words"), memory.recall(waiting, written))
        assertEquals(Memory.NoLyrics(2u, 20_000), memory.recall(missing, written))
        assertEquals(Memory.New, memory.recall(waiting, stamp))
    }

    @Test
    fun aFollowFromAnotherFileThanTheRememberedOneMovesNothing() {
        val uri = song(1).uri
        val other = stamp.copy(size = 999)
        memory.remember(uri, other, Memory.Waiting("words"))
        memory.follow(uri, stamp, FileStamp(1_200, 1_700_000_100, 43))
        assertEquals(Memory.Waiting("words"), memory.recall(uri, other))
    }

    // The count of lookups that ended TryLater because a further request failed
    // (SPEC-lyrics-artist-fallback 9), per song and file.

    private fun furtherFailures(id: Int): Int =
        db.readableDatabase
            .rawQuery(
                "SELECT later_failures FROM pipeline WHERE uri = ?",
                arrayOf(song(id).uri.toString()),
            )
            .use { if (it.moveToFirst()) it.getInt(0) else 0 }

    /** A song in its job step with [failed] failures counted, as the job leaves it. */
    private fun counted(id: Int, failed: Int, at: FileStamp = stamp) {
        val uri = song(id).uri
        memory.beginAttempt(uri, at)
        // One failure a day: the count is of days.
        repeat(failed) { memory.countFurtherFailure(uri, at, DAY + it) }
        memory.endAttempt(uri)
    }

    @Test
    fun aFailureIsCountedAndTheCountBeforeItIsReturned() {
        val uri = song(1).uri
        memory.beginAttempt(uri, stamp)
        assertEquals(0, memory.countFurtherFailure(uri, stamp, DAY))
        assertEquals(1, memory.countFurtherFailure(uri, stamp, DAY + 1))
        assertEquals(2, memory.countFurtherFailure(uri, stamp, DAY + 2))
        assertEquals(3, furtherFailures(1))
    }

    @Test
    fun theCountSurvivesTheEndOfTheStepOnASongWithNoOutcomeAndLeavesNoMemoryBehind() {
        val uri = song(1).uri
        counted(1, 2)
        assertEquals(2, furtherFailures(1))
        assertEquals(Memory.New, memory.recall(uri, stamp))
        assertEquals(0, attempts(1))
        // The next step's first failure sees the two before it.
        memory.beginAttempt(uri, stamp)
        assertEquals(2, memory.countFurtherFailure(uri, stamp, DAY))
    }

    @Test
    fun theCountSitsOnTheSongsRowAndLeavesItsOutcomeAlone() {
        val uri = song(1).uri
        // Its day is not the day of the failure: the miss rule reads `last_day`, the count its own.
        memory.remember(uri, stamp, Memory.NoLyrics(2u, 19_000))
        counted(1, 1)
        assertEquals(1, furtherFailures(1))
        assertEquals(Memory.NoLyrics(2u, 19_000), memory.recall(uri, stamp))
    }

    @Test
    fun aCountIsCountedOnlyForTheFileAsItIs() {
        val uri = song(1).uri
        val other = stamp.copy(size = 999)
        counted(1, 2, other)
        // A caller with another stamp touches nothing of the row of the first.
        memory.beginAttempt(uri, stamp)
        assertEquals(0, memory.countFurtherFailure(uri, stamp, DAY))
        // Its beginAttempt replaced the row of the older file: the count started over.
        assertEquals(1, furtherFailures(1))
        // And a caller whose stamp is behind finds no row of its own: nothing is written.
        assertNull(memory.countFurtherFailure(uri, other, DAY))
        assertEquals(1, furtherFailures(1))
        memory.resetFurtherFailures(uri, other)
        assertEquals(1, furtherFailures(1))
    }

    @Test
    fun resettingTheCountStartsItOver() {
        val uri = song(1).uri
        counted(1, 3)
        memory.resetFurtherFailures(uri, stamp)
        assertEquals(0, furtherFailures(1))
        memory.beginAttempt(uri, stamp)
        assertEquals(0, memory.countFurtherFailure(uri, stamp, DAY))
    }

    @Test
    fun aRowThatOnlyHeldTheCountGoesWhenItIsReset() {
        val uri = song(1).uri
        counted(1, 1)
        memory.resetFurtherFailures(uri, stamp)
        // Nothing stays behind (the end of the next step removes the bare row).
        memory.beginAttempt(uri, stamp)
        memory.endAttempt(uri)
        assertEquals(0, rows(1))
    }

    private fun rows(id: Int): Int =
        db.readableDatabase
            .rawQuery(
                "SELECT COUNT(*) FROM pipeline WHERE uri = ?",
                arrayOf(song(id).uri.toString()),
            )
            .use {
                it.moveToFirst()
                it.getInt(0)
            }

    @Test
    fun theAppsOwnWritesMoveTheCountAlongWithTheStamp() {
        val written = FileStamp(1_200, 1_700_000_100, 43)
        counted(1, 2)
        memory.remember(song(2).uri, stamp, Memory.NoLyrics(1u, 20_000))
        counted(2, 1)
        memory.follow(song(1).uri, stamp, written)
        memory.follow(song(2).uri, stamp, written)
        assertEquals(2, furtherFailures(1))
        assertEquals(1, furtherFailures(2))
        memory.beginAttempt(song(1).uri, written)
        assertEquals(2, memory.countFurtherFailure(song(1).uri, written, DAY + 5))
    }

    @Test
    fun aChangeFromOutsideStartsTheCountOver() {
        val uri = song(1).uri
        counted(1, 2)
        val changed = stamp.copy(generationModified = 43)
        memory.beginAttempt(uri, changed)
        assertEquals(0, memory.countFurtherFailure(uri, changed, DAY))
    }

    @Test
    fun everyOutcomeThatReplacesTheRowDropsTheCountOnPurpose() {
        val dropped =
            listOf<(Uri) -> Unit>(
                { memory.remember(it, stamp, Memory.Waiting("w")) },
                { memory.remember(it, stamp, Memory.NoLyrics(1u, 20_000)) },
                { memory.remember(it, stamp, Memory.Failed) },
                { memory.remember(it, stamp, Memory.New) },
                { memory.rememberCheck(it, stamp, listOf(TimedLine(1_000u, "one"))) },
                { memory.rememberTakenBack(it, stamp) },
                { memory.rememberTakingBack(it) },
                { memory.settle(it, stamp) },
                { memory.forget(it) },
            )
        for ((index, drop) in dropped.withIndex()) {
            val id = index + 1
            counted(id, 2)
            drop(song(id).uri)
            memory.beginAttempt(song(id).uri, stamp)
            assertEquals("path $index", 0, memory.countFurtherFailure(song(id).uri, stamp, DAY + 9))
        }
    }

    @Test
    fun removingTheSongFromTheQueueDropsTheCount() {
        val queue = SongQueue(db)
        queue.enqueue("external_primary", listOf(song(1)), 2)
        counted(1, 2)
        queue.remove(song(1))
        assertEquals(0, rows(1))
    }

    @Test
    fun anAttemptTakenBackKeepsTheCountOfTheSong() {
        val uri = song(1).uri
        memory.beginAttempt(uri, stamp)
        memory.countFurtherFailure(uri, stamp, DAY)
        memory.takeBackAttempt(uri)
        assertEquals(1, furtherFailures(1))
        assertEquals(0, attempts(1))
        // A row that held nothing else but an attempt still goes.
        memory.beginAttempt(song(2).uri, stamp)
        memory.takeBackAttempt(song(2).uri)
        assertEquals(0, rows(2))
    }

    @Test
    fun aSongParkedAsFailedLosesItsCount() {
        val uri = song(1).uri
        counted(1, 2)
        repeat(3) { memory.beginAttempt(uri, stamp) }
        memory.attemptFailed(uri, stamp)
        assertEquals(Memory.Failed, memory.recall(uri, stamp))
        assertEquals(0, furtherFailures(1))
    }

    @Test
    fun aSecondFailureOnTheSameDayCountsNothing() {
        val uri = song(1).uri
        memory.beginAttempt(uri, stamp)
        assertEquals(0, memory.countFurtherFailure(uri, stamp, DAY))
        assertNull(memory.countFurtherFailure(uri, stamp, DAY))
        assertNull(memory.countFurtherFailure(uri, stamp, DAY))
        assertEquals(1, furtherFailures(1))
        assertEquals(1, memory.countFurtherFailure(uri, stamp, DAY + 1))
        assertEquals(2, furtherFailures(1))
    }

    @Test
    fun aClockSetBackCountsTheEarlierDayOnceAndNeverTwiceForOneDay() {
        val uri = song(1).uri
        memory.beginAttempt(uri, stamp)
        assertEquals(0, memory.countFurtherFailure(uri, stamp, DAY + 10))
        // Today is before the stored day: it counts (counting is not blocked until the calendar
        // catches up), once.
        assertEquals(1, memory.countFurtherFailure(uri, stamp, DAY))
        assertNull(memory.countFurtherFailure(uri, stamp, DAY))
        assertEquals(2, furtherFailures(1))
    }

    @Test
    fun resettingTheCountForgetsItsDayToo() {
        val uri = song(1).uri
        counted(1, 1)
        memory.resetFurtherFailures(uri, stamp)
        memory.beginAttempt(uri, stamp)
        // The day of the earlier count (DAY) counts again after the reset.
        assertEquals(0, memory.countFurtherFailure(uri, stamp, DAY))
    }

    @Test
    fun theDayMovesAlongWithTheStampSoTheAppsOwnWriteDoesNotMakeItCountTwice() {
        val written = FileStamp(1_200, 1_700_000_100, 43)
        counted(1, 1)
        memory.follow(song(1).uri, stamp, written)
        memory.beginAttempt(song(1).uri, written)
        assertNull(memory.countFurtherFailure(song(1).uri, written, DAY))
        assertEquals(1, furtherFailures(1))
    }

    @Test
    fun aChangeFromOutsideForgetsTheDayToo() {
        val uri = song(1).uri
        counted(1, 1)
        val changed = stamp.copy(generationModified = 43)
        memory.beginAttempt(uri, changed)
        assertEquals(0, memory.countFurtherFailure(uri, changed, DAY))
    }

    @Test
    fun aTextOfAnotherVersionWaitsWithItsMissesAndGoesAlongWithAWrite() {
        SongQueue(db).enqueue("external_primary", listOf(song(1)), 10)
        val other = Memory.WaitingOther("la la", 2u)
        val later = FileStamp(9, 9, 9)
        memory.remember(song(1).uri, stamp, other)
        assertEquals(other, memory.recall(song(1).uri, stamp))
        memory.follow(song(1).uri, stamp, later)
        assertEquals(other, memory.recall(song(1).uri, later))
        val waiting = memory.waiting().single()
        assertEquals(listOf("la la", true, 2u), listOf(waiting.text, waiting.other, waiting.misses))
        assertEquals(1, memory.toAlign())
    }

    @Test
    fun forgettingTheLyricsLeavesAFailureAndAWriteTakenBack() {
        val lyrics =
            listOf(Memory.NoLyrics(1u, 1), Memory.Waiting("la"), Memory.WaitingOther("la", 1u))
        for (kind in lyrics) {
            memory.remember(song(1).uri, stamp, kind)
            memory.forgetLyrics(song(1).uri)
            assertEquals(Memory.New, memory.recall(song(1).uri, stamp))
        }
        memory.remember(song(1).uri, stamp, Memory.Failed)
        memory.forgetLyrics(song(1).uri)
        assertEquals(Memory.Failed, memory.recall(song(1).uri, stamp))
    }
}
