package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import java.io.File
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.cover.Kept
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The covers the swipe found are counted in the room the settings show for the undo data
 * (SPEC-cover 13, from release 6 on), and "Delete undo data" deletes them too (owner, 2026-12-11),
 * so the room counted is the room freed. Forgetting one song leaves them.
 */
@RunWith(RobolectricTestRunner::class)
class UndoCoversFoundTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase.shared(context)
    private val found = CoversFound(db, File(context.filesDir, "covers/found"))
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val stamp = FileStamp(1, 2, 3)

    @After
    fun tearDown() {
        found.drop(uri)
    }

    private fun front(size: Int) =
        Kept(Candidate.FromArchive(ByteArray(size) { 1 }, "release/r", "LP", 1990, false))

    @Test
    fun theRoomTheUndoDataTakesCountsTheCoversFound() {
        val store = undoStore(context)
        val without = store.bytes()
        found.remember(uri, stamp, listOf(front(5), front(7)))
        assertEquals(without + 12, store.bytes())
    }

    @Test
    fun forgettingASongLeavesTheCoversFound() {
        val store = undoStore(context)
        found.remember(uri, stamp, listOf(front(5)))
        store.forget(uri)
        assertEquals(1, found.recall(uri, stamp).size)
    }

    @Test
    fun deleteUndoDataDeletesTheCoversFoundWithTheirFilesAndRowsAndTheRoomDrops() {
        val store = undoStore(context)
        val folder = File(context.filesDir, "covers/found")
        val other = Uri.parse("content://media/external/audio/media/2")
        found.remember(uri, stamp, listOf(front(5), front(7)))
        found.remember(other, stamp, listOf(front(3)))
        val bytes = store.bytes()
        assertEquals(true, bytes >= 15)
        store.clear()
        assertEquals(bytes - 15, store.bytes())
        assertEquals(0, folder.listFiles()?.size ?: 0)
        assertEquals(emptyList<Kept>(), found.open(uri, stamp))
        assertEquals(emptyList<Kept>(), found.open(other, stamp))
    }

    @Test
    fun deletingTheUndoDataWritesNothingToTheSongFile() {
        val song = File(context.filesDir, "song.mp3").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        song.setLastModified(1_000_000)
        found.remember(uri, stamp, listOf(front(5)))
        undoStore(context).clear()
        assertEquals(listOf<Byte>(1, 2, 3), song.readBytes().toList())
        assertEquals(1_000_000L, song.lastModified())
        song.delete()
    }
}
