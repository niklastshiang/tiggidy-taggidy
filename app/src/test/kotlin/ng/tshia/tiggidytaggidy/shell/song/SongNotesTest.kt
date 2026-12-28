package ng.tshia.tiggidytaggidy.shell.song

import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.pipeline.LookedUp
import ng.tshia.tiggidytaggidy.shell.owner.Accepted
import ng.tshia.tiggidytaggidy.shell.owner.WayBack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the song view said of one tap goes with the next one (SPEC-standings, fix F23): the end of a
 * look-up, the note of the way back and the note of the suggestions' card never stand beside a song
 * they are not true for any more.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class SongNotesTest : SongSuggestionsBase() {
    private val declinedYear = DeclinedItem(SuggestionItem.YEAR, "2019", "2016")

    private fun look() {
        compose.runOnIdle { controller.lookForSuggestions(1080) }
        controller.lookJob?.let { job -> runBlocking { job.join() } }
        compose.waitForIdle()
    }

    private fun declineAll() {
        compose.runOnIdle { controller.declineAll(1080) }
        compose.waitForIdle()
    }

    private fun suggestAfterAll() {
        compose.runOnIdle { controller.suggestAfterAll(declinedYear, 1080) }
        compose.waitForIdle()
    }

    /** The desk answers "Decline all" as the real one does: the rows are gone. */
    private fun open() {
        waiting += year()
        taps.answer = Accepted.AllDeclined(setOf(SuggestionItem.YEAR), emptySet())
        taps.onAnswer = { waiting.clear() }
        lookup = { LookedUp.Found(1, written = false, unanswered = null) }
        show()
    }

    @Test
    fun whatTheLookUpFoundIsNotSaidAnyMoreOnceItIsDeclined() {
        open()
        look()
        assertTrue(controller.lookState.value is LookState.Done)
        declineAll()
        assertEquals(LookState.Idle, controller.lookState.value)
        assertEquals(taps.answer, controller.suggestions.value!!.note)
    }

    @Test
    fun declinedIsNotSaidAnyMoreOnceItIsSuggestedAfterAll() {
        open()
        declineAll()
        assertEquals(taps.answer, controller.suggestions.value!!.note)
        suggestAfterAll()
        assertEquals(wayBackAnswer, controller.wayBackNote.value)
        assertNull("no line and no note: no card", controller.suggestions.value)
    }

    @Test
    fun theWayBacksNoteGoesWithTheNextLookUpAndTheNextAnswer() {
        open()
        suggestAfterAll()
        assertTrue(controller.wayBackNote.value is WayBack.Done)
        look()
        assertNull(controller.wayBackNote.value)
        suggestAfterAll()
        assertTrue(controller.wayBackNote.value is WayBack.Done)
        assertEquals(LookState.Idle, controller.lookState.value)
        declineAll()
        assertNull(controller.wayBackNote.value)
    }

    @Test
    fun startOverTakesTheNotesAlongAndItsOwnGoesWithTheNextTap() {
        open()
        suggestAfterAll()
        compose.runOnIdle { controller.startOver(1080) }
        compose.waitForIdle()
        assertNull(controller.wayBackNote.value)
        // The view of this test has no real "Start over": the song is gone for it, which is a note.
        assertEquals(StartedOver.Gone, controller.startOverNote.value)
        look()
        assertNull(controller.startOverNote.value)
    }

    @Test
    fun undoTakesTheNotesAlong() {
        open()
        declineAll()
        suggestAfterAll()
        look()
        compose.runOnIdle { controller.takeBack(1080) }
        compose.waitForIdle()
        assertEquals(LookState.Idle, controller.lookState.value)
        assertNull(controller.wayBackNote.value)
        assertNull(controller.suggestions.value)
    }
}
