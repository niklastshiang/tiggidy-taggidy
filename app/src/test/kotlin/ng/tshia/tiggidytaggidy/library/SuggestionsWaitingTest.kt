package ng.tshia.tiggidytaggidy.library

import android.content.Context
import java.io.File
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * What waits for the songs of the index, in one query (SPEC-suggestions 10, "Accept all"), and the
 * rule that a write consumes the very row it read, kind included.
 */
@RunWith(RobolectricTestRunner::class)
class SuggestionsWaitingTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }
    private val stamp = TestRows.stamp
    private val other = FileStamp(2_000, 1_700_000_001, 43)

    @After fun tearDown() = db.close()

    private fun song(id: Int): Song {
        val uri = TestRows.uri(id)
        return Song(uri, "Music/", "s$id.mp3", "audio/mpeg", 1, 1)
    }

    private fun indexed(id: Int, at: FileStamp = stamp, queued: Boolean = true) {
        ng.tshia.tiggidytaggidy.shell.index
            .SongIndex(db)
            .put(TestRows.complete(id).copy(stamp = at))
        if (queued) SongQueue(db).enqueue("v", listOf(song(id)), 1)
    }

    private fun suggest(
        id: Int,
        item: SuggestionItem,
        kind: SuggestionKind,
        at: FileStamp = stamp,
        after: String = "x",
    ) {
        val cover = if (item == SuggestionItem.COVER) byteArrayOf(1, 2, 3) else null
        suggestions.put(
            Suggestion(TestRows.uri(id), at, item, kind, null, after, null, true),
            cover,
        )
    }

    @Test
    fun onlyTheRowsAtTheStampTheIndexHoldsOfSongsInTheIndexAndTheQueueAreListed() {
        indexed(1)
        suggest(1, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        suggest(1, SuggestionItem.YEAR, SuggestionKind.DIFFERS)
        // The index holds another stamp: the rows are inert.
        indexed(2, at = other)
        suggest(2, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        // No row in the index: out of scope or gone.
        suggest(3, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        // In the index but not in the queue.
        indexed(4, queued = false)
        suggest(4, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        val waiting = suggestions.waitingInTheIndex()
        assertEquals(
            listOf(
                WaitingRow(TestRows.uri(1), stamp, SuggestionItem.ALBUM, SuggestionKind.FILLS, "x"),
                WaitingRow(
                    TestRows.uri(1),
                    stamp,
                    SuggestionItem.YEAR,
                    SuggestionKind.DIFFERS,
                    "x",
                ),
            ),
            waiting,
        )
    }

    @Test
    fun aCoverWhoseFileIsGoneDoesNotWait() {
        indexed(1)
        suggest(1, SuggestionItem.COVER, SuggestionKind.MENDS)
        suggest(1, SuggestionItem.BPM, SuggestionKind.FILLS)
        File(folder.root, "suggestions").listFiles()!!.forEach { it.delete() }
        assertEquals(listOf(SuggestionItem.BPM), suggestions.waitingInTheIndex().map { it.item })
    }

    @Test
    fun aWriteConsumesOnlyTheRowItReadAndNotOneOfTheSameValueThatDiffers() {
        indexed(1)
        suggest(1, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        val read = suggestions.of(TestRows.uri(1), stamp)
        // The row was replaced by one of the same value that differs from what the file says.
        suggest(1, SuggestionItem.ALBUM, SuggestionKind.DIFFERS)
        val gone =
            db.writableDatabase.let { w ->
                Suggestions.consumeIn(w, TestRows.uri(1), stamp, read)
            }
        assertEquals(0, gone)
        assertEquals(1, suggestions.of(TestRows.uri(1), stamp).size)
    }

    @Test
    fun aWriteConsumesTheRowItReadAndNothingElse() {
        indexed(1)
        suggest(1, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        suggest(1, SuggestionItem.YEAR, SuggestionKind.FILLS)
        val read = suggestions.of(TestRows.uri(1), stamp).filter { it.item == SuggestionItem.ALBUM }
        assertEquals(1, Suggestions.consumeIn(db.writableDatabase, TestRows.uri(1), stamp, read))
        assertEquals(
            listOf(SuggestionItem.YEAR),
            suggestions.of(TestRows.uri(1), stamp).map { it.item },
        )
    }
}
