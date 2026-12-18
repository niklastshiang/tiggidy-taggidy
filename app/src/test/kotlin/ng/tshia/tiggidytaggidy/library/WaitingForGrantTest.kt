package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    private val dir = Files.createTempDirectory("tiggidy-waiting").toFile()
    private val real = mutableMapOf<Uri, File>()
    private var clock = 1_000L
    private val lines = listOf(TimedLine(1_000u, "one"))

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        queue = SongQueue(db)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
        dir.deleteRecursively()
    }

    // The real write, the real put-back, the real undo and a real kill, over real files: the
    // table below runs them for a waiting song and a queued one (CLAUDE.md, "Memories").

    /** The songs as real files whose stamp moves with every change. */
    private inner class Disk(private val inner: ContentFiles = ContentFiles(real)) :
        MediaFiles by inner {
        /** The media index learns of a write when its descriptor is closed: every open bumps it. */
        private val bumps = mutableMapOf<Uri, Long>()

        override fun stamp(uri: Uri): FileStamp? =
            real[uri]
                ?.takeIf { it.exists() }
                ?.let {
                    FileStamp(
                        it.length(),
                        it.readBytes().contentHashCode().toLong(),
                        bumps[uri] ?: 1,
                    )
                }

        override fun openWrite(uri: Uri): ParcelFileDescriptor? =
            inner.openWrite(uri)?.let { opened ->
                object : ParcelFileDescriptor(opened) {
                    override fun close() {
                        super.close()
                        bumps[uri] = (bumps[uri] ?: 1) + 1
                    }
                }
            }
    }

    private val disk = Disk()
    private val parts = UndoParts(File(dir, "undo")) { Long.MAX_VALUE }
    private val copies = SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE }

    private fun steps() = UndoSteps(db) { clock }

    private fun guard() =
        WriteGuard(
            copies,
            SafetyRows(db),
            ::inspectWithCore,
            active = ActiveWrites(),
            undo = UndoStore(parts, steps()),
            // As the real wiring: a file the repair put back or left alone keeps its new stamp.
            settled = { row, stamp -> queue.keep(row.uri, stamp) },
        )

    private fun write(s: Song, edit: (ParcelFileDescriptor) -> Unit): WriteResult = runBlocking {
        if (s.uri !in real) {
            real[s.uri] = File(dir, s.displayName).apply { writeBytes(silentMp3Bytes()) }
        }
        val result = SongResult(s, disk.stamp(s.uri)!!, edit, null, lines)
        MediaLibrary(disk, queue, guard(), settle = {})
            .write(listOf(result))
            .results
            .getValue(s.uri)
    }

    private fun damage(descriptor: ParcelFileDescriptor) {
        FileOutputStream(descriptor.fileDescriptor).channel.apply {
            position(0)
            write(ByteBuffer.wrap(ByteArray(64) { 9 }))
        }
    }

    /** The media index tells the queue what stamp the file has now (the app's own write kept). */
    private fun indexReports(s: Song) {
        queue.enqueue(primary, listOf(s), 9, mapOf(s.uri to disk.stamp(s.uri)!!))
    }

    private fun restart() {
        db.close()
        db = QueueDatabase(context, name)
        queue = SongQueue(db)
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
                "written: the stamp it left is kept" to
                    { s ->
                        assertEquals(WriteResult.WRITTEN, write(s, syncedLyricsEdit(lines)))
                        indexReports(s)
                    },
                "put back: the check failed and the copy went back over the file" to
                    { s ->
                        val stepsBefore = steps().all().size
                        assertEquals(WriteResult.FAILED, write(s, ::damage))
                        // A write that was put back leaves no undo step.
                        assertEquals(stepsBefore, steps().all().size)
                        indexReports(s)
                    },
                "stopped: nothing is kept" to { s -> queue.keep(s.uri, null) },
                "killed: the write dies in the middle, the next start puts the file back" to
                    { s ->
                        val died = runCatching {
                            write(s) { d ->
                                damage(d)
                                throw Error("killed")
                            }
                        }
                        assertTrue(died.exceptionOrNull() is Error)
                        assertEquals(1, SafetyRows(db).writing().size)
                        restart()
                        runBlocking { guard().restoreInterrupted(disk) }
                        assertEquals(emptyList<SafetyRow>(), SafetyRows(db).writing())
                        indexReports(s)
                    },
                "the view settles the stamp it holds" to { s -> queue.keep(s.uri, own) },
                "the restore (undo) takes the written lyrics back" to
                    { s ->
                        assertEquals(WriteResult.WRITTEN, write(s, syncedLyricsEdit(lines)))
                        val taken = runBlocking {
                            UndoTaker(disk, steps(), parts, copies, SafetyRows(db), queue)
                                .takeBack(s)
                        }
                        assertEquals(TakeBackResult.TAKEN_BACK, taken.result)
                        indexReports(s)
                    },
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
            real.values.forEach { it.delete() }
            real.clear()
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
