package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.database.sqlite.transaction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SongQueueTest {
    private val primary = "external_primary"
    private val sdCard = "1234-abcd"
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "queue-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var queue: SongQueue

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        queue = SongQueue(db)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun song(id: Int, generation: Long) =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            "Music/",
            "track$id.mp3",
            "audio/mpeg",
            1_000L * id,
            generation,
        )

    private fun uris(songs: List<Song>) = songs.map { it.uri.lastPathSegment!!.toInt() }

    @Test
    fun toHandOverCountsWhatNextCanTakeAndNothingElse() {
        queue.enqueue(primary, listOf(song(1, 1), song(2, 2), song(3, 3), song(4, 4)), 5)
        queue.enqueue(primary, listOf(song(5, 6), song(6, 7), song(7, 8)), 9)
        queue.markDone(song(1, 1))
        queue.markSkipped(song(2, 2))
        queue.markWaiting(song(3, 3))
        queue.setAside(listOf(song(6, 7)))
        // Left: 4 (backlog) and 5, 7 (new); 6 is set aside, 1 to 3 are not queued.
        assertEquals(3, queue.toHandOver(includeBacklog = true))
        assertEquals(2, queue.toHandOver(includeBacklog = false))
        assertEquals(queue.next(10, true).size, queue.toHandOver(true))
        assertEquals(queue.next(10, false).size, queue.toHandOver(false))
        // The count that includes the set-aside one is the queue's, and differs.
        assertEquals(4, queue.queuedCount())
    }

    @Test
    fun setAsideCountCountsOnlyTheSongsSetAside() {
        queue.enqueue(primary, listOf(song(1, 1), song(2, 2), song(3, 3)), 5)
        assertEquals(0, queue.setAsideCount())
        queue.setAside(listOf(song(1, 1), song(3, 3)))
        assertEquals(2, queue.setAsideCount())
        queue.markDone(song(2, 2))
        assertEquals(2, queue.setAsideCount())
        queue.returnSetAside()
        assertEquals(0, queue.setAsideCount())
    }

    @Test
    fun unknownVolumeHasNoGeneration() {
        assertNull(queue.storedGeneration(primary))
    }

    @Test
    fun emptyQueueReturnsNothing() {
        assertEquals(emptyList<Song>(), queue.next(10))
        assertEquals(0, queue.queuedCount())
    }

    @Test
    fun unknownSongHasNoStateOrOrigin() {
        assertNull(queue.state(song(1, 1)))
        assertNull(queue.origin(song(1, 1)))
    }

    @Test
    fun firstFillIsAllBacklogAndSetsGeneration() {
        queue.enqueue(primary, listOf(song(1, 5), song(2, 9)), 9)
        assertEquals(9L, queue.storedGeneration(primary))
        assertEquals(2, queue.queuedCount())
        assertEquals(Origin.BACKLOG, queue.origin(song(1, 5)))
        assertEquals(Origin.BACKLOG, queue.origin(song(2, 9)))
        assertEquals(QueueState.QUEUED, queue.state(song(1, 5)))
    }

    @Test
    fun firstFillWithNoSongsStillSetsGeneration() {
        queue.enqueue(primary, emptyList(), 4)
        assertEquals(4L, queue.storedGeneration(primary))
    }

    @Test
    fun songRoundTripsThroughTheDatabase() {
        val original = song(3, 5)
        queue.enqueue(primary, listOf(original), 5)
        assertEquals(listOf(original), queue.next(10))
    }

    @Test
    fun laterFillQueuesUnknownUrisAsNewAndKeepsTheOriginOfKnownOnes() {
        queue.enqueue(primary, listOf(song(1, 5)), 5)
        queue.markDone(song(1, 5))
        // Song 2 is unknown with a low generationAdded (a download pending during an earlier run);
        // song 1 is known and done and comes back as modified: it is queued again.
        queue.enqueue(primary, listOf(song(1, 5), song(2, 3), song(3, 9)), 9)
        assertEquals(9L, queue.storedGeneration(primary))
        assertEquals(Origin.NEW, queue.origin(song(2, 3)))
        assertEquals(Origin.NEW, queue.origin(song(3, 9)))
        assertEquals(Origin.BACKLOG, queue.origin(song(1, 5)))
        assertEquals(QueueState.QUEUED, queue.state(song(1, 5)))
        assertEquals(3, queue.queuedCount())
    }

    @Test
    fun generationsArePerVolume() {
        queue.enqueue(primary, listOf(song(1, 5)), 5)
        queue.enqueue(sdCard, listOf(song(2, 1)), 1)
        assertEquals(Origin.BACKLOG, queue.origin(song(2, 1)))
        assertEquals(5L, queue.storedGeneration(primary))
        assertEquals(1L, queue.storedGeneration(sdCard))
    }

    @Test
    fun newComesBeforeBacklogAndEachGroupIsOrdered() {
        queue.enqueue(primary, listOf(song(2, 3), song(1, 3), song(3, 1)), 3)
        queue.enqueue(primary, listOf(song(6, 6), song(5, 5), song(4, 5)), 6)
        assertEquals(listOf(4, 5, 6, 3, 1, 2), uris(queue.next(10)))
    }

    @Test
    fun limitIsRespected() {
        queue.enqueue(primary, listOf(song(1, 1), song(2, 2), song(3, 3)), 3)
        assertEquals(listOf(1, 2), uris(queue.next(2)))
    }

    @Test
    fun doneAndSkippedLeaveTheQueue() {
        queue.enqueue(primary, listOf(song(1, 1), song(2, 2), song(3, 3)), 3)
        queue.markDone(song(1, 1))
        queue.markSkipped(song(2, 2))
        assertEquals(listOf(3), uris(queue.next(10)))
        assertEquals(1, queue.queuedCount())
        assertEquals(QueueState.DONE, queue.state(song(1, 1)))
        assertEquals(QueueState.SKIPPED, queue.state(song(2, 2)))
    }

    @Test
    fun removeDeletesTheRowAndLeavesTheOthers() {
        queue.enqueue(primary, listOf(song(1, 1), song(2, 2)), 2)
        queue.remove(song(1, 1))
        assertNull(queue.state(song(1, 1)))
        assertNull(queue.origin(song(1, 1)))
        assertEquals(listOf(2), uris(queue.next(10)))
        assertEquals(1, queue.queuedCount())
    }

    @Test
    fun removingAnUnknownSongChangesNothing() {
        queue.enqueue(primary, listOf(song(1, 1)), 1)
        queue.remove(song(9, 9))
        assertEquals(listOf(1), uris(queue.next(10)))
    }

    @Test
    fun requeueSkippedBringsEverySkippedSongBackAndLeavesTheRest() {
        queue.enqueue(primary, listOf(song(1, 1), song(2, 2), song(3, 3)), 5)
        queue.markSkipped(song(1, 1))
        queue.markSkipped(song(2, 2))
        queue.markDone(song(3, 3))
        queue.requeueSkipped()
        assertEquals(QueueState.QUEUED, queue.state(song(1, 1)))
        assertEquals(QueueState.QUEUED, queue.state(song(2, 2)))
        assertEquals(QueueState.DONE, queue.state(song(3, 3)))
        assertEquals(2, queue.queuedCount())
    }

    @Test
    fun requeueDoneBringsTheNamedDoneSongsBackWithTheirOriginAndLeavesTheRest() {
        queue.enqueue(primary, listOf(song(1, 1), song(2, 2), song(3, 3)), 5)
        queue.markDone(song(1, 1))
        queue.markDone(song(2, 2))
        queue.markSkipped(song(3, 3))
        queue.requeueDone(listOf(song(1, 1).uri, song(3, 3).uri, song(9, 9).uri))
        assertEquals(QueueState.QUEUED, queue.state(song(1, 1)))
        assertEquals(Origin.BACKLOG, queue.origin(song(1, 1)))
        assertEquals(QueueState.DONE, queue.state(song(2, 2)))
        assertEquals(QueueState.SKIPPED, queue.state(song(3, 3)))
        assertNull(queue.state(song(9, 9)))
    }

    @Test
    fun requeueBringsSkippedSongBackWithItsOrigin() {
        queue.enqueue(primary, listOf(song(1, 1)), 1)
        queue.enqueue(primary, listOf(song(2, 2)), 2)
        queue.markSkipped(song(2, 2))
        queue.requeue(song(2, 2))
        assertEquals(QueueState.QUEUED, queue.state(song(2, 2)))
        assertEquals(Origin.NEW, queue.origin(song(2, 2)))
        assertEquals(listOf(2, 1), uris(queue.next(10)))
    }

    @Test
    fun aSongDoneIsQueuedAgainByItsUriAndAnUnknownUriChangesNothing() {
        queue.enqueue(primary, listOf(song(1, 1), song(2, 2)), 1)
        queue.markDone(song(1, 1))
        queue.markDone(song(2, 2))
        queue.requeue(song(1, 1).uri)
        queue.requeue(song(9, 9).uri)
        assertEquals(setOf(song(1, 1).uri), queue.queuedUris())
        assertEquals(2, queue.all().size)
    }

    @Test
    fun duplicateUriIsNotInsertedTwiceAndKeepsItsOrigin() {
        queue.enqueue(primary, listOf(song(1, 1)), 1)
        queue.markDone(song(1, 1))
        queue.enqueue(sdCard, listOf(song(1, 1)), 1)
        assertEquals(1, queue.all().size)
        assertEquals(QueueState.QUEUED, queue.state(song(1, 1)))
        assertEquals(Origin.BACKLOG, queue.origin(song(1, 1)))
        assertEquals(1, queue.queuedCount())
    }

    @Test
    fun stateOriginAndGenerationSurviveReopening() {
        queue.enqueue(primary, listOf(song(1, 1), song(2, 2)), 2)
        queue.enqueue(primary, listOf(song(3, 3), song(4, 4)), 4)
        queue.markDone(song(1, 1))
        queue.markSkipped(song(4, 4))
        db.close()

        val reopened = SongQueue(QueueDatabase(context, name))
        assertEquals(4L, reopened.storedGeneration(primary))
        assertEquals(QueueState.DONE, reopened.state(song(1, 1)))
        assertEquals(QueueState.SKIPPED, reopened.state(song(4, 4)))
        assertEquals(Origin.NEW, reopened.origin(song(3, 3)))
        assertEquals(listOf(3, 2), uris(reopened.next(10)))
    }

    @Test
    fun inMemoryDatabaseWorks() {
        val memory = SongQueue(QueueDatabase(context, null))
        memory.enqueue(primary, listOf(song(1, 1)), 1)
        assertEquals(1, memory.queuedCount())
    }

    @Test
    fun queuedUrisAreTheSongsStillWaiting() {
        queue.enqueue(primary, listOf(song(1, 1), song(2, 2), song(3, 3)), 3)
        queue.markDone(song(1, 1))
        queue.markSkipped(song(2, 2))
        assertEquals(setOf(song(3, 3).uri), queue.queuedUris())
        queue.requeue(song(1, 1))
        assertEquals(setOf(song(1, 1).uri, song(3, 3).uri), queue.queuedUris())
    }

    @Test
    fun aKnownDoneSongAmongTheChangedRowsIsQueuedAgainWithItsOrigin() {
        queue.enqueue(primary, listOf(song(1, 5)), 5)
        queue.enqueue(primary, listOf(song(2, 6)), 6)
        queue.markDone(song(1, 5))
        queue.markDone(song(2, 6))
        queue.enqueue(primary, listOf(song(1, 5), song(2, 6)), 9)
        assertEquals(QueueState.QUEUED, queue.state(song(1, 5)))
        assertEquals(QueueState.QUEUED, queue.state(song(2, 6)))
        assertEquals(Origin.BACKLOG, queue.origin(song(1, 5)))
        assertEquals(Origin.NEW, queue.origin(song(2, 6)))
    }

    @Test
    fun aKnownSkippedSongStaysSkippedAndOthersAreNotTouched() {
        queue.enqueue(primary, listOf(song(1, 1), song(2, 2), song(3, 3)), 3)
        queue.markSkipped(song(1, 1))
        queue.markDone(song(3, 3))
        queue.enqueue(primary, listOf(song(1, 1), song(2, 2)), 9)
        assertEquals(QueueState.SKIPPED, queue.state(song(1, 1)))
        assertEquals(QueueState.QUEUED, queue.state(song(2, 2)))
        assertEquals(QueueState.DONE, queue.state(song(3, 3)))
    }

    private fun moved(id: Int, generation: Long) =
        song(id, generation)
            .copy(
                relativePath = "Download/Albums/",
                displayName = "new$id.flac",
                mimeType = "audio/flac",
            )

    @Test
    fun aKnownUriAmongTheChangedRowsTakesTheRowsFolderNameAndType() {
        queue.enqueue(primary, listOf(song(1, 1), song(2, 2), song(3, 3)), 3)
        queue.markSkipped(song(1, 1))
        queue.markDone(song(3, 3))
        queue.enqueue(primary, listOf(moved(1, 1), moved(2, 2), moved(3, 3)), 9)
        val all = queue.all().associateBy { it.uri }
        for (id in 1..3) {
            val now = all.getValue(song(id, 0).uri)
            assertEquals("Download/Albums/", now.relativePath)
            assertEquals("new$id.flac", now.displayName)
            assertEquals("audio/flac", now.mimeType)
        }
    }

    @Test
    fun aMovedSongKeepsItsStateOriginAndGenerationAddedAndIsHandedOverFromTheNewPlace() {
        queue.enqueue(primary, listOf(song(1, 1)), 1)
        queue.enqueue(primary, listOf(song(2, 2)), 2)
        queue.markSkipped(song(1, 1))
        queue.enqueue(primary, listOf(moved(1, 7), moved(2, 7)), 9)
        assertEquals(QueueState.SKIPPED, queue.state(song(1, 1)))
        assertEquals(Origin.BACKLOG, queue.origin(song(1, 1)))
        assertEquals(Origin.NEW, queue.origin(song(2, 2)))
        val next = queue.next(1).single()
        assertEquals(moved(2, 2), next)
        // The `.lrc` goes next to the file where it is now.
        assertEquals("Download/Albums/", lrcPlacement(next).relativePath)
        assertEquals("new2.lrc", lrcPlacement(next).displayName)
    }

    private val own = FileStamp(5_000, 1_700_000_000, 80)

    private fun stampsOf(vararg pairs: Pair<Song, FileStamp>) = pairs.associate { (song, stamp) ->
        song.uri to stamp
    }

    private fun doneWithKeptStamp(id: Int = 1) {
        queue.enqueue(primary, listOf(song(id, 5)), 5)
        queue.markDone(song(id, 5))
        queue.keep(song(id, 5).uri, own)
    }

    @Test
    fun aKeptStampRoundTripsAndNullClearsIt() {
        queue.enqueue(primary, listOf(song(1, 5)), 5)
        assertNull(queue.keptStamp(song(1, 5).uri))
        queue.keep(song(1, 5).uri, own)
        assertEquals(own, queue.keptStamp(song(1, 5).uri))
        queue.keep(song(1, 5).uri, null)
        assertNull(queue.keptStamp(song(1, 5).uri))
        queue.keep(song(9, 5).uri, own)
        assertNull(queue.keptStamp(song(9, 5).uri))
    }

    @Test
    fun aDoneSongWhoseStampIsTheKeptOneStaysDoneAmongTheChangedRows() {
        doneWithKeptStamp()
        queue.enqueue(primary, listOf(song(1, 5)), 9, stampsOf(song(1, 5) to own))
        assertEquals(QueueState.DONE, queue.state(song(1, 5)))
        assertEquals(0, queue.queuedCount())
        assertEquals(9L, queue.storedGeneration(primary))
    }

    @Test
    fun aDoneSongWhoseStampDiffersInAnyPartIsQueuedAgain() {
        val foreign =
            listOf(
                own.copy(size = own.size + 1),
                own.copy(dateModified = own.dateModified + 1),
                own.copy(generationModified = own.generationModified + 1),
            )
        for ((i, stamp) in foreign.withIndex()) {
            val id = i + 1
            doneWithKeptStamp(id)
            val origin = queue.origin(song(id, 5))
            queue.enqueue(primary, listOf(song(id, 5)), 9, stampsOf(song(id, 5) to stamp))
            assertEquals("variant $i", QueueState.QUEUED, queue.state(song(id, 5)))
            assertEquals(origin, queue.origin(song(id, 5)))
        }
    }

    @Test
    fun aDoneSongWithoutAKeptStampIsQueuedAgainAsBefore() {
        queue.enqueue(primary, listOf(song(1, 5)), 5)
        queue.markDone(song(1, 5))
        queue.enqueue(primary, listOf(song(1, 5)), 9, stampsOf(song(1, 5) to own))
        assertEquals(QueueState.QUEUED, queue.state(song(1, 5)))
    }

    @Test
    fun aDoneSongWhoseCurrentStampIsUnknownIsQueuedAgain() {
        doneWithKeptStamp()
        queue.enqueue(primary, listOf(song(1, 5)), 9)
        assertEquals(QueueState.QUEUED, queue.state(song(1, 5)))
    }

    @Test
    fun theKeptStampOnlyHoldsBackASongThatIsDone() {
        queue.enqueue(primary, listOf(song(1, 5), song(2, 6)), 6)
        queue.markSkipped(song(1, 5))
        queue.keep(song(1, 5).uri, own)
        queue.keep(song(2, 6).uri, own)
        queue.enqueue(primary, listOf(song(1, 5), song(2, 6)), 9, stampsOf(song(1, 5) to own))
        assertEquals(QueueState.SKIPPED, queue.state(song(1, 5)))
        assertEquals(QueueState.QUEUED, queue.state(song(2, 6)))
    }

    private fun remember(vararg ids: Int) {
        for (id in ids) {
            db.writableDatabase.execSQL(
                "INSERT INTO pipeline (uri, size, date_modified, generation_modified, outcome) " +
                    "VALUES ('content://media/external/audio/media/$id', 1, 1, 1, 'failed')",
            )
        }
    }

    private fun remembered(): List<Int> =
        db.readableDatabase.rawQuery("SELECT uri FROM pipeline ORDER BY uri", null).use {
            buildList {
                while (it.moveToNext()) add(it.getString(0).substringAfterLast('/').toInt())
            }
        }

    @Test
    fun removingASongTakesItsMemoryWithIt() {
        queue.enqueue(primary, listOf(song(1, 1), song(2, 2)), 2)
        remember(1, 2)
        queue.remove(song(1, 1))
        assertEquals(listOf(2), remembered())
    }

    @Test
    fun forgetOrphanedMemoryDropsRowsOfUnknownSongsOnly() {
        queue.enqueue(primary, listOf(song(1, 1)), 1)
        remember(1, 8, 9)
        queue.forgetOrphanedMemory()
        assertEquals(listOf(1), remembered())
    }

    @Test
    fun aSongSetAsideStaysQueuedButIsNotHandedOutUntilItIsBroughtBack() {
        queue.enqueue(primary, listOf(song(1, 1), song(2, 2), song(3, 3)), 3)
        queue.markSkipped(song(1, 1))
        queue.setAside(listOf(song(1, 1), song(2, 2)))
        assertEquals(listOf(3), uris(queue.next(10)))
        assertEquals(QueueState.QUEUED, queue.state(song(1, 1)))
        assertEquals(3, queue.queuedCount())
        // Queueing the skipped songs again does not bring it back.
        queue.requeueSkipped()
        assertEquals(listOf(3), uris(queue.next(10)))
        assertEquals(2, queue.returnSetAside())
        assertEquals(listOf(1, 2, 3), uris(queue.next(10)))
        assertEquals(0, queue.returnSetAside())
    }

    @Test
    fun theUpgradeFromVersionSevenKeepsTheSongsAndNoneIsSetAside() {
        db.close()
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { v7 ->
            createVersionThreeIndex(v7)
            v7.execSQL(
                """
                CREATE TABLE songs (uri TEXT PRIMARY KEY, volume TEXT NOT NULL, relative_path TEXT,
                    display_name TEXT, mime_type TEXT, duration_ms INTEGER, generation_added INTEGER,
                    origin TEXT NOT NULL, state TEXT NOT NULL, kept_size INTEGER,
                    kept_date_modified INTEGER, kept_generation_modified INTEGER)
                """
                    .trimIndent(),
            )
            v7.execSQL(
                "INSERT INTO songs VALUES ('${song(1, 1).uri}', 'external_primary', 'Music/', " +
                    "'track1.mp3', 'audio/mpeg', 1000, 1, 'NEW', 'QUEUED', NULL, NULL, NULL)",
            )
            // Version 7 brought the safety table (the upgrade to 10 extends it).
            v7.execSQL(
                """
                CREATE TABLE safety (id INTEGER PRIMARY KEY AUTOINCREMENT, uri TEXT NOT NULL,
                    copy TEXT NOT NULL, size INTEGER NOT NULL, date_modified INTEGER NOT NULL,
                    generation_modified INTEGER NOT NULL, state TEXT NOT NULL,
                    created_at INTEGER NOT NULL)
                """
                    .trimIndent(),
            )
            createVersionTenPipeline(v7)
            createOldGenerations(v7)
            v7.version = 7
        }
        db = QueueDatabase(context, name)
        queue = SongQueue(db)
        assertEquals(listOf(1), uris(queue.next(10)))
        queue.setAside(queue.next(10))
        assertEquals(emptyList<Song>(), queue.next(10))
    }

    @Test
    fun requeueingInACallersTransactionPutsADoneOrSkippedSongBackToWorkKeepingItsOrigin() {
        queue.enqueue(primary, listOf(song(1, 5), song(2, 9)), 9)
        queue.markDone(song(1, 5))
        queue.markSkipped(song(2, 9))
        assertEquals(0, queue.queuedCount())

        val moved =
            db.writableDatabase.transaction {
                queue.requeueIn(this, song(1, 5).uri) + queue.requeueIn(this, song(2, 9).uri)
            }

        assertEquals(2, moved)
        assertEquals(2, queue.queuedCount())
        assertEquals(Origin.BACKLOG, queue.origin(song(1, 5)))
    }

    @Test
    fun requeueingASongTheQueueDoesNotKnowChangesNothingAndCountsZero() {
        queue.enqueue(primary, listOf(song(1, 5)), 5)
        queue.markDone(song(1, 5))

        val moved = db.writableDatabase.transaction { queue.requeueIn(this, song(7, 1).uri) }

        assertEquals(0, moved)
        assertEquals(QueueState.DONE, queue.state(song(1, 5)))
        assertNull(queue.state(song(7, 1)))
    }

    @Test
    fun requeueingInATransactionThatIsRolledBackLeavesTheSongWhereItWas() {
        queue.enqueue(primary, listOf(song(1, 5)), 5)
        queue.markDone(song(1, 5))

        assertThrows(IllegalStateException::class.java) {
            db.writableDatabase.transaction {
                queue.requeueIn(this, song(1, 5).uri)
                throw IllegalStateException("the rest of the transaction failed")
            }
        }

        assertEquals(QueueState.DONE, queue.state(song(1, 5)))
        assertEquals(0, queue.queuedCount())
    }

    private fun tapRequeue(uri: Uri): Int =
        db.writableDatabase.let { w ->
            w.beginTransaction()
            try {
                queue.requeueIn(w, uri).also { w.setTransactionSuccessful() }
            } finally {
                w.endTransaction()
            }
        }

    @Test
    fun theOwnersTapRaisesTheCounterAndEndingASongGivesWayToIt() {
        val a = song(1, 1)
        queue.enqueue(primary, listOf(a), 1)
        assertEquals(0, queue.requeues(a.uri))
        val seen = queue.requeues(a.uri)
        // The counter moves while the run has the song: its end changes nothing and drops its
        // notes.
        assertEquals(1, tapRequeue(a.uri))
        val dropped = mutableListOf<Uri>()
        assertFalse(queue.end(a, QueueState.DONE, seen) { dropped += it })
        assertEquals(QueueState.QUEUED, queue.state(a))
        assertEquals(listOf(a.uri), dropped)
        assertEquals(1, queue.requeues(a.uri))
        // A run that took it after the tap ends it.
        assertTrue(queue.end(a, QueueState.DONE, queue.requeues(a.uri)) { dropped += it })
        assertEquals(QueueState.DONE, queue.state(a))
        assertEquals(1, dropped.size)
        // Without a counter nothing is compared; an unknown song is left alone; the tap says 0.
        assertTrue(queue.end(a, QueueState.SKIPPED, null))
        assertEquals(QueueState.SKIPPED, queue.state(a))
        val gone = song(9, 9)
        assertTrue(queue.end(gone, QueueState.DONE, 0) { dropped += it })
        assertEquals(1, dropped.size)
        assertEquals(null, queue.state(gone))
        assertEquals(0, tapRequeue(gone.uri))
    }

    @Test
    fun aDropThatFailsRollsBackTheCheckSoTheEndIsAllOrNothing() {
        val a = song(1, 1)
        queue.enqueue(primary, listOf(a), 1)
        val seen = queue.requeues(a.uri)
        tapRequeue(a.uri)
        assertThrows(IllegalStateException::class.java) {
            queue.end(a, QueueState.DONE, seen) { error("the database is full") }
        }
        assertEquals(QueueState.QUEUED, queue.state(a))
        // The same for the service's check, which sets no state.
        val dropped = mutableListOf<Uri>()
        assertFalse(queue.settle(a.uri, seen) { dropped += it })
        assertTrue(queue.settle(a.uri, queue.requeues(a.uri)) { dropped += it })
        assertTrue(queue.settle(a.uri, null) { dropped += it })
        assertEquals(listOf(a.uri), dropped)
    }
}
