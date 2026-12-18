package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The queue state of a song that waits for the app's write grant (SPEC-write-grants 3, and "Who can
 * change what"): who sets it, who ends it, and every way a write ends and every holder of the
 * file's stamp, as one table (CLAUDE.md, "Memories": nothing is un-queued on the word of a stamp
 * that may be behind; a change touches only the rows of its caller, in one transaction).
 */
@RunWith(RobolectricTestRunner::class)
class WaitingForGrantTest {
    private val primary = "external_primary"
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "waiting-test-${System.nanoTime()}.db"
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

    private fun song(id: Int, generation: Long = 5) =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            "Music/",
            "track$id.mp3",
            "audio/mpeg",
            1_000L * id,
            generation,
        )

    private val own = FileStamp(5_000, 1_700_000_000, 80)
    private val other = FileStamp(5_001, 1_700_000_001, 81)

    private fun waiting(vararg ids: Int) {
        queue.enqueue(primary, ids.map { song(it) }, 5)
        ids.forEach { queue.markWaiting(song(it)) }
    }

    @Test
    fun onlyAQueuedSongIsSetAsideAsWaitingWhateverElseItIs() {
        queue.enqueue(primary, (1..3).map { song(it) }, 5)
        queue.markDone(song(1))
        queue.markSkipped(song(2))
        for (id in 1..3) queue.markWaiting(song(id))
        assertEquals(QueueState.DONE, queue.state(song(1)))
        assertEquals(QueueState.SKIPPED, queue.state(song(2)))
        assertEquals(QueueState.WAITING_FOR_GRANT, queue.state(song(3)))
        // A song the queue does not know is not made known.
        queue.markWaiting(song(9))
        assertNull(queue.state(song(9)))
    }

    @Test
    fun aWaitingSongIsNotNextNotQueuedAndNotCountedButIsListedAsWaiting() {
        queue.enqueue(primary, listOf(song(1), song(2)), 5)
        queue.markWaiting(song(1))
        assertEquals(listOf(song(2)), queue.next(10))
        assertEquals(setOf(song(2).uri), queue.queuedUris())
        assertEquals(1, queue.queuedCount())
        assertEquals(setOf(song(1).uri), queue.waitingUris())
        // The index still knows it: it is a song in scope.
        assertEquals(setOf(song(1).uri, song(2).uri), queue.all().map { it.uri }.toSet())
    }

    @Test
    fun theRunsOwnRequeueingsDoNotWakeAWaitingSong() {
        waiting(1)
        queue.requeueSkipped()
        queue.requeueDone(listOf(song(1).uri))
        queue.setAside(emptyList())
        queue.returnSetAside()
        assertEquals(QueueState.WAITING_FOR_GRANT, queue.state(song(1)))
    }

    @Test
    fun returningWaitingSongsTouchesOnlyRowsThatAreWaitingAndKeepsTheirOrigin() {
        queue.enqueue(primary, (1..4).map { song(it) }, 5)
        queue.markWaiting(song(1))
        queue.markWaiting(song(2))
        queue.markDone(song(3))
        val back = queue.returnWaiting(listOf(song(1).uri, song(3).uri, song(4).uri, song(9).uri))
        assertEquals(1, back)
        assertEquals(QueueState.QUEUED, queue.state(song(1)))
        assertEquals(Origin.BACKLOG, queue.origin(song(1)))
        // Still waiting: it was not asked for. Done stays done, queued stays queued.
        assertEquals(QueueState.WAITING_FOR_GRANT, queue.state(song(2)))
        assertEquals(QueueState.DONE, queue.state(song(3)))
        assertEquals(QueueState.QUEUED, queue.state(song(4)))
        assertNull(queue.state(song(9)))
    }

    @Test
    fun aWaitingSongWhoseFileChangedFromOutsideIsQueuedAgainAndItsOriginStays() {
        waiting(1)
        queue.enqueue(primary, listOf(song(1)), 9)
        assertEquals(QueueState.QUEUED, queue.state(song(1)))
        assertEquals(Origin.BACKLOG, queue.origin(song(1)))
    }

    @Test
    fun aWaitingSongWhoseStampIsTheOneTheAppsOwnWriteKeptStaysWaiting() {
        waiting(1)
        queue.keep(song(1).uri, own)
        queue.enqueue(primary, listOf(song(1)), 9, mapOf(song(1).uri to own))
        assertEquals(QueueState.WAITING_FOR_GRANT, queue.state(song(1)))
        // A stamp that is not the kept one is a change from outside.
        queue.enqueue(primary, listOf(song(1)), 12, mapOf(song(1).uri to other))
        assertEquals(QueueState.QUEUED, queue.state(song(1)))
    }

    @Test
    fun aWaitingSongThatLeftTheIndexIsRemovedWithItsMemory() {
        waiting(1)
        db.writableDatabase.execSQL(
            "INSERT INTO pipeline (uri, size, date_modified, generation_modified, outcome) " +
                "VALUES ('${song(1).uri}', 1, 1, 1, 'failed')",
        )
        queue.remove(song(1))
        assertNull(queue.state(song(1)))
        assertEquals(emptySet<Uri>(), queue.waitingUris())
        queue.forgetOrphanedMemory()
    }

    /**
     * Every way a write of the app can end and every holder of the file's stamp, as the queue sees
     * it: none of them moves a queued song into the waiting state or a waiting song out of it. The
     * write's own bookkeeping reaches the queue only through [SongQueue.keep] (the new stamp, or
     * nothing when the file was put back, stopped or killed mid-write), the index's report of the
     * write through [SongQueue.enqueue] with the stamp the file has.
     */
    @Test
    fun noEndOfAWriteAndNoHolderOfTheStampChangesTheWaitingState() {
        val ways: Map<String, (Song) -> Unit> =
            mapOf(
                "written: the stamp it left is kept" to { s -> queue.keep(s.uri, own) },
                "put back: the copy's stamp is kept" to { s -> queue.keep(s.uri, other) },
                "stopped: nothing is kept" to { s -> queue.keep(s.uri, null) },
                "killed: nothing happens, the index reports it later" to { _ -> },
                "the view settles the stamp it holds" to { s -> queue.keep(s.uri, own) },
                "the restore (undo) follows the stamp" to { s -> queue.keep(s.uri, other) },
                "the swipe (cover) follows the stamp" to { s -> queue.keep(s.uri, own) },
                "the job reads its song" to
                    { s ->
                        queue.next(10)
                        queue.state(s)
                    },
                "a pass takes grants of other songs" to
                    { _ ->
                        queue.returnWaiting(listOf(song(9).uri))
                    },
            )
        for ((way, action) in ways) {
            val before = QueueState.WAITING_FOR_GRANT
            waiting(1)
            queue.enqueue(primary, listOf(song(2)), 5)
            action(song(1))
            action(song(2))
            assertEquals(way, before, queue.state(song(1)))
            assertEquals(way, QueueState.QUEUED, queue.state(song(2)))
            queue.remove(song(1))
            queue.remove(song(2))
        }
    }

    @Test
    fun theIndexsReportOfTheAppsOwnWriteLeavesAWaitingSongAloneButAChangedFileDoesNot() {
        // A song written earlier (done, kept stamp), then queued and set aside as waiting; the
        // index
        // reports the late stamp of that earlier write: nothing changes.
        queue.enqueue(primary, listOf(song(1)), 5)
        queue.markDone(song(1))
        queue.keep(song(1).uri, own)
        queue.requeue(song(1))
        queue.markWaiting(song(1))
        queue.enqueue(primary, listOf(song(1)), 9, mapOf(song(1).uri to own))
        assertEquals(QueueState.WAITING_FOR_GRANT, queue.state(song(1)))
        queue.enqueue(primary, listOf(song(1)), 12, mapOf(song(1).uri to other))
        assertEquals(QueueState.QUEUED, queue.state(song(1)))
    }

    @Test
    fun aDoneSongWithoutAKeptStampIsStillQueuedAgainWhenItsFileChanged() {
        queue.enqueue(primary, listOf(song(1)), 5)
        queue.markDone(song(1))
        queue.enqueue(primary, listOf(song(1)), 9)
        assertEquals(QueueState.QUEUED, queue.state(song(1)))
    }
}
