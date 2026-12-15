package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import java.io.File
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * What counts as there for an item (SPEC-suggestions 5): a suggestion for this stamp, a no that
 * holds.
 */
@RunWith(RobolectricTestRunner::class)
class SettledItemsTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }
    private val declined = Declined(db)
    private val index = SongIndex(db)
    private val uri = TestRows.uri(1)
    private val stamp = TestRows.stamp
    private val newer =
        FileStamp(stamp.size + 5, stamp.dateModified + 1, stamp.generationModified + 1)
    private val settled by lazy { SettledItems(suggestions, declined, index::get) }

    @After fun tearDown() = db.close()

    private fun suggest(item: SuggestionItem, at: FileStamp = stamp) {
        suggestions.put(Suggestion(uri, at, item, SuggestionKind.FILLS, null, "120", null, true))
    }

    private fun row() {
        index.put(TestRows.bare(1).copy(bpm = null, album = "Old"))
    }

    @Test
    fun nothingIsThereWithoutASuggestionOrANo() {
        row()
        SuggestionItem.entries.forEach { assertFalse("$it", settled.isThere(uri, stamp, it)) }
    }

    @Test
    fun aWaitingSuggestionIsThereForItsItemAndItsStampOnly() {
        suggest(SuggestionItem.BPM)
        assertTrue(settled.isThere(uri, stamp, SuggestionItem.BPM))
        assertFalse(settled.isThere(uri, stamp, SuggestionItem.GENRE))
        assertFalse(settled.isThere(uri, newer, SuggestionItem.BPM))
    }

    @Test
    fun aNoThatHoldsIsThereAndAChangedFileTakesItBack() {
        row()
        declined.decline(uri, SuggestionItem.ALBUM, null, "Old")
        assertTrue(settled.isThere(uri, stamp, SuggestionItem.ALBUM))
        // The file says something else now: the no was about what it said then.
        index.put(TestRows.bare(1).copy(album = "Other"))
        assertFalse(settled.isThere(uri, stamp, SuggestionItem.ALBUM))
    }

    @Test
    fun aNoWithNoRowForTheStampStillHoldsBecauseTheViewMayBeBehind() {
        declined.decline(uri, SuggestionItem.ALBUM, null, "Old")
        assertTrue(settled.isThere(uri, newer, SuggestionItem.ALBUM))
    }

    @Test
    fun aFileThatSaidNothingWhenTheNoWasGivenIsTheEmptyString() {
        row()
        declined.decline(uri, SuggestionItem.BPM, null, "")
        assertTrue(settled.isThere(uri, stamp, SuggestionItem.BPM))
    }
}
