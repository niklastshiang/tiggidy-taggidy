package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The queue state of a song that only waits for a lookup (SPEC-work-offline 3, and its table "Who
 * can put a song into"), on the real queue and the real run.
 */
@RunWith(RobolectricTestRunner::class)
class WaitingForNetworkTest {
    private val volume = "external_primary"
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "network-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var queue: SongQueue

    private val songs =
        (1..3).map {
            val uri = Uri.parse("content://media/external/audio/media/$it")
            Song(uri, "Music/", "s$it.mp3", "audio/mpeg", 1_000L, 1L)
        }
    private val uris = songs.map { it.uri }
    private val stamps = uris.associateWith { FileStamp(1, 1, 1) }

    private var mayAsk = false
    private val begun = mutableListOf<Boolean>()
    private val network =
        object : LookupNetwork {
            override fun begin(manual: Boolean) {
                begun += manual
            }

            override fun mayAsk() = mayAsk
        }

    private var due: List<Uri> = emptyList()
    private var withoutLookups: List<Uri> = emptyList()
    private val seen = mutableListOf<Uri>()

    private object Quiet : Progress {
        override fun update(done: Int, total: Int) = Unit

        override fun clear() = Unit
    }

    private object Known : MediaSource {
        override fun volumes() = setOf("external_primary")

        override fun generation(volume: String) = 1L

        override fun rowsModifiedAbove(volume: String, generation: Long?) = emptyList<MediaRow>()

        override fun exists(uri: Uri) = true
    }

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        queue = SongQueue(db)
        queue.enqueue(volume, songs, 1, stamps)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun run(
        manual: Boolean = false,
        continuation: Boolean = false,
        answer: (Song) -> SinkResult = {
            if (mayAsk) SinkResult.DONE else SinkResult.WAITS_FOR_NETWORK
        },
    ): RunOutcome {
        seen.clear()
        val sink = SongSink {
            seen += it.uri
            answer(it)
        }
        val run =
            LibraryRun(
                MediaIndex(Known, queue),
                queue,
                sink,
                { true },
                { PermissionState(Requirement.entries.associateWith { true }, false) },
                { true },
                { WorkBudget({ 0L }, 1_000L) },
                Quiet,
                moreToDo = { due },
                network = network,
                workWithoutLookups = { withoutLookups },
            )
        return runBlocking { run.run(manual, continuation) }
    }

    /** The owner's tap, as every one of them puts a song back to work. */
    private fun tap(uri: Uri) = assertEquals(1, queue.requeueIn(db.writableDatabase, uri))

    private fun states() = songs.map { queue.state(it) }

    private val waiting = List(3) { QueueState.WAITING_FOR_NETWORK }

    @Test
    fun aRunWhoseRequestsWaitedKeepsItsSongsWaitingAndIsNotEndedByThem() {
        val outcome = run()
        assertEquals(uris, seen)
        assertEquals(waiting, states())
        assertEquals(0, (outcome as RunOutcome.HandedOver).done)
        assertEquals(uris.toSet(), queue.networkWaitingUris())
        assertEquals(emptySet<Uri>(), queue.queuedWork())
    }

    @Test
    fun theNextRunWithoutTheNetworkTakesOnlySongsWithWorkThatNeedsNone() {
        run()
        due = uris
        run()
        assertEquals(emptyList<Uri>(), seen)
        withoutLookups = listOf(uris[1])
        run()
        assertEquals(listOf(uris[1]), seen)
        assertEquals(waiting, states())
        // Its continuation takes none of them.
        run(continuation = true)
        assertEquals(emptyList<Uri>(), seen)
    }

    @Test
    fun doneAndSkippedSongsWithOnlyLookupsDueWaitWithoutBeingRead() {
        run { if (it.uri == uris[0]) SinkResult.SKIPPED else SinkResult.DONE }
        due = listOf(uris[1])
        run()
        // Skipped songs are tried again by every run, as before; a done one only when it is due.
        assertEquals(listOf(uris[0]), seen)
        assertEquals(
            listOf(
                QueueState.WAITING_FOR_NETWORK,
                QueueState.WAITING_FOR_NETWORK,
                QueueState.DONE,
            ),
            states(),
        )
    }

    @Test
    fun aRunThatMayAskTakesThemAllAndEndsThem() {
        run()
        mayAsk = true
        run()
        assertEquals(uris, seen)
        assertEquals(List(3) { QueueState.DONE }, states())
        assertEquals(emptySet<Uri>(), queue.networkWaitingUris())
    }

    @Test
    fun theStateIsThereForTheNextProcess() {
        run()
        db.close()
        db = QueueDatabase(context, name)
        queue = SongQueue(db)
        assertEquals(waiting, states())
    }

    @Test
    fun aChangeOfTheFileFromOutsideQueuesTheSongAndTheAppsOwnWriteDoesNot() {
        run()
        val own = FileStamp(2, 2, 2)
        queue.keep(uris[0], own)
        queue.enqueue(volume, songs.take(1), 2, mapOf(uris[0] to own))
        assertEquals(QueueState.WAITING_FOR_NETWORK, queue.state(songs[0]))
        queue.enqueue(volume, songs.take(1), 3, mapOf(uris[0] to FileStamp(3, 3, 3)))
        assertEquals(QueueState.QUEUED, queue.state(songs[0]))
    }

    @Test
    fun theOwnersTapQueuesTheSongBeforeItsTurnDuringItAndAfterIt() {
        run()
        tap(uris[0])
        assertEquals(QueueState.QUEUED, queue.state(songs[0]))
        // During the turn: the run looks at the song again, and only that look puts it away.
        var looks = 0
        run {
            looks++
            if (looks == 1) tap(it.uri)
            SinkResult.WAITS_FOR_NETWORK
        }
        assertEquals(listOf(uris[0], uris[0]), seen)
        assertEquals(waiting, states())
        tap(uris[0])
        assertEquals(QueueState.QUEUED, queue.state(songs[0]))
    }

    @Test
    fun aSongThatIsQueuedIsNotPutAwayByALookThatDidNotTakeIt() {
        queue.waitForNetwork(uris)
        assertEquals(List(3) { QueueState.QUEUED }, states())
        queue.markDone(songs[0])
        queue.returnFromNetwork(uris)
        assertEquals(QueueState.DONE, queue.state(songs[0]))
    }

    @Test
    fun theBacklogCountsOnlyWhileTheAppWorksOnIt() {
        run()
        assertEquals(emptySet<Uri>(), queue.networkWaitingUris(includeBacklog = false))
    }

    @Test
    fun theRuleIsToldWhoStartedTheRun() {
        run(manual = true)
        run()
        assertEquals(listOf(true, false), begun)
    }
}
