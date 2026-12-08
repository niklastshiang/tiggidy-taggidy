package ng.tshia.tiggidytaggidy.shell.cleanup

import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The page "Clean up lyrics" at the Pixel 6's width (SPEC-lyrics-cleanup 12, 15 and 16). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class CleanUpScreenTest {
    @get:Rule val compose = createComposeRule()

    private val ticks = mutableListOf<Pair<Uri, Boolean>>()
    private var starts = 0
    private var stops = 0
    private var backs = 0

    private fun show(
        songs: List<SongToClean>?,
        run: CleanUpState = CleanUpState.Idle,
        unticked: Set<Uri> = emptySet(),
    ) = compose.setContent {
        TiggidyTheme(darkTheme = false) {
            CleanUpScreen(
                CleanUpView(songs, unticked, run),
                onBack = { backs++ },
                onTick = { uri, on -> ticks += uri to on },
                onStart = { starts++ },
                onStop = { stops++ },
            )
        }
    }

    private fun songs(count: Int) = (1..count).map { songToCleanUp(it) }

    private fun lines(text: String): Int {
        val layouts = mutableListOf<TextLayoutResult>()
        val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        return layouts.single().lineCount
    }

    @Test
    fun whileTheIndexIsLookedThroughThePageSaysSo() {
        show(null)
        compose.onNodeWithContentDescription("Looking through the lyrics").assertIsDisplayed()
        compose.onNodeWithText("Nothing to clean up").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
    }

    @Test
    fun withNothingToDoItSaysSoAndHasNoButton() {
        show(emptyList())
        compose.onNodeWithText("Nothing to clean up").assertIsDisplayed()
        compose
            .onNodeWithText("No credits or adverts were found in your songs’ lyrics.")
            .assertIsDisplayed()
        compose.onNodeWithText("No song is ticked").assertDoesNotExist()
    }

    @Test
    fun oneSongShowsItsLinesATickAndTheButton() {
        show(songs(1))
        compose.onNodeWithText("1 song has credits or adverts", substring = true).assertExists()
        compose
            .onNode(isToggleable())
            .assertIsOn()
            .assert(hasText("Song 1"))
            .assert(hasText("Artist 1"))
            .assert(hasText("Written by Jane Doe"))
            .assert(hasText("again12Embed → again"))
            .performClick()
        assertEquals(listOf(songToCleanUp(1).uri to false), ticks)
        compose.onAllNodesWithContentDescription("Goes: Written by Jane Doe").assertCountEquals(1)
        compose.onNodeWithText("Clean up 1 song").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, starts)
    }

    @Test
    fun theButtonStaysInPlaceUnderManySongsAndCountsTheTickedOnes() {
        show(songs(40), unticked = setOf(songToCleanUp(2).uri))
        compose.onNodeWithText("40 songs have credits or adverts", substring = true).assertExists()
        compose.onNode(isToggleable() and hasText("Song 2")).assertIsOff()
        compose.onNodeWithText("Clean up 39 songs").assertIsDisplayed()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Song 40"))
        compose.onNodeWithText("Song 40").assertIsDisplayed()
        compose.onNodeWithText("Clean up 39 songs").assertIsDisplayed()
    }

    @Test
    fun withoutATickThereIsNoButton() {
        show(songs(1), unticked = setOf(songToCleanUp(1).uri))
        compose.onNodeWithText("No song is ticked").assertIsDisplayed()
        compose.onNodeWithText("Clean up 0 songs").assertDoesNotExist()
    }

    @Test
    fun aSongWithoutAnArtistSaysSo() {
        show(listOf(songToCleanUp(1, artist = " ")))
        compose.onNodeWithText("Unknown artist").assertExists()
    }

    @Test
    fun whileItRunsThePageShowsHowFarItIsAndCanBeStopped() {
        show(null, CleanUpState.Running(2, 5, "Song 2"))
        compose.onNodeWithText("2/5").assertIsDisplayed()
        compose.onNodeWithText("Song 2").assertIsDisplayed()
        compose.onNodeWithText("You can leave this page, the clean-up goes on.").assertIsDisplayed()
        val bar = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        val progress =
            compose
                .onNode(bar)
                .fetchSemanticsNode()
                .config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(0.2f, progress.current, 0.001f)
        compose.onNodeWithText("Stop after this song").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, stops)
        compose.onNodeWithContentDescription("Looking through the lyrics").assertDoesNotExist()
    }

    @Test
    fun stoppedItSaysSoInPlaceOfTheButton() {
        show(songs(5), CleanUpState.Running(2, 5, "Song 2", stopping = true))
        compose.onNodeWithText("Stops after this song").assertIsDisplayed()
        compose.onNodeWithText("Stop after this song").assertDoesNotExist()
        compose.onNodeWithText("Clean up 5 songs").assertDoesNotExist()
    }

    @Test
    fun theResultCountsTheSongsAndSaysWhyOthersWereLeftOut() {
        show(
            songs(2),
            CleanUpState.Done(3, mapOf(WriteResult.CHANGED to 1, WriteResult.UNSUPPORTED to 2)),
        )
        compose.onNodeWithText("3 songs cleaned up").assertIsDisplayed()
        compose
            .onNodeWithText("1 song was left out: the file changed in the meantime.")
            .assertIsDisplayed()
        compose
            .onNodeWithText("2 songs were left out: this kind of file cannot take it.")
            .assertIsDisplayed()
        compose.onNodeWithText("“Take back the last run”", substring = true).assertIsDisplayed()
        compose.onNodeWithText("2 songs still have credits", substring = true).assertExists()
        compose.onNodeWithText("Clean up 2 songs").assertIsDisplayed()
    }

    @Test
    fun whenNoSongWasCleanedThereIsNothingToTakeBack() {
        show(emptyList(), CleanUpState.Done(0, mapOf(WriteResult.GONE to 1)))
        compose.onNodeWithText("0 songs cleaned up").assertIsDisplayed()
        compose.onNodeWithText("“Take back the last run”", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Nothing to clean up").assertDoesNotExist()
    }

    @Test
    fun duringOtherWorkItSaysSoAndOffersTheSongsAgain() {
        show(songs(1), CleanUpState.Busy)
        compose
            .onNodeWithText("The app is working on songs right now. Try again afterwards.")
            .assertIsDisplayed()
        compose.onNodeWithText("Clean up 1 song").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun theGermanPageReadsWellAndItsButtonIsOneLine() {
        show(songs(12))
        compose.onNodeWithText("Songtexte aufräumen").assertIsDisplayed()
        compose.onNodeWithText("12 Songs haben Credits", substring = true).assertIsDisplayed()
        assertEquals(1, lines("12 Songs aufräumen"))
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun theGermanProgressFitsToo() {
        show(null, CleanUpState.Running(1, 800, "Song 1"))
        compose.onNodeWithText("1/800").assertIsDisplayed()
        assertEquals(1, lines("Nach diesem Song anhalten"))
    }
}
