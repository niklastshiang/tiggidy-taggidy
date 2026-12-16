package ng.tshia.tiggidytaggidy.shell.owner

import android.net.Uri
import java.io.File
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The record of a run in two files (SPEC-suggestions, library-32): the plan, written whole once,
 * and the log of what became of each song, one line at a time; a run is "unfinished" until its end
 * is in the log, whatever process reads it.
 */
@RunWith(RobolectricTestRunner::class)
class AcceptAllStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private val dir by lazy { File(folder.root, "accept-all") }
    private val store by lazy { AcceptAllStore(dir) }

    private fun song(id: Int, vararg items: SuggestionItem) =
        PlannedSong(
            TestRows.uri(id),
            FileStamp(id * 10L, 5, 7),
            items.associateWith { "hash-$id-${it.name}" },
        )

    private fun plan(n: Int, onlyDiffers: Int = 0) =
        AcceptAllPlan(
            (1..n).map { song(it, SuggestionItem.ALBUM, SuggestionItem.LYRICS) },
            onlyDiffers,
        )

    @Test
    fun nothingIsStoredBeforeARunBegins() {
        assertFalse(store.unfinished())
        assertNull(store.load())
        assertNull(store.state())
    }

    @Test
    fun aRunComesBackAsItWasBegun() {
        val p = plan(3)
        assertTrue(store.begin(p, 12, 1_000))
        assertTrue(store.unfinished())
        val run = checkNotNull(store.load())
        assertEquals(12L, run.run)
        assertEquals(1_000L, run.startedAt)
        assertEquals(p.songs, run.songs)
        assertEquals(emptyMap<Uri, SongEnd>(), run.ends)
        assertNull(run.end)
        // Another process reads the same files.
        assertEquals(p.songs, AcceptAllStore(dir).load()!!.songs)
    }

    @Test
    fun aRunThatIsNotFinishedCannotBeBegunAgainAndTheFirstIsKept() {
        assertTrue(store.begin(plan(2), 1, 1))
        assertFalse(store.begin(plan(5), 2, 2))
        assertEquals(1L, store.load()!!.run)
        assertEquals(2, store.load()!!.songs.size)
    }

    @Test
    fun whatBecameOfEachSongIsKeptOneLineAtATimeAndItsStateCountsThem() {
        store.begin(plan(5), 3, 1)
        store.record(TestRows.uri(1), SongEnd.WRITTEN)
        store.record(TestRows.uri(2), SongEnd.LRC_ONLY)
        store.record(TestRows.uri(3), SongEnd.NO_ROOM)
        store.record(TestRows.uri(4), SongEnd.NO_ROOM)
        val run = AcceptAllStore(dir).load()!!
        assertEquals(4, run.ends.size)
        val state = AcceptAllStore(dir).state()!!
        assertEquals(3L, state.run)
        assertEquals(5, state.total)
        assertEquals(2, state.written)
        assertEquals(mapOf(SongEnd.NO_ROOM to 2), state.notWritten)
        assertEquals(4, state.done)
        assertNull(state.end)
        assertEquals(0, state.notReached)
    }

    @Test
    fun aSongRecordedTwiceCountsOnceWithItsLastEnd() {
        store.begin(plan(2), 1, 1)
        store.record(TestRows.uri(1), SongEnd.BUSY)
        store.record(TestRows.uri(1), SongEnd.WRITTEN)
        val state = store.state()!!
        assertEquals(1, state.written)
        assertEquals(emptyMap<SongEnd, Int>(), state.notWritten)
    }

    @Test
    fun aLineCutOffByADeathIsIgnoredAndTheSongIsDoneAgain() {
        store.begin(plan(3), 1, 1)
        store.record(TestRows.uri(1), SongEnd.WRITTEN)
        File(dir, "log").appendText(TestRows.uri(2).toString() + "\tWRIT")
        val run = store.load()!!
        assertEquals(mapOf(TestRows.uri(1) to SongEnd.WRITTEN), run.ends)
        // The next line starts a new line, not the end of the cut one.
        store.record(TestRows.uri(3), SongEnd.WRITTEN)
        assertEquals(
            setOf(TestRows.uri(1), TestRows.uri(3)),
            AcceptAllStore(dir).load()!!.ends.keys,
        )
    }

    @Test
    fun theEndFinishesTheRunAndItsStateStaysUntilTheNextBegins() {
        store.begin(plan(4), 1, 1)
        store.record(TestRows.uri(1), SongEnd.WRITTEN)
        store.end(AcceptAllEnd.NO_ROOM)
        assertFalse(store.unfinished())
        val state = AcceptAllStore(dir).state()!!
        assertEquals(AcceptAllEnd.NO_ROOM, state.end)
        assertEquals(3, state.notReached)
        // A new run may begin, and the old one is gone.
        assertTrue(store.begin(plan(1), 2, 2))
        assertEquals(2L, store.load()!!.run)
        assertEquals(emptyMap<Uri, SongEnd>(), store.load()!!.ends)
        assertFalse(store.cancelRequested())
    }

    @Test
    fun aCancelOutlivesTheProcessAndIsForgottenByTheNextRun() {
        store.begin(plan(2), 1, 1)
        assertFalse(store.cancelRequested())
        store.requestCancel()
        assertTrue(AcceptAllStore(dir).cancelRequested())
        store.end(AcceptAllEnd.CANCELLED)
        store.begin(plan(2), 2, 2)
        assertFalse(AcceptAllStore(dir).cancelRequested())
    }

    @Test
    fun aCancelWhenNoRunIsAtWorkChangesNothing() {
        store.requestCancel()
        assertFalse(store.cancelRequested())
        assertTrue(store.begin(plan(1), 1, 1))
        assertFalse(store.cancelRequested())
    }

    @Test
    fun forgettingTheFinishedRunRemovesItAndAnUnfinishedOneStays() {
        store.begin(plan(2), 1, 1)
        store.forget()
        assertTrue("an unfinished run is not forgotten", store.unfinished())
        store.end(AcceptAllEnd.DONE)
        store.forget()
        assertNull(store.load())
        assertNull(store.state())
        assertFalse(dir.listFiles().orEmpty().any { it.isFile })
    }

    @Test
    fun aPlanWithOddUrisAndManyItemsRoundTrips() {
        val odd =
            PlannedSong(
                Uri.parse("content://media/external/audio/media/9?x=a%20b&y=1"),
                FileStamp(1, 2, 3),
                SuggestionItem.entries.associateWith { "h-${it.name}" },
            )
        store.begin(AcceptAllPlan(listOf(odd), 0), 1, 1)
        assertEquals(listOf(odd), store.load()!!.songs)
    }

    @Test
    fun aPlanThatCannotBeReadIsToldSoAndIsNotAStateOfTheRun() {
        assertTrue(store.begin(plan(2), 3, 1))
        File(dir, "plan").writeText("v7\t3\t1\n")
        assertFalse(store.readable())
        assertTrue(store.unfinished())
        assertNull(store.state())
        try {
            store.load()
            org.junit.Assert.fail("the plan is of another version")
        } catch (_: UnreadableRun) {
            // told
        }
        store.endAnyway(AcceptAllEnd.UNREADABLE)
        assertFalse(store.unfinished())
    }

    @Test
    fun theStartsWithoutProgressAreCountedAndAProgressStartsTheCountAgain() {
        assertTrue(store.begin(plan(3), 3, 1))
        assertEquals(0, store.noteStart(0))
        assertEquals(1, store.noteStart(0))
        assertEquals(2, store.noteStart(0))
        assertEquals(0, store.noteStart(1))
        assertEquals(1, store.noteStart(1))
        // A new process reads the file.
        assertEquals(2, AcceptAllStore(dir).noteStart(1))
        assertTrue(store.begin(plan(1), 4, 1).not())
        store.endAnyway(AcceptAllEnd.CANCELLED)
        assertTrue(store.begin(plan(1), 4, 1))
        assertEquals(0, store.noteStart(0))
    }

    @Test
    fun theFilesGoWhenTheEndCannotBeWrittenAndTheRunIsOverWhenTheyCannotGoEither() {
        val stuck =
            object : AcceptAllStore(dir) {
                override fun end(reason: AcceptAllEnd) = throw java.io.IOException("full")

                override fun deleteFiles() = throw java.io.IOException("stuck")
            }
        assertTrue(stuck.begin(plan(2), 3, 1))
        stuck.record(TestRows.uri(1), SongEnd.WRITTEN)
        stuck.endAnyway(AcceptAllEnd.INTERRUPTED)
        assertFalse(stuck.unfinished())
        assertFalse(store.unfinished())
        val state = checkNotNull(store.state())
        assertEquals(AcceptAllEnd.INTERRUPTED, state.end)
        assertEquals(1, state.written)
        // A run that begins afterwards is no longer over.
        assertTrue(store.begin(plan(1), 4, 1))
        assertTrue(store.unfinished())
    }
}
