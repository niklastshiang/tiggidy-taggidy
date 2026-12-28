package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private class Source(private val ids: List<Int>) : MediaSource {
    override fun volumes() = setOf("external_primary")

    override fun generation(volume: String) = 10L

    override fun rowsModifiedAbove(volume: String, generation: Long?): List<MediaRow> =
        if (generation != null && generation >= 10L) {
            emptyList()
        } else {
            ids.map {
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

    override fun exists(uri: Uri) = true
}

/**
 * R1 of the review of 2026-12-19 (SPEC-write-grants, "R1 and R2 of the review of 2026-12-19"): a
 * song that waits for the write grant and has it by now is returned to the queue at the start of a
 * run, by a look and never a request, and handled in the same run. Every run here ends before the
 * test goes on (CLAUDE.md, "Background work in tests").
 */
@RunWith(RobolectricTestRunner::class)
class WaitingSongsReturnAtRunStartTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "return-at-start-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var queue: SongQueue
    private val store = GrantStore()
    private val seen = mutableListOf<String>()

    /** What the sink does for a song; the default finishes it. */
    private var answer: (Song) -> SinkResult = { SinkResult.DONE }
    private var plugged = true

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

    private fun song(id: Int) =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            "Music/",
            "track$id.mp3",
            "audio/mpeg",
            1_000L * id,
            id.toLong(),
        )

    private fun run(
        ids: List<Int>,
        exists: (Uri) -> Boolean = { true },
        hasGrant: (List<Uri>) -> Set<Uri> = store::hasWriteGrant,
    ) = runBlocking {
        LibraryRun(
                MediaIndex(Source(ids), queue),
                queue,
                { song ->
                    seen += song.displayName
                    answer(song)
                },
                exists,
                { PermissionState(Requirement.entries.associateWith { true }, false) },
                { plugged },
                { WorkBudget({ 0L }, 1_000L) },
                object : Progress {
                    override fun update(done: Int, total: Int) = Unit

                    override fun clear() = Unit
                },
                hasGrant = hasGrant,
            )
            .run()
    }

    /** A first run that sets every song aside as waiting, as the sink does without a grant. */
    private fun everySongWaits(ids: List<Int>) {
        answer = { SinkResult.WAITS }
        run(ids)
        answer = { SinkResult.DONE }
        seen.clear()
        assertEquals(ids.map { song(it).uri }.toSet(), queue.waitingUris())
    }

    @Test
    fun aWaitingSongThatHasItsGrantNowIsHandledInTheNextRunWithNoPassAndNoRequest() {
        everySongWaits(listOf(1, 2, 3))
        store.granted += listOf(song(1).uri, song(3).uri)
        val outcome = run(listOf(1, 2, 3))
        assertEquals(RunOutcome.HandedOver(2, StopReason.EMPTY), outcome)
        assertEquals(listOf("track1.mp3", "track3.mp3"), seen)
        assertEquals(QueueState.DONE, queue.state(song(1)))
        assertEquals(QueueState.DONE, queue.state(song(3)))
        // The one without a grant stays where it was; nothing was requested for any of them.
        assertEquals(QueueState.WAITING_FOR_GRANT, queue.state(song(2)))
        assertEquals(emptyList<List<Uri>>(), store.requests)
    }

    @Test
    fun aWaitingSongWithoutAGrantStaysWaitingIsNotHandedOverAndNothingIsRequested() {
        everySongWaits(listOf(1, 2))
        val outcome = run(listOf(1, 2))
        assertEquals(RunOutcome.HandedOver(0, StopReason.EMPTY), outcome)
        assertEquals(emptyList<String>(), seen)
        assertEquals(setOf(song(1).uri, song(2).uri), queue.waitingUris())
        assertEquals(emptyList<List<Uri>>(), store.requests)
    }

    @Test
    fun theLookIsOneCallForAllWaitingSongs() {
        everySongWaits(listOf(1, 2, 3))
        store.looks = 0
        run(listOf(1, 2, 3))
        assertEquals(1, store.looks)
    }

    @Test
    fun nothingIsLookedAtWhenNothingWaits() {
        run(listOf(1, 2, 3))
        run(listOf(1, 2, 3))
        assertEquals(0, store.looks)
    }

    @Test
    fun anUnpluggedRunQueuesTheSongsThatHaveTheirGrantSoAChargingRunIsAskedFor() {
        everySongWaits(listOf(1, 2))
        store.granted += song(1).uri
        plugged = false
        assertEquals(RunOutcome.QueuedOnly, run(listOf(1, 2)))
        assertEquals(emptyList<String>(), seen)
        assertEquals(QueueState.QUEUED, queue.state(song(1)))
        assertEquals(QueueState.WAITING_FOR_GRANT, queue.state(song(2)))
        // The worker's step after an unplugged run asks for the charger when work is left.
        assertTrue(workLeft(queue, true) { 0 })
    }

    @Test
    fun theLookChangesOnlyRowsThatAreWaitingWhateverTheOthersAre() {
        everySongWaits(listOf(1, 2, 3))
        queue.returnWaiting(listOf(song(2).uri))
        queue.markDone(song(2))
        store.granted += listOf(song(1).uri, song(2).uri, song(3).uri)
        answer = { SinkResult.SKIPPED }
        run(listOf(1, 2, 3))
        // The done song with a grant is as it was; the two waiting ones were handled.
        assertEquals(QueueState.DONE, queue.state(song(2)))
        assertEquals(listOf("track1.mp3", "track3.mp3"), seen)
        assertEquals(emptySet<Uri>(), queue.waitingUris())
    }

    @Test
    fun theRaceWithAPassThatReturnsTheSameSongsFirstIsHarmless() {
        everySongWaits(listOf(1, 2))
        store.granted += listOf(song(1).uri, song(2).uri)
        // The pass was first: the run's look finds nothing waiting, and each song is handled once.
        assertEquals(2, queue.returnWaiting(queue.waitingUris().filter { it in store.granted }))
        run(listOf(1, 2))
        assertEquals(listOf("track1.mp3", "track2.mp3"), seen)
        assertEquals(QueueState.DONE, queue.state(song(1)))
    }

    @Test
    fun theRaceWithAPassThatReturnsTheSongAfterTheRunSetItAsideAgainEndsAfterOneMoreRun() {
        everySongWaits(listOf(1))
        // The pass saw the grant; the run returned the song, and the grant was gone at the open:
        // the sink sets it aside again.
        val seenByThePass = setOf(song(1).uri)
        store.granted += song(1).uri
        answer = { SinkResult.WAITS }
        run(listOf(1))
        assertEquals(QueueState.WAITING_FOR_GRANT, queue.state(song(1)))
        // The pass, deciding from the grant it saw earlier, returns it once more.
        assertEquals(1, queue.returnWaiting(seenByThePass))
        assertEquals(0, queue.returnWaiting(seenByThePass))
        // The next run sets it aside again, and that is the end: it asks for nothing.
        store.granted.clear()
        run(listOf(1))
        assertEquals(QueueState.WAITING_FOR_GRANT, queue.state(song(1)))
        assertEquals(listOf("track1.mp3", "track1.mp3"), seen)
        assertEquals(emptyList<List<Uri>>(), store.requests)
    }

    private fun theLookInTheMode(manual: Boolean) {
        everySongWaits(listOf(1))
        // The sink's gate: the automatic mode needs the grant, the manual mode writes nothing and
        // needs none. A song set aside earlier in the automatic mode waits in both.
        answer = { if (!manual && it.uri !in store.granted) SinkResult.WAITS else SinkResult.DONE }
        run(listOf(1))
        assertEquals(QueueState.WAITING_FOR_GRANT, queue.state(song(1)))
        assertEquals(emptyList<String>(), seen)
        store.granted += song(1).uri
        run(listOf(1))
        assertEquals(QueueState.DONE, queue.state(song(1)))
        assertEquals(listOf("track1.mp3"), seen)
        assertEquals(emptyList<List<Uri>>(), store.requests)
    }

    @Test fun theLookInTheAutomaticModeReturnsTheSongOnlyWithAGrant() = theLookInTheMode(false)

    @Test fun theLookInTheManualModeReturnsTheSongOnlyWithAGrant() = theLookInTheMode(true)

    @Test
    fun aSongThatIsGoneIsReturnedLikeAnyOtherAndLeavesTheQueueAtTheHandOver() {
        everySongWaits(listOf(1, 2))
        store.granted += song(1).uri
        run(listOf(1, 2), exists = { it != song(1).uri })
        assertEquals(null, queue.state(song(1)))
        assertEquals(emptyList<String>(), seen)
    }

    @Test
    fun theRealFactoryGivesTheRunTheLookAtTheSystemsGrants() {
        Robolectric.setupContentProvider(FakeFileProvider::class.java, "media").idRows = listOf(1L)
        val shared = QueueDatabase.shared(context)
        val sharedQueue = SongQueue(shared)
        sharedQueue.enqueue("external_primary", listOf(song(1)), 1)
        sharedQueue.markWaiting(song(1))
        val system = mutableSetOf<Uri>()
        val granting =
            object : android.content.ContextWrapper(context) {
                override fun checkUriPermission(uri: Uri, pid: Int, uid: Int, flags: Int): Int =
                    if (uri in system) {
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                    } else {
                        android.content.pm.PackageManager.PERMISSION_DENIED
                    }
            }
        val factory = LibraryWorkerFactory(granting)
        val complete = { PermissionState(Requirement.entries.associateWith { true }, false) }
        // Not plugged in under Robolectric: the run ends after the look, before any song.
        runBlocking { factory.libraryRun(complete).run() }
        assertEquals(QueueState.WAITING_FOR_GRANT, sharedQueue.state(song(1)))
        system += song(1).uri
        runBlocking { factory.libraryRun(complete).run() }
        assertEquals(QueueState.QUEUED, sharedQueue.state(song(1)))
    }
}
