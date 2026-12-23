package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllEnd
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllNumbers
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllState
import ng.tshia.tiggidytaggidy.shell.owner.SongEnd
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The list's part of the suggestions (SPEC-suggestions 15; app-shell-75): the card above the songs,
 * the chip, the rows' number and sign, the question, the progress and the end, in English. The
 * German texts and the font scale are in [ListSuggestionsGermanTest].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class ListSuggestionsTest {
    @get:Rule val compose = createComposeRule()

    private val taps = mutableListOf<String>()

    private fun show(state: ListState) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                ListScreen(
                    state,
                    ThumbnailLoader { null },
                    onOpenSong = {},
                    onOpenSettings = {},
                    onToggleFilter = {},
                    onToggleExisting = {},
                    onFix = {},
                    onCancel = {},
                    onStartSync = {},
                    onToggleSuggestions = { taps += "chip" },
                    onLookThrough = { taps += "look" },
                    onAcceptAll = { taps += "ask" },
                    onConfirmAcceptAll = { taps += "confirm" },
                    onDismissQuestion = { taps += "no" },
                    onCancelAcceptAll = { taps += "cancel" },
                    onDismissAcceptAll = { taps += "dismiss" },
                )
            }
        }
        compose.waitForIdle()
    }

    private fun manual(songs: Int = 12, writable: Int = 9) =
        mainState()
            .copy(
                progress = null,
                mode = WriteMode.MANUAL,
                suggestionSongs = songs,
                writableSongs = writable,
            )

    private fun run(
        end: AcceptAllEnd? = null,
        written: Int = 0,
        not: Map<SongEnd, Int> = emptyMap(),
    ) = AcceptAllState(7, 10, written, not, null, "Nachtschicht".takeIf { end == null }, end)

    @Test
    fun theCardSaysHowManySongsHaveSuggestionsAndThatNothingIsWritten() {
        show(manual())
        compose
            .onNodeWithText("12 songs have suggestions: 9 can be accepted at once.")
            .assertExists()
        compose
            .onNodeWithText("3 change something that is already there; you look at those yourself.")
            .assertExists()
        compose
            .onNodeWithText(
                "The app has prepared everything and has not written anything into your files yet.",
            )
            .assertExists()
        compose
            .onNodeWithText("Look through")
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        compose
            .onNodeWithText("Accept all")
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(listOf("look", "ask"), taps)
    }

    @Test
    fun oneSongIsOneSong() {
        show(manual(songs = 1, writable = 1))
        compose.onNodeWithText("1 song has suggestions").assertExists()
    }

    @Test
    fun theCardKeepsItsOldTextWhereBothNumbersAreEqual() {
        show(manual(songs = 4, writable = 4))
        compose.onNodeWithText("4 songs have suggestions").assertExists()
        compose.onNodeWithText("can be accepted at once", substring = true).assertDoesNotExist()
        compose
            .onNodeWithText("change something that is already there", substring = true)
            .assertDoesNotExist()
    }

    @Test
    fun theCardSaysOneSongInTheSingularWhereTheNumbersDiffer() {
        show(manual(songs = 2, writable = 1))
        compose
            .onNodeWithText("2 songs have suggestions: 1 can be accepted at once.")
            .assertExists()
        compose
            .onNodeWithText(
                "1 changes something that is already there; you look at that one yourself.",
            )
            .assertExists()
    }

    @Test
    fun oneSongWithOnlyADifferenceNamesItInTheSingular() {
        show(manual(songs = 1, writable = 0))
        compose.onNodeWithText("1 song has suggestions").assertExists()
        compose
            .onNodeWithText(
                "1 changes something that is already there; you look at that one yourself.",
            )
            .assertExists()
    }

    @Test
    fun withOnlyDifferencesWaitingThereIsNoAcceptAll() {
        show(manual(songs = 3, writable = 0))
        compose.onNodeWithText("3 songs have suggestions").assertExists()
        compose
            .onNodeWithText("3 change something that is already there; you look at those yourself.")
            .assertExists()
        compose.onNodeWithText("Look through").assertExists()
        compose.onNodeWithText("Accept all").assertDoesNotExist()
    }

    @Test
    fun theAutomaticModeHasNoCardButTheChipWhileASongHasSuggestions() {
        show(mainState().copy(progress = null, mode = WriteMode.AUTOMATIC, suggestionSongs = 4))
        compose.onNodeWithText("songs have suggestions", substring = true).assertDoesNotExist()
        compose
            .onNodeWithContentDescription("Only songs with suggestions")
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(listOf("chip"), taps)
    }

    @Test
    fun withoutSuggestionsThereIsNeitherCardNorChip() {
        show(mainState().copy(progress = null, mode = WriteMode.MANUAL))
        compose.onNodeWithText("have suggestions", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Only songs with suggestions").assertDoesNotExist()
    }

    @Test
    fun theManualModeShowsTheChipOnlyWhileTheFilterIsOn() {
        show(manual())
        compose.onNodeWithContentDescription("Only songs with suggestions").assertDoesNotExist()
    }

    @Test
    fun theQuestionNamesTheTrueNumbersAndWhereTheRunIsTakenBack() {
        show(manual().copy(accept = AcceptAllPart(question = AcceptAllNumbers(9, 3))))
        compose.onNodeWithText("Accept the fills and repairs?").assertExists()
        compose
            .onNodeWithText(
                "The app writes into 9 songs what is ticked: it fills gaps and repairs mistakes.",
            )
            .assertExists()
        compose
            .onNodeWithText(
                "For 3 more songs it would change something that is already there; you look at those yourself.",
            )
            .assertExists()
        compose.onNodeWithText("“Undo the last run” undoes everything at once.").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(listOf("no"), taps)
    }

    @Test
    fun theQuestionSaysOneSongAndLeavesOutADifferenceSentenceWhenThereIsNone() {
        show(manual().copy(accept = AcceptAllPart(question = AcceptAllNumbers(1, 0))))
        compose
            .onNodeWithText(
                "The app writes into 1 song what is ticked: it fills gaps and repairs mistakes.",
            )
            .assertExists()
        compose.onNodeWithText("it would change something", substring = true).assertDoesNotExist()
    }

    @Test
    fun theQuestionSaysOneDifferentSongInTheSingular() {
        show(manual().copy(accept = AcceptAllPart(question = AcceptAllNumbers(2, 1))))
        compose
            .onNodeWithText(
                "For 1 more song it would change something that is already there; you look at that one yourself.",
            )
            .assertExists()
    }

    @Test
    fun confirmingTheQuestionStartsTheRun() {
        // Nothing to write for the card, so its own button does not hide the dialog's.
        show(manual(writable = 0).copy(accept = AcceptAllPart(question = AcceptAllNumbers(9, 0))))
        compose.onNodeWithText("Accept fills and repairs").performClick()
        assertEquals(listOf("confirm"), taps)
    }

    @Test
    fun theProgressShowsTheSongInHandAndCancelStopsBetweenTwoSongs() {
        show(manual().copy(accept = AcceptAllPart(run = run(written = 3))))
        compose.onNodeWithText("4/10").assertExists()
        compose.onNodeWithText("Nachtschicht").assertExists()
        compose.onNodeWithText("Accepting suggestions").assertExists()
        compose
            .onNodeWithText("Cancel")
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(listOf("cancel"), taps)
        compose.onNodeWithText("That can take a moment.", substring = true).assertDoesNotExist()
    }

    @Test
    fun cancellingSaysItMayTakeAMoment() {
        show(manual().copy(accept = AcceptAllPart(run = run(), cancelling = true)))
        compose
            .onNodeWithText(
                "The app finishes the song it is writing, then it stops. That can take a moment.",
            )
            .assertExists()
    }

    @Test
    fun theEndSaysHowManyWereWrittenAndHowManyNotAndWhy() {
        val ended =
            run(
                end = AcceptAllEnd.DONE,
                written = 7,
                not = mapOf(SongEnd.GONE to 2, SongEnd.FILE_CHANGED to 1),
            )
        show(manual().copy(accept = AcceptAllPart(run = ended), lastRunSongs = 7, lastRunId = 7))
        compose.onNodeWithText("Suggestions accepted").assertExists()
        compose.onNodeWithText("7 songs were written.").assertExists()
        compose.onNodeWithText("3 songs were not written:").assertExists()
        compose
            .onNodeWithText("2 songs are gone or cannot be opened.", substring = true)
            .assertExists()
        compose.onNodeWithText("1 song was changed by another app", substring = true).assertExists()
        compose.onNodeWithText("Undo the last run").assertHasClickAction()
        compose.onNodeWithText("OK").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("dismiss"), taps)
    }

    @Test
    fun anEndWithoutAnyWriteSaysSoAndOffersNoTakeBack() {
        show(
            manual()
                .copy(accept = AcceptAllPart(run = run(end = AcceptAllEnd.DONE)), lastRunSongs = 0),
        )
        compose.onNodeWithText("Nothing was written").assertExists()
        compose.onNodeWithText("0 songs were written.").assertExists()
        compose.onNodeWithText("Undo the last run").assertDoesNotExist()
    }

    @Test
    fun aRunThatWasNotReachedSaysHowManySongsStillWait() {
        val ended = run(end = AcceptAllEnd.CANCELLED, written = 4).copy(total = 10)
        show(manual().copy(accept = AcceptAllPart(run = ended)))
        compose.onNodeWithText("Stopped").assertExists()
        compose
            .onNodeWithText("6 songs were not reached; their suggestions still wait.")
            .assertExists()
    }

    @Test
    fun everyEndOfARunAndOfASongHasItsOwnSentence() {
        val seen = mutableSetOf<String>()
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                for (end in AcceptAllEnd.entries) {
                    seen += end.title(1)
                    seen += end.sentence()
                }
                for (end in SongEnd.entries) seen += end.sentence(2)
                for (note in AcceptAllNote.entries) seen += note.text()
            }
        }
        compose.waitForIdle()
        assertTrue(seen.none { it.isBlank() })
        assertEquals(seen.size, seen.toSet().size)
        assertEquals(
            AcceptAllEnd.entries.size * 2 + SongEnd.entries.size + AcceptAllNote.entries.size,
            seen.size,
        )
    }

    @Test
    fun theNoteOfATapThatBeganNoRunIsShown() {
        show(manual().copy(accept = AcceptAllPart(note = AcceptAllNote.NOTHING_TO_WRITE)))
        compose
            .onNodeWithText("Nothing that the app could write waits any more. Nothing was started.")
            .assertExists()
    }

    private fun withRows(vararg rows: SongRow, mode: WriteMode) =
        mainState()
            .copy(
                progress = null,
                mode = mode,
                newSongs = listOf(SongGroup(GroupLabel.ThisWeek, rows.toList(), large = true)),
            )

    @Test
    fun aRowOfTheManualModeSaysHowManySuggestionsItHas() {
        show(
            withRows(
                row(1, "Alpha").copy(suggestions = 5, countSuggestions = true),
                row(2, "Beta").copy(suggestions = 1, countSuggestions = true),
                row(3, "Gamma"),
                mode = WriteMode.MANUAL,
            ),
        )
        compose.onNodeWithText("5 suggestions").assertExists()
        compose.onNodeWithText("1 suggestion").assertExists()
    }

    @Test
    fun aRowOfTheAutomaticModeHasOnlyTheSignAndAScreenReaderSaysTheNumber() {
        show(
            withRows(
                row(1, "Alpha").copy(suggestions = 3),
                row(2, "Beta"),
                mode = WriteMode.AUTOMATIC,
            ),
        )
        compose.onNodeWithText("3 suggestions").assertDoesNotExist()
        compose.onNodeWithContentDescription("3 suggestions").assertExists()
    }

    @Test
    fun theEndCardOffersNoTakeBackWhenAnotherRunIsTheLastOne() {
        val ended = run(end = AcceptAllEnd.DONE, written = 7)
        // A later run of the job (number 9) is what the undo would take back, not this one.
        show(manual().copy(accept = AcceptAllPart(run = ended), lastRunSongs = 2, lastRunId = 9))
        compose.onNodeWithText("7 songs were written.").assertExists()
        compose.onNodeWithText("Undo the last run").assertDoesNotExist()
    }

    @Test
    fun theTakeBackQuestionNamesTheSongsOfThatRun() {
        show(
            manual()
                .copy(
                    accept =
                        AcceptAllPart(
                            run = run(end = AcceptAllEnd.DONE, written = 3),
                            takeBack = TakeBackAsk(7, 3),
                        ),
                ),
        )
        compose.onNodeWithText("Undo the last run?").assertExists()
    }

    @Test
    fun theSentenceOfASongThePhoneHadNotYetNoticedSaysItInPlainWords() {
        var text = ""
        compose.setContent { TiggidyTheme(darkTheme = false) { text = SongEnd.BEHIND.sentence(2) } }
        compose.waitForIdle()
        assertEquals(
            "2 songs: the phone had not yet noticed the last change of the files, so the app left them alone; their suggestions wait.",
            text,
        )
        assertTrue("index" !in text)
    }
}
