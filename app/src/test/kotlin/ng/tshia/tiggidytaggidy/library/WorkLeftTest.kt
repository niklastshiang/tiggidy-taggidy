package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The summary of work left that the status card counts with (SPEC-status 5 and 7). */
@RunWith(RobolectricTestRunner::class)
class WorkLeftTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "work-left-test-${System.nanoTime()}.db"
    private val db = QueueDatabase(context, name)
    private val queue = SongQueue(db)

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
        existingSongsStore(context).workOnExisting = true
    }

    private fun song(id: Int) =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            "Music/",
            "track$id.mp3",
            "audio/mpeg",
            1_000L,
            id.toLong(),
        )

    @Test
    fun anEmptyQueueHasNoWorkLeft() {
        assertEquals(0, songsWithWorkLeft(context, db))
    }

    @Test
    fun queuedAndSetAsideSongsCountButDoneOnesAndOnesWaitingForTheAppDoNot() {
        queue.enqueue("external_primary", (1..6).map(::song), 6)
        queue.setAside(listOf(song(1)))
        queue.markWaiting(song(2))
        queue.markDone(song(3))
        queue.markSkipped(song(4))
        // 1 (set aside) and 5 and 6 (queued) are work left; 2 waits for the app; 3 and 4 are over.
        assertEquals(3, songsWithWorkLeft(context, db))
    }

    @Test
    fun theBacklogCountsOnlyWhileExistingSongsAreWorkedOn() {
        queue.enqueue("external_primary", (1..3).map(::song), 3)
        queue.enqueue("external_primary", listOf(song(4)), 4)
        assertEquals(4, songsWithWorkLeft(context, db))
        existingSongsStore(context).workOnExisting = false
        assertEquals(1, songsWithWorkLeft(context, db))
    }
}
