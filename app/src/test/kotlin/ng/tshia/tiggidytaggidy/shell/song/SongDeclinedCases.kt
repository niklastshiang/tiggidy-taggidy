package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import ng.tshia.tiggidytaggidy.library.DeclinedNo
import ng.tshia.tiggidytaggidy.library.NoOf
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.pipeline.SuggestionPlans
import ng.tshia.tiggidytaggidy.shell.owner.WayBack
import ng.tshia.tiggidytaggidy.shell.settings.CoverQuality
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The card "Declined by you" of the song view (SPEC-standings 8, 9, 12a, 13, 14), in both
 * languages: a line and a button for every declined item and none without a no, the tap and what
 * becomes of each result, a switch that is off, a second tap. The tap writes no file: the desk's
 * two writing taps are never called.
 */
abstract class SongDeclinedCases : SongSuggestionsBase() {
    protected abstract val words: DeclinedWords

    private fun no(item: SuggestionItem) =
        DeclinedNo(row.uri, item, SuggestionPlans.said(row, item) ?: "")

    private fun declined(vararg items: SuggestionItem) {
        noes += items.map(::no)
    }

    private fun back(item: SuggestionItem) = compose.onNodeWithTag(declinedBackTag(item))

    private fun tapAndSettle(item: SuggestionItem) {
        back(item).performClick()
        compose.waitForIdle()
    }

    @Test
    fun aNoThatNamesWhatWasDeclinedSaysItOnItsLineAndTheTapNamesIt() {
        // The year the file has, and a suggestion for another that was turned down: a no on an
        // item that is met, with the value; two such noes are told apart by it.
        noes += DeclinedNo(row.uri, SuggestionItem.YEAR, "2019", "2009")
        noes += DeclinedNo(row.uri, SuggestionItem.YEAR, "2019", "2010")
        show()
        for (value in listOf("2009", "2010")) {
            compose
                .onNode(
                    hasText("${words.lineYear}: $value") and
                        hasAnyAncestor(hasTestTag(DECLINED_CARD)),
                )
                .assertExists()
            compose.onNodeWithTag(declinedBackTag(SuggestionItem.YEAR, value)).assertExists()
        }
        compose.onNodeWithTag(declinedBackTag(SuggestionItem.YEAR, "2010")).performClick()
        compose.waitForIdle()
        assertEquals(SuggestionItem.YEAR, wayBackAsked.single().second)
        assertEquals(NoOf.Given("2010"), wayBackWhich.single())
    }

    @Test
    fun noCardWithoutANo() {
        show()
        compose.onAllNodesWithText(words.title).assertCountEquals(0)
        compose.onAllNodesWithTag(DECLINED_CARD).assertCountEquals(0)
    }

    @Test
    fun aLineAndAButtonForEveryDeclinedItemAndTitleAndArtistOnce() {
        row = row.copy(title = null, artist = null, year = null, genre = null)
        declined(SuggestionItem.NAME, SuggestionItem.YEAR, SuggestionItem.GENRE)
        show()
        compose.onNodeWithTag(DECLINED_CARD).assertExists()
        compose.onNodeWithText(words.title).assertExists()
        compose.onNodeWithText(words.text).assertExists()
        compose.onAllNodesWithText(words.back).assertCountEquals(3)
        for (item in listOf(SuggestionItem.NAME, SuggestionItem.YEAR, SuggestionItem.GENRE)) {
            back(item).assertExists().assertHeightIsAtLeast(48.dp).assertIsEnabled()
        }
        for (label in listOf(words.lineNames, words.lineYear, words.lineGenre)) {
            compose
                .onNode(hasText(label) and hasAnyAncestor(hasTestTag(DECLINED_CARD)))
                .assertExists()
        }
        compose.onNodeWithContentDescription(words.backFor(words.sentenceYear)).assertExists()
        compose.onNodeWithContentDescription(words.backFor(words.sentenceNames)).assertExists()
    }

    @Test
    fun theCardIsThereWhereTheSongIsOtherwiseDone() {
        // Everything else is met: a title, an artist, an album, a year, a tempo; only the genre
        // not.
        declined(SuggestionItem.GENRE)
        show()
        back(SuggestionItem.GENRE).assertExists()
    }

    @Test
    fun noLineAndNoButtonForAnItemWhoseSwitchIsOff() {
        // The row has a cover, so the item is judged by the switch "improve" (SPEC-standings 12a).
        declined(SuggestionItem.COVER, SuggestionItem.GENRE)
        settings = SettingsSnapshot(coverImprove = false, coverQuality = CoverQuality.HUGE)
        show()
        back(SuggestionItem.GENRE).assertExists()
        compose.onAllNodesWithTag(declinedBackTag(SuggestionItem.COVER)).assertCountEquals(0)
        settings = SettingsSnapshot(coverImprove = true, coverQuality = CoverQuality.HUGE)
        readAgain()
        back(SuggestionItem.COVER).assertExists()
    }

