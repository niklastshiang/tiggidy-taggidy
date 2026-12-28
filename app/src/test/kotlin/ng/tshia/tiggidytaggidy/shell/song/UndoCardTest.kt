package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ng.tshia.tiggidytaggidy.library.ChangeItem
import ng.tshia.tiggidytaggidy.library.ChangeValue
import ng.tshia.tiggidytaggidy.library.ChangedItem
import ng.tshia.tiggidytaggidy.library.EarlierSteps
import ng.tshia.tiggidytaggidy.library.FileVsStep
import ng.tshia.tiggidytaggidy.library.TakeBackResult
import ng.tshia.tiggidytaggidy.shell.parts.UndoCardState
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The undo card of the song view says what the step changed (SPEC-changes-shown 3, 4, 5, 7, 8, 9):
 * every answer the read side gives has a picture of words here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class UndoCardTest {
    @get:Rule val compose = createComposeRule()

    private var takeBacks = 0

    private fun show(
        card: UndoCardState?,
        writtenAt: Long? = card?.writtenAt,
        result: TakeBackResult? = null,
        undoneStepAt: Long? = null,
    ) {
        compose.setContent {
            TiggidyTheme {
                UndoCard(writtenAt, card, result, undoneStepAt) { takeBacks++ }
            }
        }
    }

    private val synced = ChangedItem(ChangeItem.LYRICS, null, syncedLyrics(23))

    @Test
    fun everyChangedItemShowsItsNameAndBeforeAndAfter() {
        show(
            undoCardOf(
                textItem(ChangeItem.TITLE, "Old title", "New title"),
                textItem(ChangeItem.GENRE, "Pop", "Synth-pop; Italo Disco"),
                synced,
                ChangedItem(ChangeItem.YEAR, null, ChangeValue.Number(1999)),
                ChangedItem(ChangeItem.EXPLICIT, null, ChangeValue.Mark(true)),
            ),
        )
        compose.onNodeWithText("The app changed this file on Dec 3, 2026.").assertExists()
        compose.onNodeWithText("Title").assertExists()
        compose.onNodeWithText("Before: Old title").assertExists()
        compose.onNodeWithText("After: New title").assertExists()
        compose.onNodeWithText("Before: Pop").assertExists()
        compose.onNodeWithText("After: Synth-pop; Italo Disco").assertExists()
        compose.onNodeWithText("Lyrics").assertExists()
        compose.onNodeWithText("Before: none").assertExists()
        compose.onNodeWithText("After: 23 lines, 23 timed").assertExists()
        compose.onNodeWithText("Before: empty").assertExists()
        compose.onNodeWithText("After: 1999").assertExists()
        compose.onNodeWithText("After: marked as explicit").assertExists()
    }

    @Test
    fun aSideThatWasNotReadSaysNothingOfTheBefore() {
        show(
            undoCardOf(
                ChangedItem(
                    ChangeItem.ALBUM,
                    null,
                    ChangeValue.Text("Album"),
                    beforeRead = false,
                ),
            ),
        )
        compose.onNodeWithText("After: Album").assertExists()
        compose.onAllNodesWithText("Before:", substring = true).assertCountEquals(0)
    }

    @Test
    fun aStepWrittenBeforeRecordsExistedShowsTodaysLineAndSaysThatWhatChangedWasNotKept() =
        noDetails(null)

    @Test fun aRecordThatDoesNotParseSaysTheSame() = noDetails("{")

    @Test fun aRecordOfAnUnknownVersionSaysTheSame() = noDetails("""{"v":9,"items":[]}""")

    private fun noDetails(json: String?) {
        show(undoCardOf(json = json))
        compose.onNodeWithText("The app changed this file on Dec 3, 2026.").assertExists()
        compose.onNodeWithText("What exactly changed was not kept for this change.").assertExists()
        compose.onAllNodesWithText("Before:", substring = true).assertCountEquals(0)
        compose.onNodeWithText("Undo change").assertExists()
    }

    @Test
    fun aRecordWithNothingToSeeSaysSo() {
        show(undoCardOf())
        compose
            .onNodeWithText("The app rewrote the file, but no value you can see is different.")
            .assertExists()
    }

    @Test
    fun theOlderStepsAreOneLineWithTheDateOfTheOldest() {
        show(undoCardOf(synced, earlier = EarlierSteps(1, OLDEST_AT)))
        compose
            .onNodeWithText(
                "1 earlier change by the app can be undone after this one (the oldest from Dec 1, 2026).",
            )
            .assertExists()
    }

    @Test
    fun severalOlderStepsAreCountedAndOnlyTheNewestStepsItemsAreListed() {
        show(
            undoCardOf(
                textItem(ChangeItem.TITLE, "Newest before", "Newest after"),
                earlier = EarlierSteps(2, OLDEST_AT),
            ),
        )
        compose
            .onNodeWithText(
                "2 earlier changes by the app can be undone after this one, one after the other (the oldest from Dec 1, 2026).",
            )
            .assertExists()
        compose.onNodeWithText("Before: Newest before").assertExists()
    }

    @Test
    fun noOlderStepsSayNothingOfThem() {
        show(undoCardOf(synced))
        compose.onAllNodesWithText("earlier change", substring = true).assertCountEquals(0)
    }

    @Test
    fun aFileThatMayHaveChangedGetsTheLineAndNothingElseDiffers() {
        val line =
            "The file may have been changed since, by you or by another app. Undoing checks this first."
        show(undoCardOf(synced, file = FileVsStep.MAYBE_CHANGED))
        compose.onNodeWithText(line).assertExists()
        compose.onNodeWithText("After: 23 lines, 23 timed").assertExists()
        compose.onNodeWithText("Undo change").assertExists()
    }

    @Test fun aFileAsLeftGetsNoLine() = noLine(FileVsStep.AS_LEFT)

    @Test fun aFileOfUnknownStampGetsNoLine() = noLine(FileVsStep.UNKNOWN)

    private fun noLine(file: FileVsStep) {
        show(undoCardOf(synced, file = file))
        compose.onAllNodesWithText("may have been changed", substring = true).assertCountEquals(0)
        compose.onNodeWithText("After: 23 lines, 23 timed").assertExists()
    }

    @Test
    fun aCoverShowsTwoSmallPicturesWithTheirSizes() {
        show(
            undoCardOf(
                coverItem(
                    ChangeValue.Picture(500, 500, "image/jpeg", realThumb(500, 0xFF1B4F72.toInt())),
                    ChangeValue.Picture(
                        1200,
                        1200,
                        "image/jpeg",
                        realThumb(1200, 0xFF922B21.toInt()),
                    ),
                ),
            ),
        )
        compose.onNodeWithText("Cover").assertExists()
        compose
            .onNodeWithContentDescription("Cover before, 500\u00A0×\u00A0500\u00A0px")
            .assertExists()
        compose
            .onNodeWithContentDescription("Cover after, 1200\u00A0×\u00A01200\u00A0px")
            .assertExists()
        compose.onNodeWithText("500\u00A0×\u00A0500\u00A0px").assertExists()
        compose.onNodeWithText("1200\u00A0×\u00A01200\u00A0px").assertExists()
    }

    @Test
    fun aCoverWithoutThumbnailsStillSaysSizesAndAnEmptySideSaysNone() {
        show(
            undoCardOf(
                coverItem(null, ChangeValue.Picture(1200, 1200, "image/png", null)),
            ),
        )
        compose.onNodeWithText("1200\u00A0×\u00A01200\u00A0px").assertExists()
        compose.onNodeWithText("none").assertExists()
        compose
            .onNodeWithContentDescription("Cover after, 1200\u00A0×\u00A01200\u00A0px")
            .assertExists()
    }

    @Test
    fun aCoverThePlatformCannotMeasureSaysItsTypeAndABeforeThatWasNotReadHasNoPicture() {
        show(
            undoCardOf(
                coverItem(
                    null,
                    ChangeValue.Picture(null, null, "image/webp", null),
                    beforeRead = false,
                ),
            ),
        )
        compose.onNodeWithText("image/webp").assertExists()
        compose
            .onAllNodesWithContentDescription("Cover before", substring = true)
            .assertCountEquals(0)
    }

    @Test
    fun lyricsAreAFactNeverTheText() {
        show(
            undoCardOf(
                ChangedItem(
                    ChangeItem.LYRICS,
                    syncedLyrics(12),
                    ChangeValue.Lyrics(ng.tshia.tiggidytaggidy.library.LyricsKind.PLAIN, 12, 0),
                ),
            ),
        )
        compose.onNodeWithText("Before: 12 lines, 12 timed").assertExists()
        compose.onNodeWithText("After: 12 lines, without times").assertExists()
    }

    @Test
    fun theButtonStillAsksOnceAndThenTakesTheChangeBack() {
        show(undoCardOf(synced))
        compose.onNodeWithText("Undo change").performClick()
        compose.onNodeWithText("Undo the change?").assertExists()
        assertEquals(0, takeBacks)
        compose.onNode(hasText("Undo") and hasAnyAncestor(isDialog())).performClick()
        assertEquals(1, takeBacks)
    }

    @Test
    fun noStepAndNoResultDrawNothing() {
        show(null, writtenAt = null)
        compose.onAllNodesWithText("Undo").assertCountEquals(0)
    }

    @Test
    fun afterATakeBackTheResultLineAndTheNextOlderStepsCardShowTogether() {
        show(
            undoCardOf(textItem(ChangeItem.TITLE, "A", "B")),
            result = TakeBackResult.TAKEN_BACK,
            undoneStepAt = STEP_AT,
        )
        compose.onNodeWithText("Undone: the change of Dec 3, 2026.").assertExists()
        compose.onNodeWithText("After: B").assertExists()
    }

    @Test
    fun aResultWithoutAStepDrawsTheResultAndNoCard() {
        show(null, writtenAt = null, result = TakeBackResult.TAKEN_BACK, undoneStepAt = STEP_AT)
        compose.onNodeWithText("Undone: the change of Dec 3, 2026.").assertExists()
        compose.onAllNodesWithText("Before:", substring = true).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theCardIsInGermanToo() {
        show(
            undoCardOf(
                textItem(ChangeItem.TITLE, "Alt", "Neu"),
                synced,
                earlier = EarlierSteps(2, OLDEST_AT),
                file = FileVsStep.MAYBE_CHANGED,
            ),
        )
        compose.onNodeWithText("Vorher: Alt").assertExists()
        compose.onNodeWithText("Danach: Neu").assertExists()
        compose.onNodeWithText("Vorher: keiner").assertExists()
        compose.onNodeWithText("Danach: 23 Zeilen, 23 mit Zeit").assertExists()
        compose
            .onNodeWithText(
                "Davor gibt es 2 frühere Änderungen der App, die sich danach nacheinander rückgängig machen lassen (die älteste vom 1. Dez. 2026).",
            )
            .assertExists()
        compose
            .onNodeWithText(
                "Die Datei wurde seitdem vielleicht geändert, von dir oder von einer anderen App. Beim Rückgängigmachen prüft die App das zuerst.",
            )
            .assertExists()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun aStepWithoutARecordSaysSoInGerman() {
        show(undoCardOf(json = null))
        compose
            .onNodeWithText(
                "Was genau sich geändert hat, wurde bei dieser Änderung nicht festgehalten.",
            )
            .assertExists()
    }
}
