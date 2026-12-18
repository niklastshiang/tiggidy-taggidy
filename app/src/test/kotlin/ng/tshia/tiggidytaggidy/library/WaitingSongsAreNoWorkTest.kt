package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * A song that waits for the app's write grant is no work for a charger and none for the alignment
 * service (SPEC-write-grants 3): not counted by what `pipeline` has left to align, not by the job's
 * "work left", and counted again when the song is back in the queue.
 */
@RunWith(RobolectricTestRunner::class)
class WaitingSongsAreNoWorkTest {
    private val primary = "external_primary"
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "no-work-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var queue: SongQueue
    private lateinit var memory: PipelineMemory
    private val stamp = FileStamp(1, 2, 3)

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        queue = SongQueue(db)
        memory = PipelineMemory(db)
        // The first fill is all backlog; the songs after it are new.
        queue.enqueue(primary, listOf(song(100, 1)), 1)
        queue.markDone(song(100, 1))
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun song(id: Int, generation: Long = 2) =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            "Music/",
            "track$id.mp3",
            "audio/mpeg",
            1_000L * id,
            generation,
        )

    /** A song the job looked up earlier: it waits for the alignment, and is done for the queue. */
    private fun awaitingAlignment(id: Int) {
        queue.enqueue(primary, listOf(song(id)), 2)
        queue.markDone(song(id))
        memory.remember(song(id).uri, stamp, Memory.Waiting("la la"))
    }

    private fun setState(id: Int, state: QueueState) {
        db.writableDatabase.execSQL(
            "UPDATE songs SET state = '${state.name}' WHERE uri = '${song(id).uri}'",
        )
    }

    @Test
    fun theSongsToAlignLeaveOutThoseThatWaitForAGrantAndCountThemAgainWhenTheyAreBack() {
        awaitingAlignment(1)
        awaitingAlignment(2)
        assertEquals(2, memory.toAlign(false))
        setState(1, QueueState.WAITING_FOR_GRANT)
        assertEquals(1, memory.toAlign(false))
        assertEquals(listOf(song(2).uri), memory.waiting(false).map { it.song.uri })
        queue.returnWaiting(listOf(song(1).uri))
        // Back in the queue it is a queued song: the job looks at it first.
        assertEquals(2, memory.toAlign(false))
    }

    @Test
    fun theSongsToCheckLeaveOutThoseThatWaitForAGrantToo() {
        queue.enqueue(primary, listOf(song(1)), 2)
        queue.markDone(song(1))
        memory.rememberCheck(
            song(1).uri,
            stamp,
            listOf(ng.tshia.tiggidytaggidy.core.TimedLine(1_000u, "one")),
        )
        assertEquals(1, memory.checks(false).size)
        setState(1, QueueState.WAITING_FOR_GRANT)
        assertEquals(0, memory.checks(false).size)
    }

    @Test
    fun aSongWhoseTempoIsDueIsNoWorkLeftWhileItWaitsForAGrant() {
        SongIndex(db).put(TestRows.complete(1))
        queue.enqueue(primary, listOf(song(1)), 2)
        queue.markDone(song(1))
        val factory = LibraryWorkerFactory(context)
        assertTrue(factory.workLeft(db))
        setState(1, QueueState.WAITING_FOR_GRANT)
        assertFalse(factory.workLeft(db))
    }

    /** A context whose system says that exactly the songs of [system] have a write grant. */
    private fun withGrants(system: MutableSet<Uri>) =
        object : android.content.ContextWrapper(context) {
            override fun checkUriPermission(uri: Uri, pid: Int, uid: Int, flags: Int): Int =
                if (uri in system) {
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                } else {
                    android.content.pm.PackageManager.PERMISSION_DENIED
                }
        }

    @Test
    fun aSongAwaitingItsAlignmentWithoutAGrantIsNoWorkLeftForAChargerEitherAndIsOneWithIt() {
        // The automatic mode: the manual mode writes nothing and needs no grant.
        ng.tshia.tiggidytaggidy.shell.settings.settingsStore(context).writeMode =
            WriteMode.AUTOMATIC
        awaitingAlignment(1)
        val system = mutableSetOf<Uri>()
        val factory = LibraryWorkerFactory(withGrants(system))
        // Aligning it would cost minutes of battery and the result could not be written.
        assertFalse(factory.workLeft(db))
        system += song(1).uri
        assertTrue(factory.workLeft(db))
        system.clear()
        assertFalse(factory.workLeft(db))
    }

    @Test
    fun theJobHasNoWorkLeftForAChargerBecauseOfASongThatWaitsForAGrant() {
        val factory = LibraryWorkerFactory(context)
        assertFalse(factory.workLeft(db))
        awaitingAlignment(1)
        assertTrue(factory.workLeft(db))
        setState(1, QueueState.WAITING_FOR_GRANT)
        assertFalse(factory.workLeft(db))
        setState(1, QueueState.DONE)
        assertTrue(factory.workLeft(db))
    }
}
