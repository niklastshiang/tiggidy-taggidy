package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private class CountingSource(private val count: Int) : MediaSource {
    var refreshes = 0

    override fun volumes() = setOf("external_primary")

    override fun generation(volume: String) = 10L

    override fun rowsModifiedAbove(volume: String, generation: Long?): List<MediaRow> {
        refreshes++
        return (1..count).map {
            MediaRow(
                Uri.parse("content://media/external/audio/media/$it"),
                "Music/",
                "track$it.mp3",
                "audio/mpeg",
                1_000L * it,
                it.toLong(),
                false,
            )
        }
    }
}

private class RecordingSink(val answers: (Song) -> Boolean = { true }) : SongSink {
    val seen = mutableListOf<String>()

    override suspend fun process(song: Song): Boolean {
        seen += song.displayName
        return answers(song)
    }
}

@RunWith(RobolectricTestRunner::class)
class LibraryRunTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "run-test-${System.nanoTime()}.db"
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

    private fun state(vararg missing: Requirement) =
        PermissionState(Requirement.entries.associateWith { it !in missing }, false)

    private fun run(
        source: MediaSource,
        sink: SongSink,
        permissions: PermissionState = state(),
        plugged: Boolean = true,
    ) = LibraryRun(MediaIndex(source, queue), queue, sink, { permissions }, { plugged })

    @Test
    fun missingPermissionTouchesNothing() = runBlocking {
        val source = CountingSource(2)
        val sink = RecordingSink()
        val outcome =
            run(source, sink, state(Requirement.MANAGE_MEDIA, Requirement.READ_MEDIA_AUDIO)).run()
        assertEquals(
            RunOutcome.PermissionMissing(
                listOf(Requirement.READ_MEDIA_AUDIO, Requirement.MANAGE_MEDIA),
            ),
            outcome,
        )
        assertEquals(0, source.refreshes)
        assertEquals(0, queue.queuedCount())
        assertNull(queue.storedGeneration("external_primary"))
        assertEquals(emptyList<String>(), sink.seen)
    }

    @Test
    fun unpluggedOnlyFillsTheQueue() = runBlocking {
        val sink = RecordingSink()
        val outcome = run(CountingSource(3), sink, plugged = false).run()
        assertEquals(RunOutcome.QueuedOnly, outcome)
        assertEquals(3, queue.queuedCount())
        assertEquals(emptyList<String>(), sink.seen)
    }

    @Test
    fun pluggedHandsSongsOverInQueueOrderAndMarksThemDone() = runBlocking {
        val sink = RecordingSink()
        val outcome = run(CountingSource(3), sink).run()
        assertEquals(RunOutcome.HandedOver(3), outcome)
        assertEquals(listOf("track1.mp3", "track2.mp3", "track3.mp3"), sink.seen)
        assertEquals(0, queue.queuedCount())
    }

    @Test
    fun aSinkThatDoesNotFinishStopsTheRun() = runBlocking {
        val sink = RecordingSink { it.displayName != "track2.mp3" }
        val outcome = run(CountingSource(3), sink).run()
        assertEquals(RunOutcome.HandedOver(1), outcome)
        assertEquals(listOf("track1.mp3", "track2.mp3"), sink.seen)
        assertEquals(2, queue.queuedCount())
        assertEquals("track2.mp3", queue.next(1).single().displayName)
    }

    @Test
    fun handsOverAtMostOneBatch() = runBlocking {
        val sink = RecordingSink()
        val outcome = run(CountingSource(LibraryRun.BATCH + 5), sink).run()
        assertEquals(RunOutcome.HandedOver(LibraryRun.BATCH), outcome)
        assertEquals(5, queue.queuedCount())
    }

    @Test
    fun runsNeverOverlap() = runBlocking {
        var inside = 0
        var maxInside = 0
        val gate = CompletableDeferred<Unit>()
        val sink = SongSink {
            inside++
            maxInside = maxOf(maxInside, inside)
            gate.await()
            inside--
            true
        }
        val first = async { run(CountingSource(1), sink).run() }
        val second = async { run(CountingSource(1), sink).run() }
        // Let both start: the second waits for the lock while the first sits in the sink.
        repeat(20) { yield() }
        gate.complete(Unit)
        listOf(first, second).awaitAll()
        assertEquals(1, maxInside)
    }
}
