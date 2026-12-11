package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import java.io.File
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.cover.Kept
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The covers the swipe found are counted in the room the settings show for the undo data
 * (SPEC-cover 13, from release 6 on). The spec says nothing of "Delete undo data" clearing them, so
 * it does not.
 */
@RunWith(RobolectricTestRunner::class)
class UndoCoversFoundTest {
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
    fun deleteUndoDataAndForgettingASongLeaveTheCoversFound() {
        val store = undoStore(context)
        found.remember(uri, stamp, listOf(front(5)))
        store.forget(uri)
        store.clear()
        assertEquals(1, found.recall(uri, stamp).size)
    }
}