    @Test
    fun theTapAsksTheWayBackForThatItemAndTheFileTheViewShowedAndWritesNothing() {
        row = row.copy(year = null)
        declined(SuggestionItem.YEAR, SuggestionItem.GENRE)
        wayBackEffect = { item -> noes.removeAll { it.item == item } }
        wayBackAnswer = WayBack.Done(SuggestionItem.GENRE)
        show()
        tapAndSettle(SuggestionItem.GENRE)
        assertEquals(
            listOf(Triple(row.stamp, SuggestionItem.GENRE, no(SuggestionItem.GENRE).fileSaid)),
            wayBackAsked,
        )
        // The other no is still there, with its line; the item taken back has none any more.
        back(SuggestionItem.YEAR).assertExists()
        compose.onAllNodesWithTag(declinedBackTag(SuggestionItem.GENRE)).assertCountEquals(0)
        // Rule 14: no file is written, nothing is accepted or declined for the song.
        assertTrue(taps.accepts.isEmpty() && taps.declines.isEmpty())
        assertTrue(uncaught.isEmpty())
    }

    @Test
    fun theNoteForDoneNamesTheItemAndStaysWhenTheLastLineIsGone() {
        row = row.copy(year = null)
        declined(SuggestionItem.YEAR)
        wayBackEffect = { noes.clear() }
        wayBackAnswer = WayBack.Done(SuggestionItem.YEAR)
        show()
        tapAndSettle(SuggestionItem.YEAR)
        compose.onNodeWithTag(DECLINED_NOTE).assertExists()
        compose.onNodeWithText(words.done(words.sentenceYear)).assertExists()
        compose.onAllNodesWithText(words.back).assertCountEquals(0)
    }

    @Test
    fun theNoteSaysTheChargerWhereTheSongWaitsForIt() {
        row = row.copy(year = null)
        declined(SuggestionItem.YEAR)
        wayBackEffect = { noes.clear() }
        wayBackAnswer = WayBack.Done(SuggestionItem.YEAR, waitsForCharger = true)
        show()
        tapAndSettle(SuggestionItem.YEAR)
        compose.onNodeWithText(words.doneCharger(words.sentenceYear)).assertExists()
        compose.onAllNodesWithText(words.done(words.sentenceYear)).assertCountEquals(0)
    }

    @Test
    fun everyResultHasItsNoteAndTheLineStaysWhereNothingWasChanged() {
        row = row.copy(year = null)
        val results =
            listOf(
                WayBack.AlreadyGone to words.alreadyGone,
                WayBack.Changed to words.changed,
                WayBack.Gone to words.gone,
                WayBack.Busy to words.busy,
                WayBack.NoRoom to words.noRoom,
                WayBack.Failed to words.failed,
            )
        declined(SuggestionItem.YEAR)
        show()
        for ((answer, text) in results) {
            wayBackAnswer = answer
            readAgain()
            tapAndSettle(SuggestionItem.YEAR)
            compose.onNodeWithText(text).assertExists()
            back(SuggestionItem.YEAR).assertExists()
        }
    }

    @Test
    fun anUnexpectedErrorOfTheTapSaysItDidNotWorkAndNotThatTheFileIsGone() {
        // Review fix F8, through the real controller: the way back throws.
        row = row.copy(year = null)
        declined(SuggestionItem.YEAR)
        wayBackEffect = { error("not expected") }
        show()
        tapAndSettle(SuggestionItem.YEAR)
        compose.onNodeWithText(words.failed).assertExists()
        compose.onAllNodesWithText(words.gone).assertCountEquals(0)
        back(SuggestionItem.YEAR).assertExists()
    }

    @Test
    fun aSecondTapWhileOneIsOnItsWayIsIgnoredAndTheButtonsWait() {
        row = row.copy(year = null)
        declined(SuggestionItem.YEAR, SuggestionItem.GENRE)
        val gate = CompletableDeferred<Unit>()
        wayBackGate = gate
        show()
        back(SuggestionItem.YEAR).performClick()
        compose.waitForIdle()
        back(SuggestionItem.GENRE).assertIsNotEnabled()
        back(SuggestionItem.GENRE).performClick()
        gate.complete(Unit)
        compose.waitForIdle()
        assertEquals(1, wayBackAsked.size)
        assertEquals(SuggestionItem.YEAR, wayBackAsked.single().second)
    }
}

/** What the card says in one language. */
class DeclinedWords(
    val title: String,
    val text: String,
    val back: String,
    val backFor: (String) -> String,
    val done: (String) -> String,
    val doneCharger: (String) -> String,
    val alreadyGone: String,
    val changed: String,
    val gone: String,
    val busy: String,
    val noRoom: String,
    val failed: String,
    /** The line's label (first letter capital), and the item inside a sentence. */
    val lineYear: String,
    val lineGenre: String,
    val lineNames: String,
    val lineCover: String,
    val sentenceYear: String,
    val sentenceNames: String,
)
