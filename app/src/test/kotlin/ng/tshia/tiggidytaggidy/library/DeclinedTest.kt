package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The owner's noes (SPEC-suggestions 9, library-29): per song, item and value, with what the file
 * said.
 */
@RunWith(RobolectricTestRunner::class)
class DeclinedTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val declined = Declined(db)
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val other = Uri.parse("content://media/external/audio/media/2")

    @After fun tearDown() = db.close()

    @Test
    fun aNoHoldsForItsValueItsItemItsSongAndWhatTheFileSaid() {
        declined.decline(uri, SuggestionItem.ALBUM, "Hits", "Greatest")
        assertTrue(declined.isDeclined(uri, SuggestionItem.ALBUM, "Hits", "Greatest"))
        assertFalse(declined.isDeclined(uri, SuggestionItem.ALBUM, "Others", "Greatest"))
        assertFalse(declined.isDeclined(uri, SuggestionItem.YEAR, "Hits", "Greatest"))
        assertFalse(declined.isDeclined(other, SuggestionItem.ALBUM, "Hits", "Greatest"))
        // The file says something else there now: somebody changed that very item, the no ends.
        assertFalse(declined.isDeclined(uri, SuggestionItem.ALBUM, "Hits", "Changed"))
    }

    @Test
    fun aNoWithoutAValueHoldsForEverySuggestionOfTheItem() {
        declined.decline(uri, SuggestionItem.NAME, null, "said")
        assertTrue(declined.isDeclined(uri, SuggestionItem.NAME, "anything", "said"))
        assertTrue(declined.isDeclinedAnyway(uri, SuggestionItem.NAME, "said"))
        assertFalse(declined.isDeclinedAnyway(uri, SuggestionItem.NAME, "other"))
        // A no for one value is not a no for all.
        declined.decline(uri, SuggestionItem.ALBUM, "Hits", "said")
        assertFalse(declined.isDeclinedAnyway(uri, SuggestionItem.ALBUM, "said"))
    }

    @Test
    fun aLaterNoWithoutAValueTakesThePlaceOfTheEarlierOne() {
        declined.decline(uri, SuggestionItem.NAME, null, "one")
        declined.decline(uri, SuggestionItem.NAME, null, "two")
        assertFalse(declined.isDeclinedAnyway(uri, SuggestionItem.NAME, "one"))
        assertTrue(declined.isDeclinedAnyway(uri, SuggestionItem.NAME, "two"))
    }

    @Test
    fun theItemsWithANoThatStillHoldsAreListed() {
        declined.decline(uri, SuggestionItem.ALBUM, "Hits", "A")
        declined.decline(uri, SuggestionItem.YEAR, "2001", "1999")
        val said = { item: SuggestionItem -> if (item == SuggestionItem.ALBUM) "A" else "changed" }
        assertEquals(setOf(SuggestionItem.ALBUM), declined.items(uri, said))
        assertEquals(emptySet<SuggestionItem>(), declined.items(other, said))
    }

    @Test
    fun forgettingTakesEveryNoOfTheSongAwayAndNoOtherSongs() {
        declined.decline(uri, SuggestionItem.ALBUM, "Hits", "A")
        declined.decline(uri, SuggestionItem.NAME, null, "n")
        declined.decline(other, SuggestionItem.ALBUM, "Hits", "A")
        declined.forget(uri)
        assertFalse(declined.isDeclined(uri, SuggestionItem.ALBUM, "Hits", "A"))
        assertFalse(declined.isDeclinedAnyway(uri, SuggestionItem.NAME, "n"))
        assertTrue(declined.isDeclined(other, SuggestionItem.ALBUM, "Hits", "A"))
    }

    @Test
    fun theNameOfAFileSaidTakesAMissingPartAndAnEmptyOneAlike() {
        // Changed on purpose (review of release 7, finding 4): the card and the list of what is due
        // must agree about a song without a title.
        assertEquals(Declined.nameSaid(null, "A"), Declined.nameSaid("", "A"))
        assertFalse(Declined.nameSaid("T", "A") == Declined.nameSaid("", "A"))
    }
}
