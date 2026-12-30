package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.pipeline.LookedUp
import ng.tshia.tiggidytaggidy.shell.owner.Accepted
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Look for suggestions" in the song view (SPEC-suggestions 17, app-shell-78) and the quiet sign of
 * the automatic mode (14), over a scripted lookup: the menu, the one tap, the second tap, the words
 * of every end, and the sign. The words are the language's own ([LookWords]).
 */
abstract class SongLookupCases : SongSuggestionsBase() {
    protected abstract val look: LookWords

    protected class LookWords(
        val more: String,
        val entry: String,
        val running: String,
        val runningNote: String,
        val found: (Int) -> String,
        val written: String,
        val unanswered: (String) -> String,
        val nothing: String,
        val noNetwork: String,
        val noAnswer: (String) -> String,
        val genreService: String,
        val busy: String,
        val leftAlone: String,
        val notAllowed: String,
        val gone: String,
        val failed: String,
        val sign: (Int) -> String,
    )

    private fun open() {
        compose.onNodeWithTag(SONG_MORE).performClick()
        compose.waitForIdle()
    }

    private fun choose() {
        open()
        compose.onNodeWithTag(SONG_LOOK).performClick()
        compose.waitForIdle()
    }

    private fun note() = compose.onNodeWithTag(SONG_LOOK_NOTE)

    @Test
    fun theMenuButtonHasANameAndOneEntryThatRunsOneLookupAndTheViewReadsAgain() {
        val gate = CompletableDeferred<Unit>()
        val asked = mutableListOf<String>()
        lookup = {
            asked += it.displayName
            gate.await()
            LookedUp.Found(2, written = false, unanswered = null)
        }
        show()
        compose.onNodeWithTag(SONG_MORE).assertContentDescriptionEquals(look.more)
        compose.onNodeWithTag(SONG_LOOK_NOTE).assertDoesNotExist()
        val before = reads
        choose()
        note().assertTextEquals(look.runningNote)
        // While it runs the entry says so and cannot be chosen again.
        open()
        compose.onNodeWithTag(SONG_LOOK).assertIsNotEnabled()
        compose.onNodeWithText(look.running).assertExists()
        gate.complete(Unit)
        controller.lookJob?.let { job -> runBlocking { job.join() } }
        compose.waitForIdle()
        assertEquals(listOf(row.displayName), asked)
        note().assertTextEquals(look.found(2))
        assertTrue("the view reads the song again", reads > before)
        assertTrue(uncaught.isEmpty())
    }

    @Test
    fun theEntryIsOneTouchTargetOfAtLeast48dpAndIsChosenAgainAfterTheEnd() {
        lookup = { LookedUp.NothingToSuggest }
        show()
        open()
        val height = compose.onNodeWithTag(SONG_LOOK).getBoundsInRoot().let { it.bottom - it.top }
        assertTrue("entry is $height high", height >= 48.dp)
        compose.onNodeWithTag(SONG_LOOK).assertIsEnabled().performClick()
        compose.waitForIdle()
        controller.lookJob?.let { job -> runBlocking { job.join() } }
        compose.waitForIdle()
        choose()
        controller.lookJob?.let { job -> runBlocking { job.join() } }
        compose.waitForIdle()
        note().assertTextEquals(look.nothing)
    }

    @Test
    fun aSecondTapWhileItRunsIsIgnored() {
        val gate = CompletableDeferred<Unit>()
        var asked = 0
        lookup = {
            asked++
            gate.await()
            LookedUp.NothingToSuggest
        }
        show()
        compose.runOnIdle {
            controller.lookForSuggestions(1080)
            controller.lookForSuggestions(1080)
            controller.lookForSuggestions(1080)
        }
        gate.complete(Unit)
        controller.lookJob?.let { job -> runBlocking { job.join() } }
        compose.waitForIdle()
        assertEquals(1, asked)
    }

    @Test
    fun aViewWithoutALookupHasNoMenu() {
        lookup = null
        show()
        compose.onNodeWithTag(SONG_MORE).assertDoesNotExist()
    }

    @Test
    fun aLookupThatThrowsIsToldAndTheMenuWorksAgain() {
        var fail = true
        lookup = {
            if (fail) error("the services threw")
            LookedUp.NothingToSuggest
        }
        show()
        choose()
        controller.lookJob?.let { job -> runBlocking { job.join() } }
        compose.waitForIdle()
        note().assertTextEquals(look.failed)
        fail = false
        choose()
        controller.lookJob?.let { job -> runBlocking { job.join() } }
        compose.waitForIdle()
        note().assertTextEquals(look.nothing)
        assertTrue(uncaught.isEmpty())
    }

