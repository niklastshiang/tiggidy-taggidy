package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Why the songs of a run are in it (SPEC-why-again 3, 5). */
@RunWith(RobolectricTestRunner::class)
class RunReasonsTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase.shared(context)
    private val queue = SongQueue(db)
    private val memory = PipelineMemory(db)
    private val holder = RunProgress()
    private var clock = 0L

    // sendStickyBroadcast is deprecated, and warnings are errors; Robolectric still supports it.
    private fun plugIn() {
        val status = Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_PLUGGED, 1)
        Context::class
            .java
            .getMethod("sendStickyBroadcast", Intent::class.java)
            .invoke(context, status)
    }

    private fun song(id: Int) =
        Song(TestRows.uri(id), "Music/", "track$id.mp3", "audio/mpeg", 1_000L, id.toLong())

    private fun uris(vararg ids: Int): Set<Uri> = ids.map(TestRows::uri).toSet()

    private fun enqueue(count: Int) = queue.enqueue("external_primary", (1..count).map(::song), 5)

    @Test
    fun aSongCountsOnceForTheFirstReasonThatHolds() {
        val sets =
            RunReasonSets(
                firstTime = uris(1),
                lyricsAgain = uris(1, 2),
                measure = uris(1, 2, 3, 4),
                lookUp = uris(1, 2, 3, 4, 5),
            )
        assertEquals(
            mapOf(
                RunReason.FIRST_TIME to 1,
                RunReason.LYRICS_AGAIN to 1,
                RunReason.MEASURE to 2,
                RunReason.LOOK_UP to 1,
                RunReason.AGAIN to 1,
            ),
            sets.count(uris(1, 2, 3, 4, 5, 6)),
        )
        assertEquals(mapOf(RunReason.FIRST_TIME to 1), sets.count(uris(1)))
        assertEquals(mapOf(RunReason.MEASURE to 1), sets.count(uris(3)))
        assertEquals(mapOf(RunReason.AGAIN to 1), sets.count(uris(6)))
    }

    @Test
    fun theWordsNameEveryReasonInItsOrderAndNothingWithoutOne() {
        val all = sortedMapOf(*RunReason.entries.map { it to it.ordinal + 1 }.toTypedArray())
        assertEquals(
            "1 song for the first time · 2 songs to look for lyrics again · 3 songs to measure · " +
                "4 songs to look for tags or covers · 5 songs to go through again",
            reasonsText(context.resources, all),
        )
        assertNull(reasonsText(context.resources, emptyMap()))
    }

    @Test
    fun theReasonsAreReadFromWhatIsRememberedOfEachSong() {
        plugIn()
        enqueue(5)
        // 1 was never worked on, 2 was and nothing says why it is back; 3 found no lyrics long ago,
        // 4 misses a tag, and the quality of 5 was never measured.
        for (id in listOf(3, 5)) SongIndex(db).put(TestRows.complete(id))
        memory.remember(TestRows.uri(3), TestRows.stamp, Memory.NoLyrics(1u, 10L))
        val waiting =
            LibraryRun.Waiting(uris(1, 2, 3, 4, 5), ended = uris(2, 3, 4, 5), due = uris(4, 5))
        assertEquals(
            RunReason.entries.associateWith { 1 },
            LibraryWorkerFactory(context).reasonsOf(waiting),
        )
    }

    private object NothingNew : MediaSource {
        override fun volumes() = setOf("external_primary")

        override fun generation(volume: String) = 5L

        override fun rowsModifiedAbove(volume: String, generation: Long?) = emptyList<MediaRow>()

        override fun exists(uri: Uri) = true
    }

    private val asked = mutableListOf<LibraryRun.Waiting>()
    private var answer: () -> Map<RunReason, Int> = { mapOf(RunReason.AGAIN to 4) }

    private fun run(continuation: Boolean, more: Set<Uri> = emptySet(), songs: Int = 100) =
        runBlocking {
            var seen = 0
            clock = 0
            LibraryRun(
                    MediaIndex(NothingNew, queue),
                    queue,
                    {
                        if (++seen == songs) clock += 2_000L
                        SinkResult.DONE
                    },
                    { true },
                    { PermissionState(Requirement.entries.associateWith { true }, false) },
                    { true },
                    { WorkBudget({ clock }, 1_000L) },
                    holder,
                    stretchDone = holder::stretchDone,
                    moreToDo = { more },
                    reasons = {
                        asked += it
                        answer()
                    },
                    stretchReasons = holder::stretchReasons,
                )
                .run(continuation = continuation)
        }

    @Test
    fun aStretchAsksOnceAndItsContinuationKeepsTheAnswer() {
        enqueue(4)
        run(continuation = false, songs = 2)
        assertEquals(uris(1, 2, 3, 4), asked.single().songs)
        assertEquals(emptySet<Uri>(), asked.single().ended)
        run(continuation = true)
        assertEquals(1, asked.size)
        assertEquals(mapOf(RunReason.AGAIN to 4), holder.state.value.reasons)
    }

    @Test
    fun aRunSaysWhichSongsHadBeenEndedBeforeItQueuedThemAgain() {
        enqueue(3)
        queue.markDone(song(1))
        queue.markDone(song(2))
        run(continuation = false, more = uris(1))
        assertEquals(uris(1, 3), asked.single().songs)
        assertEquals(uris(1, 2), asked.single().ended)
        assertEquals(uris(1), asked.single().due)
    }

    @Test
    fun aContinuationWhoseProcessWasKilledAsksAgain() {
        enqueue(2)
        run(continuation = true, more = uris(2))
        assertEquals(uris(1, 2), asked.single().songs)
        assertEquals(uris(2), asked.single().due)
    }

    @Test
    fun reasonsThatCannotBeReadAreNotSaidAndTheRunGoesOn() {
        enqueue(2)
        holder.because(mapOf(RunReason.MEASURE to 9))
        answer = { error("the index is locked") }
        assertEquals(RunOutcome.HandedOver(2, StopReason.EMPTY), run(continuation = false))
        assertEquals(emptyMap<RunReason, Int>(), holder.state.value.reasons)
    }
}
