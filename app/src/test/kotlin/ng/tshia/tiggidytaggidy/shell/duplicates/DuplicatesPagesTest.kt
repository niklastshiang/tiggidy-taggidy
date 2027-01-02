package ng.tshia.tiggidytaggidy.shell.duplicates

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.width
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.KeptPair
import ng.tshia.tiggidytaggidy.core.qualityVerdict
import ng.tshia.tiggidytaggidy.shell.BarView
import ng.tshia.tiggidytaggidy.shell.Mark
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.list.ThumbnailLoader
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.assertWeight
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The card, the two pages and the question (SPEC-duplicates 12 to 14 and 16). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class DuplicatesPagesTest {
    @get:Rule val compose = createComposeRule()

    private val flac = paperBoats(1)
    private val mp3 = paperBoats(2, red = true)
    private val single = paperBoats(3, album = "Single")
    private val taps = mutableListOf<String>()

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        TiggidyTheme(darkTheme = false) { content() }
    }

    private fun showPage(state: DuplicatesState) = show {
        DuplicatesPage(
            state,
            ThumbnailLoader { null },
            onBack = {},
            onOpen = { taps += "open ${it.lastPathSegment}" },
            onAskAgain = { taps += "ask ${it.a}" },
        )
    }

    private fun showFiles(set: DuplicateSet, note: DuplicatesNote? = null) = show {
        WhichStaysPage(
            set,
            note,
            ThumbnailLoader { null },
            onBack = {},
            onKeepAll = { taps += "all" },
            onKeep = { uri: Uri -> taps += "only ${uri.lastPathSegment}" },
        )
    }

    @Test
    fun aFileThatIsNotMeasuredYetHasNoVerdictAndLosesNoItemForIt() {
        // SPEC-song-status 8: the open quality counts as before when files are compared.
        val marks =
            listOf(
                Mark(BarItem.TITLE, MarkState.MET),
                Mark(BarItem.QUALITY, MarkState.NOT_MEASURED),
            )
        val open =
            duplicateFile(
                flac.song,
                "Music/",
                qualityVerdict(flac.song.file, DeepCheck.NotChecked),
                BarView(marks, false),
                awaitsMeasuring = true,
            )
        assertEquals(2, open.items)
        showFiles(DuplicateSet(listOf(open, mp3)))
        compose.onNodeWithText("Not measured yet").assertExists()
        compose.onNodeWithText("Top").assertDoesNotExist()
    }

    @Test
    fun theCardSaysHowManyAndOpensThePage() {
        val state = DuplicatesState(listOf(DuplicateSet(listOf(flac, mp3))))
        show {
            DuplicatesCard(duplicatesOffer(state) { taps += "page" }, ThumbnailLoader { null })
        }
        compose.onNodeWithText("1 song is there twice").performClick()
        assertEquals(listOf("page"), taps)
        assertEquals(0, duplicatesOffer(null) {}.songs)
    }

    @Test
    fun thePageHasASectionForEachKind() {
        showPage(
            DuplicatesState(
                listOf(
                    DuplicateSet(listOf(flac, mp3)),
                    DuplicateSet(listOf(paperBoats(4), single), otherAlbums = true),
                    DuplicateSet(listOf(paperBoats(5), paperBoats(6)), soundCompared = false),
                ),
            ),
        )
        compose.onNodeWithText("FLAC and MP3").assertExists()
        compose.onNodeWithText("2 × FLAC").assertExists()
        compose.onNodeWithText("Sound not compared").assertExists()
        compose.onNodeWithText("On two albums").assertExists()
        compose.onNodeWithText("Kept both").assertDoesNotExist()
        compose.onNodeWithText("Album and Single").performClick()
        assertEquals(listOf("open 4"), taps)
    }

    @Test
    fun anEmptyPageSaysSo() {
        showPage(DuplicatesState())
        compose.onNodeWithText("No doubles in the line-up", substring = true).assertExists()
        compose.onNodeWithText("Twice").assertDoesNotExist()
    }

    @Test
    fun theKeptPairsUnfoldEachWithItsWayBack() {
        val pair = KeptPair("a", "b")
        showPage(DuplicatesState(kept = listOf(KeptSongs(pair, flac.song, mp3.song))))
        compose.onNodeWithText("Ask again").assertDoesNotExist()
        compose
            .onNodeWithText("1 pair")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        compose.onNodeWithContentDescription("Ask about Paper boats again").performClick()
        assertEquals(listOf("ask a"), taps)
    }

    @Test
    fun theRecommendedFileIsChosenAndAnotherCanBe() {
        showFiles(DuplicateSet(listOf(flac, mp3), recommended = flac.uri))
        compose.onAllNodesWithText("Recommended", useUnmergedTree = true).assertCountEquals(1)
        compose.onNode(isSelectable() and hasText("Music/file1.flac")).assertIsSelected()
        compose.onNodeWithText("Keep only this").performClick()
        compose.onNode(isSelectable() and hasText("Download/file2.mp3")).performClick()
        compose.onNodeWithText("Keep only this").performClick()
        // Both weigh the same: one look, one width (SPEC-buttons 2).
        val only = compose.onNodeWithText("Keep only this").assertWeight(ButtonWeight.LEVEL)
        val both = compose.onNodeWithText("Keep both").assertWeight(ButtonWeight.LEVEL)
        assertEquals(
            only.getUnclippedBoundsInRoot().width.value,
            both.getUnclippedBoundsInRoot().width.value,
            1f,
        )
        both.performClick()
        assertEquals(listOf("only 1", "only 2", "all"), taps)
    }

    @Test
    fun withoutARecommendationTheOwnerChoosesFirst() {
        showFiles(DuplicateSet(listOf(flac, single, mp3), otherAlbums = true))
        compose.onNodeWithText("Recommended").assertDoesNotExist()
        compose.onNodeWithText("Keep only this").assertIsNotEnabled()
        compose.onNodeWithText("Keep all").assertIsEnabled()
        compose.onNode(isSelectable() and hasText("Music/file3.flac")).performClick()
        compose.onNodeWithText("Keep only this").performClick()
        assertEquals(listOf("only 3"), taps)
    }

    @Test
    fun aTapThatDidNothingSaysWhy() {
        val set = DuplicateSet(listOf(flac, mp3), soundCompared = false)
        showFiles(set, DuplicatesNote.CHANGED)
        compose.onNodeWithText("Nothing was moved", substring = true).assertExists()
        compose.onNodeWithText("could not be compared", substring = true).assertExists()
    }

    @Test
    fun theQuestionNamesTheFile() {
        show {
            TrashDialog(TrashQuestion(flac, listOf(mp3)), { taps += "yes" }, { taps += "no" })
        }
        compose.onNodeWithText("Move the MP3 to the trash?").assertExists()
        compose.onNodeWithText("Download/file2.mp3 goes", substring = true).assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Move to trash").assertWeight(ButtonWeight.PREFERRED).performClick()
        assertEquals(listOf("no", "yes"), taps)
    }

    @Test
    fun theQuestionForSeveralFilesNamesEach() {
        show { TrashDialog(TrashQuestion(flac, listOf(mp3, single)), {}, {}) }
        compose.onNodeWithText("Move 2 files to the trash?").assertExists()
        compose
            .onNodeWithText("Download/file2.mp3, Music/file3.flac go", substring = true)
            .assertExists()
    }
}