    @Test
    fun everyEndHasItsOwnWordsAndTheyNameNoOne() {
        val ends =
            listOf(
                LookedUp.Found(1, written = false, unanswered = null) to look.found(1),
                LookedUp.Found(3, written = false, unanswered = null) to look.found(3),
                LookedUp.Found(0, written = true, unanswered = null) to look.written,
                LookedUp.Found(2, written = true, unanswered = null) to
                    look.found(2) + " " + look.written,
                LookedUp.Found(2, written = false, unanswered = "MusicBrainz") to
                    look.found(2) + " " + look.unanswered("MusicBrainz"),
                LookedUp.NothingToSuggest to look.nothing,
                LookedUp.CouldNotAsk("LRCLIB", noNetwork = true) to look.noNetwork,
                LookedUp.CouldNotAsk("LRCLIB", noNetwork = false) to look.noAnswer("LRCLIB"),
                LookedUp.CouldNotAsk("MusicBrainz genres", noNetwork = false) to
                    look.noAnswer(look.genreService),
                LookedUp.Busy to look.busy,
                LookedUp.LeftAlone to look.leftAlone,
                LookedUp.NotAllowed to look.notAllowed,
                LookedUp.Gone to look.gone,
                LookedUp.Failed to look.failed,
            )
        // A new kind of end has to get its words here.
        assertEquals(
            LookedUp::class.java.declaredClasses.map { it.simpleName }.toSet(),
            ends.map { it.first.javaClass.simpleName }.toSet(),
        )
        var next: LookedUp = LookedUp.Busy
        lookup = { next }
        show()
        for ((end, words) in ends) {
            next = end
            choose()
            controller.lookJob?.let { job -> runBlocking { job.join() } }
            compose.waitForIdle()
            note().assertTextEquals(words)
            assertTrue(words, !Regex(firstPerson).containsMatchIn(words))
        }
    }

    protected open val firstPerson = "\\b(I|me|my|ich|mich|mein)\\b"

    @Test
    fun leavingWhileItRunsEndsTheLookupAndTheViewIsIdle() {
        val started = CompletableDeferred<Unit>()
        var cancelled = false
        lookup = {
            started.complete(Unit)
            try {
                CompletableDeferred<Unit>().await()
            } finally {
                cancelled = true
            }
            LookedUp.NothingToSuggest
        }
        show()
        compose.runOnIdle { controller.lookForSuggestions(1080) }
        runBlocking { started.await() }
        val job = controller.lookJob!!
        job.cancel()
        runBlocking { job.join() }
        assertTrue(cancelled)
        assertEquals(LookState.Idle, controller.lookState.value)
        assertTrue(uncaught.isEmpty())
    }

    @Test
    fun theAutomaticModeShowsTheSmallSignBesideTheCardsTitleAndTheManualModeDoesNot() {
        waiting += listOf(year(), genre("Synthpop"))
        settings = SettingsSnapshot(writeMode = WriteMode.AUTOMATIC)
        show()
        compose.onNodeWithTag(SUGGESTIONS_SIGN).assertContentDescriptionEquals(look.sign(2))
        // The card stays: it is the only way to accept or decline a difference.
        compose.onNodeWithTag(SUGGESTIONS_CARD).assertExists()
    }

    @Test
    fun inTheManualModeThereIsNoSign() {
        waiting += listOf(year())
        settings = SettingsSnapshot(writeMode = WriteMode.MANUAL)
        show()
        compose.onNodeWithTag(SUGGESTIONS_CARD).assertExists()
        compose.onNodeWithTag(SUGGESTIONS_SIGN).assertDoesNotExist()
    }

    @Test
    fun aCardThatHoldsOnlyANoteHasNoSign() {
        waiting += listOf(year())
        settings = SettingsSnapshot(writeMode = WriteMode.AUTOMATIC)
        taps.answer = Accepted.AllDeclined(setOf(SuggestionItem.YEAR), emptySet())
        taps.onAnswer = { waiting.clear() }
        show()
        compose.onNodeWithTag(SUGGESTIONS_SIGN).assertExists()
        compose.onNodeWithTag(SUGGESTIONS_DECLINE_ALL).performClick()
        compose.waitForIdle()
        controller.tapJob?.let { job -> runBlocking { job.join() } }
        compose.waitForIdle()
        compose.onNodeWithTag(SUGGESTIONS_CARD).assertExists()
        compose.onNodeWithTag(SUGGESTIONS_SIGN).assertDoesNotExist()
    }

    @Test
    fun withoutSuggestionsThereIsNoSign() {
        settings = SettingsSnapshot(writeMode = WriteMode.AUTOMATIC)
        show()
        compose.onNodeWithTag(SUGGESTIONS_SIGN).assertDoesNotExist()
    }

    @Test
    fun theSignIsOnlyReadOutOnceAsOneNode() {
        waiting += listOf(year())
        settings = SettingsSnapshot(writeMode = WriteMode.AUTOMATIC)
        show()
        compose.onAllNodes(hasContentDescription(look.sign(1))).assertCountEquals(1)
        assertTrue(SemanticsProperties.ContentDescription.name.isNotEmpty())
    }
}
