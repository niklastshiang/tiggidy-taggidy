package ng.tshia.tiggidytaggidy.library

import android.content.Context
import java.io.File
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * What the list reads for all its songs at once (SPEC-suggestions 15, app-shell-75): what waits
 * without the values, and the noes. The same rows as the questions per song, in one query each.
 */
@RunWith(RobolectricTestRunner::class)
class SuggestionsKindsTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }
    private val stamp = TestRows.stamp
    private val other = FileStamp(2_000, 1_700_000_001, 43)

    @After fun tearDown() = db.close()

    private fun indexed(id: Int, at: FileStamp = stamp, queued: Boolean = true) {
        SongIndex(db).put(TestRows.complete(id).copy(stamp = at))
        if (queued) {
            SongQueue(db)
                .enqueue(
                    "v",
                    listOf(Song(TestRows.uri(id), "Music/", "s$id.mp3", "audio/mpeg", 1, 1)),
                    1,
                )
        }
    }

    private fun suggest(
        id: Int,
        item: SuggestionItem,
        kind: SuggestionKind,
        at: FileStamp = stamp,
    ) {
        val cover = if (item == SuggestionItem.COVER) byteArrayOf(1, 2, 3) else null
        suggestions.put(
            Suggestion(TestRows.uri(id), at, item, kind, null, "x", null, true),
            cover,
        )
    }

    @Test
    fun theKindsAreTheRowsOfWaitingInTheIndexWithoutTheirValues() {
        indexed(1)
        suggest(1, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        suggest(1, SuggestionItem.YEAR, SuggestionKind.DIFFERS)
        suggest(1, SuggestionItem.COVER, SuggestionKind.MENDS)
        // Another stamp, a song not in the index, a song not in the queue: none of them waits.
        indexed(2, at = other)
        suggest(2, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        suggest(3, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        indexed(4, queued = false)
        suggest(4, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        val kinds = suggestions.waitingKinds()
        assertEquals(3, kinds.size)
        assertEquals(
            suggestions.waitingInTheIndex().map { WaitingKind(it.uri, it.stamp, it.item, it.kind) },
            kinds,
        )
    }

    @Test
    fun aCoverWhoseFileIsGoneDoesNotWaitHere() {
        indexed(1)
        suggest(1, SuggestionItem.COVER, SuggestionKind.MENDS)
        suggest(1, SuggestionItem.BPM, SuggestionKind.FILLS)
        File(folder.root, "suggestions").listFiles()!!.forEach { it.delete() }
        assertEquals(listOf(SuggestionItem.BPM), suggestions.waitingKinds().map { it.item })
    }

    @Test
    fun everyNoIsListedWithWhatTheFileSaidThen() {
        val declined = Declined(db)
        declined.decline(TestRows.uri(1), SuggestionItem.ALBUM, "A", "Old album")
        declined.decline(TestRows.uri(1), SuggestionItem.ALBUM, "B", "Old album")
        declined.decline(TestRows.uri(2), SuggestionItem.YEAR, null, "1999")
        assertEquals(
            setOf(
                DeclinedNo(TestRows.uri(1), SuggestionItem.ALBUM, "Old album", "A"),
                DeclinedNo(TestRows.uri(1), SuggestionItem.ALBUM, "Old album", "B"),
                DeclinedNo(TestRows.uri(2), SuggestionItem.YEAR, "1999"),
            ),
            declined.all().toSet(),
        )
        assertEquals(3, declined.all().size)
        declined.forget(TestRows.uri(1))
        assertEquals(
            listOf(DeclinedNo(TestRows.uri(2), SuggestionItem.YEAR, "1999")),
            declined.all(),
        )
    }
}
