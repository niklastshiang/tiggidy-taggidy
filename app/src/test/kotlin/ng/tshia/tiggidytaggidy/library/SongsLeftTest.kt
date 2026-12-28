package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The counts both journal rows (the job's and the service's) are made of (library-34). */
@RunWith(RobolectricTestRunner::class)
class SongsLeftTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "left-test-${System.nanoTime()}.db"
    private val db = QueueDatabase(context, name)
    private val queue = SongQueue(db)

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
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
    fun anEmptyDatabaseHasNothingLeftAndNothingUnknown() {
        assertEquals(
            JournalCounts(0, 0, 0, 0, 0, 0, 0, 0, 0),
            songsLeftNow(context, db),
        )
    }

    @Test
    fun theQueueIsCountedBySongsToHandOverSetAsideAndWaitingForTheApp() {
        queue.enqueue("external_primary", (1..5).map(::song), 5)
        queue.setAside(listOf(song(1)))
        queue.markWaiting(song(2))
        queue.markDone(song(3))
        val left = songsLeftNow(context, db)
        // 4 and 5 can be taken; 1 is set aside; 2 waits for a grant; 3 is done.
        assertEquals(2, left.queued)
        assertEquals(1, left.setAside)
        assertEquals(1, left.waitingForTheApp)
    }
}
