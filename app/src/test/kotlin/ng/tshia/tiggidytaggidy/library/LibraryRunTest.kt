package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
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

private class RecordingProgress : Progress {
    val events = mutableListOf<String>()

    override fun update(done: Int, left: Int) {
        events += "update($done,$left)"
    }

    override fun clear() {
        events += "clear"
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

    private var clock = 0L
    private val progress = RecordingProgress()

    private fun run(
        source: MediaSource,
        sink: SongSink,
        permissions: PermissionState = state(),
        pluggedIn: () -> Boolean = { true },
        cutoffMs: Long = 1_000L,
    ) =
        LibraryRun(
            MediaIndex(source, queue),
            queue,
            sink,
            { permissions },
            pluggedIn,
            { WorkBudget({ clock }, cutoffMs) },
            progress,
        )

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
        val outcome = run(CountingSource(3), sink, pluggedIn = { false }).run()
        assertEquals(RunOutcome.QueuedOnly, outcome)
        assertEquals(3, queue.queuedCount())
        assertEquals(emptyList<String>(), sink.seen)
    }

    @Test
    fun pluggedHandsSongsOverInQueueOrderAndMarksThemDone() = runBlocking {
        val sink = RecordingSink()
        val outcome = run(CountingSource(3), sink).run()
        assertEquals(RunOutcome.HandedOver(3, StopReason.EMPTY), outcome)
        assertEquals(listOf("track1.mp3", "track2.mp3", "track3.mp3"), sink.seen)
        assertEquals(0, queue.queuedCount())
    }

    @Test
    fun aSinkThatDoesNotFinishStopsTheRun() = runBlocking {
        val sink = RecordingSink { it.displayName != "track2.mp3" }
        val outcome = run(CountingSource(3), sink).run()
        assertEquals(RunOutcome.HandedOver(1, StopReason.SINK_NOT_READY), outcome)
        assertEquals(listOf("track1.mp3", "track2.mp3"), sink.seen)
        assertEquals(2, queue.queuedCount())
        assertEquals("track2.mp3", queue.next(1).single().displayName)
    }

    @Test
    fun stopsStartingSongsWhenTheBudgetRunsOut() = runBlocking {
        val sink = RecordingSink()
        val ticking = SongSink {
            clock += 400L
            sink.process(it)
        }
        val outcome = run(CountingSource(5), ticking).run()
        assertEquals(RunOutcome.HandedOver(3, StopReason.BUDGET), outcome)
        assertEquals(listOf("track1.mp3", "track2.mp3", "track3.mp3"), sink.seen)
        assertEquals(2, queue.queuedCount())
        assertEquals("track4.mp3", queue.next(1).single().displayName)
    }

    @Test
    fun unpluggingBetweenSongsStopsAfterTheCurrentOne() = runBlocking {
        var plugged = true
        val sink = RecordingSink()
        val unplugging = SongSink {
            plugged = false
            sink.process(it)
        }
        val outcome = run(CountingSource(3), unplugging, pluggedIn = { plugged }).run()
        assertEquals(RunOutcome.HandedOver(1, StopReason.UNPLUGGED), outcome)
        assertEquals(listOf("track1.mp3"), sink.seen)
        assertEquals(2, queue.queuedCount())
        assertEquals("track2.mp3", queue.next(1).single().displayName)
    }

    @Test
    fun reportsProgressAfterEachSongAndClearsOnce() = runBlocking {
        run(CountingSource(3), RecordingSink()).run()
        assertEquals(listOf("update(1,2)", "update(2,1)", "update(3,0)", "clear"), progress.events)
    }

    @Test
    fun aSinkThatDoesNotFinishStillClearsProgress() = runBlocking {
        run(CountingSource(2), RecordingSink { false }).run()
        assertEquals(listOf("clear"), progress.events)
    }

    @Test
    fun aThrowingSinkClearsProgressAndLeavesTheSongQueued() {
        val sink = SongSink { error("boom") }
        val failure = runCatching { runBlocking { run(CountingSource(2), sink).run() } }
        assertEquals("boom", failure.exceptionOrNull()?.message)
        assertEquals(listOf("clear"), progress.events)
        assertEquals(2, queue.queuedCount())
    }

    @Test
    fun aCancelledRunClearsProgressAndLeavesTheSongQueued() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val sink = SongSink {
            entered.complete(Unit)
            CompletableDeferred<Unit>().await()
            true
        }
        val job = launch { run(CountingSource(2), sink).run() }
        entered.await()
        job.cancelAndJoin()
        assertEquals(listOf("clear"), progress.events)
        assertEquals(2, queue.queuedCount())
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
