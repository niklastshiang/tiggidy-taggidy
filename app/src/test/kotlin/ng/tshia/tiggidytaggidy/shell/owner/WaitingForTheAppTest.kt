package ng.tshia.tiggidytaggidy.shell.owner

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The one count of songs that wait for the app (SPEC-write-grants, question K), over each kind of
 * waiting and over both modes, on the real stores.
 */
@RunWith(RobolectricTestRunner::class)
class WaitingForTheAppTest {
    private val context = RuntimeEnvironment.getApplication()
    private val name = "waiting-count-${System.nanoTime()}.db"
    private val db = QueueDatabase(context, name)
    private val queue = SongQueue(db)
    private val memory = PipelineMemory(db)
    private val rows = SafetyRows(db)
    private val stamp = FileStamp(1, 2, 3)
    private val lines = listOf(TimedLine(1_000u, "one"))
    private var mode = WriteMode.AUTOMATIC
    private var granted = emptySet<Uri>()

    private var ownTexts = emptyList<Uri>()

    /** What the media store still holds; null: it cannot tell. */
    private var held: Set<Uri>? = null
    private val count =
        SongsWaitingForTheApp(
            queue,
            memory,
            rows,
            { uris -> uris.filter { it in granted }.toSet() },
            { mode },
            present = { uris -> held?.let { h -> uris.filter { it in h }.toSet() } },
            ownTexts = { ownTexts },
        )

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun song(id: Int) =
        Song(
            Uri.parse("content://media/external/audio/media/$id"),
            "M/",
            "t$id.mp3",
            "audio/mpeg",
            1,
            1,
        )

    private fun queued(vararg ids: Int) = queue.enqueue("external_primary", ids.map(::song), 1)

    @Test
    fun aSongTheMediaStoreNoLongerHoldsWaitsForNothingWhateverItsRowsSay() {
        queued(1, 2, 3, 4)
        queue.markWaiting(song(1))
        queue.markWaiting(song(2))
        memory.remember(song(3).uri, stamp, Memory.Waiting("text"))
        rows.begin(song(4).uri, "copy", stamp)
        held = setOf(song(2).uri)
        assertEquals(1, count.count())
        // When the media store cannot tell, nothing is taken away from the count.
        held = null
        assertEquals(4, count.count())
    }

    @Test
    fun aQueuedSongWaitingForTheGrantThatHasItByNowIsNotCounted() {
        // Sequence A (review 2026-12-19): the taker took the grants, the app was left before the
        // pass returned the songs to the queue; the rows still say WAITING_FOR_GRANT.
        queued(1, 2, 3)
        queue.markWaiting(song(1))
        queue.markWaiting(song(2))
        queue.markWaiting(song(3))
        granted = setOf(song(1).uri, song(3).uri)
        assertEquals(1, count.count())
        mode = WriteMode.MANUAL
        assertEquals(1, count.count())
        granted = setOf(song(1).uri, song(2).uri, song(3).uri)
        assertEquals(0, count.count())
    }

    @Test
    fun nothingWaitingCountsNothing() {
        queued(1, 2)
        assertEquals(0, count.count())
    }

    @Test
    fun aSongSetAsideAsWaitingForTheGrantCountsInBothModes() {
        queued(1, 2)
        queue.markWaiting(song(1))
        assertEquals(1, count.count())
        mode = WriteMode.MANUAL
        assertEquals(1, count.count())
    }

    @Test
    fun aDoneSongWhoseTextLinesOrCheckWaitForAGrantCountsOnlyWhileItHasNone() {
        queued(1, 2, 3, 4)
        memory.remember(song(1).uri, stamp, Memory.Waiting("text"))
        memory.rememberCheck(song(2).uri, stamp, lines)
        memory.rememberCheck(song(3).uri, stamp, lines)
        memory.keepAligned(song(3).uri, stamp, lines)
        assertEquals(3, count.count())
        granted = setOf(song(1).uri)
        assertEquals(2, count.count())
        granted = emptySet()
        // A song that has a grant is work for the service, not a song that waits for the app.
        assertEquals(3, count.count())
    }

    @Test
    fun inTheManualModeNothingWaitsForAGrantExceptWhatAlreadyWaitedAndRepairs() {
        queued(1, 2)
        memory.remember(song(1).uri, stamp, Memory.Waiting("text"))
        mode = WriteMode.MANUAL
        // The manual mode writes nothing by itself and needs no grant for it.
        assertEquals(0, count.count())
        rows.begin(song(2).uri, "copy", stamp)
        // The repair of a write that did not end needs the grant in every mode.
        assertEquals(1, count.count())
    }

    @Test
    fun aPastedTextWithoutAGrantWaitsForTheAppInBothModesAndAsksForARun() {
        queued(1, 2)
        ownTexts = listOf(song(1).uri, song(2).uri)
        granted = setOf(song(2).uri)
        for (each in WriteMode.entries) {
            mode = each
            assertEquals(each.name, setOf(song(1).uri), count.uris())
            assertEquals(each.name, setOf(song(1).uri), count.runWaiting())
        }
    }

    @Test
    fun aRepairThatWaitsCountsOnlyWithoutAGrant() {
        queued(1)
        rows.begin(song(1).uri, "copy", stamp)
        assertEquals(1, count.count())
        granted = setOf(song(1).uri)
        assertEquals(0, count.count())
    }

    @Test
    fun aSongInSeveralKindsIsCountedOnce() {
        queued(1, 2)
        queue.markWaiting(song(1))
        rows.begin(song(1).uri, "copy", stamp)
        memory.remember(song(2).uri, stamp, Memory.Waiting("text"))
        rows.begin(song(2).uri, "copy2", stamp)
        assertEquals(2, count.count())
    }
}
