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

private class FakeSource : MediaSource {
    val generations = mutableMapOf<String, Long>()
    val rows = mutableMapOf<String, List<MediaRow>>()
    val queriedAbove = mutableListOf<Long?>()
    var onQuery: () -> Unit = {}

    override fun volumes(): Set<String> = generations.keys

    override fun generation(volume: String): Long = generations.getValue(volume)

    override fun rowsModifiedAbove(volume: String, generation: Long?): List<MediaRow> {
        queriedAbove += generation
        onQuery()
        return rows[volume].orEmpty()
    }

    override fun exists(uri: Uri) = true
}

@RunWith(RobolectricTestRunner::class)
class MediaIndexTest {
    private val primary = "external_primary"
    private val sdCard = "1234-abcd"
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "index-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var queue: SongQueue
    private val source = FakeSource()
    private lateinit var index: MediaIndex

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        queue = SongQueue(db)
        index = MediaIndex(source, queue)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun row(
        id: Int,
        generation: Long,
        path: String = "Music/",
        mime: String = "audio/mpeg",
        pending: Boolean = false,
        stamp: FileStamp? = null,
    ) =
        MediaRow(
            Uri.parse("content://media/external/audio/media/$id"),
            path,
            "track$id.mp3",
            mime,
            1_000L * id,
            generation,
            pending,
            stamp,
        )

    private fun song(id: Int, generation: Long) =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            "Music/",
            "track$id.mp3",
            "audio/mpeg",
            1_000L * id,
            generation,
        )

    @Test
    fun firstRefreshQueuesInScopeRowsAsBacklog() {
        source.generations[primary] = 7
        source.rows[primary] = listOf(row(1, 3), row(2, 7, path = "Download/"))
        index.refresh()
        assertEquals(listOf(null), source.queriedAbove)
        assertEquals(7L, queue.storedGeneration(primary))
        assertEquals(Origin.BACKLOG, queue.origin(song(1, 3)))
        assertEquals(2, queue.queuedCount())
    }

    @Test
    fun outOfScopeAndPendingRowsAreNotQueued() {
        source.generations[primary] = 7
        source.rows[primary] =
            listOf(
                row(1, 3),
                row(2, 3, path = "Podcasts/"),
                row(3, 3, mime = "audio/wav"),
                row(4, 3, pending = true),
            )
        index.refresh()
        assertEquals(listOf(1), queue.next(10).map { it.uri.lastPathSegment!!.toInt() })
        assertNull(queue.state(song(4, 3)))
    }

    @Test
    fun rowPendingInRunOneAndFinishedInRunTwoIsNew() {
        source.generations[primary] = 5
        source.rows[primary] = listOf(row(1, 2), row(2, 3, pending = true))
        index.refresh()
        assertEquals(1, queue.queuedCount())

        source.generations[primary] = 9
        source.rows[primary] = listOf(row(2, 3))
        index.refresh()
        assertEquals(listOf(null, 5L), source.queriedAbove)
        assertEquals(Origin.NEW, queue.origin(song(2, 3)))
        assertEquals(Origin.BACKLOG, queue.origin(song(1, 2)))
        assertEquals(9L, queue.storedGeneration(primary))
    }

    @Test
    fun aDoneSongKeepingItsOwnWritesStampIsNotQueuedAgainButAForeignChangeIs() {
        val own = FileStamp(5_000, 1_700_000_000, 80)
        source.generations[primary] = 5
        source.rows[primary] = listOf(row(1, 3), row(2, 3))
        index.refresh()
        queue.markDone(song(1, 3))
        queue.markDone(song(2, 3))
        queue.keep(song(1, 3).uri, own)
        queue.keep(song(2, 3).uri, own)

        source.generations[primary] = 9
        source.rows[primary] =
            listOf(row(1, 3, stamp = own), row(2, 3, stamp = own.copy(generationModified = 90)))
        index.refresh()
        assertEquals(QueueState.DONE, queue.state(song(1, 3)))
        assertEquals(QueueState.QUEUED, queue.state(song(2, 3)))
    }

    @Test
    fun generationReadBeforeTheQueryIsStored() {
        source.generations[primary] = 5
        source.rows[primary] = listOf(row(1, 5))
        source.onQuery = { source.generations[primary] = 6 }
        index.refresh()
        assertEquals(5L, queue.storedGeneration(primary))
    }

    @Test
    fun volumesAreIndependent() {
        source.generations[primary] = 5
        source.rows[primary] = listOf(row(1, 5))
        index.refresh()
        source.generations[sdCard] = 2
        source.rows[sdCard] = listOf(row(2, 2))
        source.generations[primary] = 6
        source.rows[primary] = emptyList()
        index.refresh()
        assertEquals(Origin.BACKLOG, queue.origin(song(2, 2)))
        assertEquals(6L, queue.storedGeneration(primary))
        assertEquals(2L, queue.storedGeneration(sdCard))
    }
}
