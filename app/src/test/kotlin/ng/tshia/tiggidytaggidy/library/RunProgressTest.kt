package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The stretch of runs and what the status card reads of it (SPEC-status 2a to 2d, library-34). */
@RunWith(RobolectricTestRunner::class)
class RunProgressTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "run-progress-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var queue: SongQueue
    private var clock = 0L
    private val events = mutableListOf<String>()

    private val recorder =
        object : Progress {
            override fun looking(done: Int, handsOver: Boolean) {
                events += "looking($done)"
            }

            override fun update(done: Int, total: Int) {
                events += "update($done,$total)"
            }

            override fun clear() {
                events += "clear"
            }
        }

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        queue = SongQueue(db)
        queue.enqueue(
            "external_primary",
            (1..4).map {
                Song(
                    Uri.parse("content://media/external/audio/media/$it"),
                    "Music/",
                    "track$it.mp3",
                    "audio/mpeg",
                    1_000L,
                    it.toLong(),
                )
            },
            5,
        )
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun run(holder: RunProgress, continuation: Boolean, sink: SongSink): RunOutcome =
        runBlocking {
            LibraryRun(
                    MediaIndex(NothingNew, queue),
                    queue,
                    sink,
                    { true },
                    { PermissionState(Requirement.entries.associateWith { true }, false) },
                    { true },
                    { WorkBudget({ clock }, 1_000L) },
                    ProgressToAll(holder, recorder),
                    stretchDone = holder::stretchDone,
                )
                .run(continuation = continuation)
        }

    private object NothingNew : MediaSource {
        override fun volumes() = setOf("external_primary")

        override fun generation(volume: String) = 5L

        override fun rowsModifiedAbove(volume: String, generation: Long?) = emptyList<MediaRow>()

        override fun exists(uri: Uri) = true
    }

    /** A sink that ends the work budget after [n] songs. */
    private fun cutAfter(n: Int): SongSink {
        var seen = 0
        return SongSink {
            if (++seen == n) clock += 2_000L
            SinkResult.DONE
        }
    }

    @Test
    fun aContinuationKeepsXAndAnyOtherRunStartsAtZero() {
        val holder = RunProgress()
        val first = run(holder, continuation = false, sink = cutAfter(2))
        assertEquals(RunOutcome.HandedOver(2, StopReason.BUDGET), first)
        // The run is over; the stretch's numbers stay for the gap before its continuation.
        assertEquals(RunProgressNow(null, 2, 4), holder.state.value)
        assertEquals(2, holder.stretchDone())

        events.clear()
        clock = 0
        run(holder, continuation = true, sink = SongSink { SinkResult.DONE })
        assertEquals(
            listOf("looking(2)", "update(2,4)", "update(3,4)", "update(4,4)", "clear"),
            events,
        )
        assertEquals(RunProgressNow(null, 4, 4), holder.state.value)

        // A run that is no continuation begins a new stretch.
        queue.requeueDone(queue.all().map { it.uri })
        events.clear()
        run(holder, continuation = false, sink = SongSink { SinkResult.DONE })
        assertEquals("looking(0)", events.first())
        assertEquals("update(0,4)", events[1])
    }

    @Test
    fun aKilledProcessStartsAtZero() {
        val killed = RunProgress()
        assertEquals(0, killed.stretchDone())
        assertEquals(RunProgressNow(null, 0, null), killed.state.value)
        // Its continuation finds a fresh holder and starts the stretch at 0 of what is left.
        run(killed, continuation = true, sink = SongSink { SinkResult.DONE })
        assertEquals("looking(0)", events.first())
        assertEquals("update(0,4)", events[1])
    }

    @Test
    fun theHolderSaysWhatTheRunIsDoingWhileItDoesIt() {
        val holder = RunProgress()
        val seen = mutableListOf<RunProgressNow>()
        run(
            holder,
            continuation = false,
            sink =
                SongSink {
                    seen += holder.state.value
                    SinkResult.DONE
                },
        )
        assertEquals(
            listOf(
                RunProgressNow(RunPhase.HANDING_OVER, 0, 4),
                RunProgressNow(RunPhase.HANDING_OVER, 1, 4),
                RunProgressNow(RunPhase.HANDING_OVER, 2, 4),
                RunProgressNow(RunPhase.HANDING_OVER, 3, 4),
            ),
            seen,
        )
        assertNull(holder.state.value.phase)
    }

    @Test
    fun lookingHasNoTotal() {
        val holder = RunProgress()
        holder.looking(3, handsOver = true)
        assertEquals(RunProgressNow(RunPhase.LOOKING, 3, null), holder.state.value)
        holder.clear()
        assertEquals(RunProgressNow(null, 3, null), holder.state.value)
    }
}
