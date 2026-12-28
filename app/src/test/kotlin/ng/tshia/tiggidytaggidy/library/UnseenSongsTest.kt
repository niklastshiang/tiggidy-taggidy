package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Which songs count as new until the owner has seen them (SPEC-new-songs-badge 1, 3). */
@RunWith(RobolectricTestRunner::class)
class UnseenSongsTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "unseen-test-${System.nanoTime()}.db"
    private var db = QueueDatabase(context, name)
    private var queue = SongQueue(db)

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun song(id: Int, path: String = "Music/") =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            path,
            "t$id.mp3",
            "audio/mpeg",
            1_000,
            id.toLong(),
        )

    private fun uris(vararg ids: Int) = ids.map { song(it).uri }.toSet()

    @Test
    fun theSongsOfTheFirstReadingAreNoNewsAndThoseAfterItAre() {
        queue.enqueue("primary", listOf(song(1), song(2)), 2)
        assertEquals(emptySet<Uri>(), queue.unseen())
        queue.enqueue("primary", listOf(song(3), song(4)), 4)
        assertEquals(uris(3, 4), queue.unseen())
        // A card put in for the first time brings a library, not news.
        queue.enqueue("card", listOf(song(5)), 5)
        assertEquals(uris(3, 4), queue.unseen())
    }

    @Test
    fun aSongSeenStaysSeenAcrossARestart() {
        queue.enqueue("primary", emptyList(), 0)
        queue.enqueue("primary", listOf(song(1), song(2)), 2)
        queue.markSeen(uris(1, 9))
        db.close()
        db = QueueDatabase(context, name)
        queue = SongQueue(db)
        assertEquals(uris(2), queue.unseen())
    }

    /** The app's own writes, the owner's "Start over" and a move change nothing about it. */
    @Test
    fun neitherAWriteNorARunNorAMoveMakesASongNewAgain() {
        queue.enqueue("primary", emptyList(), 0)
        queue.enqueue("primary", listOf(song(1), song(2)), 2)
        queue.markSeen(uris(1))
        val steps =
            listOf<(Song) -> Unit>(
                { queue.markDone(it) },
                { queue.keep(it.uri, FileStamp(1, 2, 3)) },
                // The file changed, by the app or from outside, and lies elsewhere now.
                { queue.enqueue("primary", listOf(song(it.id(), "Music/New/")), 3) },
                { queue.requeueIn(db.writableDatabase, it.uri) },
                { queue.markSkipped(it) },
                { queue.requeueSkipped() },
                { queue.setAside(listOf(it)) },
                { queue.returnSetAside() },
                { queue.markWaiting(it) },
                { queue.returnWaiting(listOf(it.uri)) },
            )
        for ((n, step) in steps.withIndex()) {
            step(song(1))
            step(song(2))
            assertEquals("after step $n", uris(2), queue.unseen())
        }
    }

    @Test
    fun aSongThatIsGoneCountsNoMoreAndOneThatComesBackIsNew() {
        queue.enqueue("primary", emptyList(), 0)
        queue.enqueue("primary", listOf(song(1), song(2)), 2)
        queue.markSeen(uris(1))
        queue.remove(song(1))
        queue.remove(song(2))
        assertEquals(emptySet<Uri>(), queue.unseen())
        queue.enqueue("primary", listOf(song(1)), 3)
        assertEquals(uris(1), queue.unseen())
    }

    private fun Song.id() = checkNotNull(uri.lastPathSegment).toInt()
}
