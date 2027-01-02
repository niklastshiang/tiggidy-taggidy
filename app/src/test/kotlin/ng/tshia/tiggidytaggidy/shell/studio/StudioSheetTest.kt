package ng.tshia.tiggidytaggidy.shell.studio

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import ng.tshia.tiggidytaggidy.pipeline.StepState
import ng.tshia.tiggidytaggidy.pipeline.WorkStep
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.clickTopLeft
import ng.tshia.tiggidytaggidy.shell.hasClickLabel
import ng.tshia.tiggidytaggidy.shell.list.ListScreen
import ng.tshia.tiggidytaggidy.shell.list.ProgressCard
import ng.tshia.tiggidytaggidy.shell.list.ThumbnailLoader
import ng.tshia.tiggidytaggidy.shell.list.mainState
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.assertWeight
import ng.tshia.tiggidytaggidy.shell.status.StatusCardState
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The view behind the status card over the real list (SPEC-studio-view 1, 2, 6): what opens it,
 * what each state shows, and where its taps lead.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class StudioSheetTest {
    @get:Rule val compose = createComposeRule()

    private var open by mutableStateOf(false)
    private var card by mutableStateOf<StatusCardState?>(null)
    private var progress by mutableStateOf<ProgressCard?>(null)
    private var studio by mutableStateOf<StudioState?>(null)
    private var details = 0
    private var syncs = 0
    private var cancels = 0
    private val songs = mutableListOf<Uri>()

    private fun show(withView: Boolean = true) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                ListScreen(
                    mainState().copy(progress = progress),
                    ThumbnailLoader { null },
                    onOpenSong = { songs += it },
                    onOpenSettings = {},
                    onToggleFilter = {},
                    onToggleExisting = {},
                    onFix = {},
                    onCancel = { cancels++ },
                    onStartSync = { syncs++ },
                    statusCard = card,
                    studio =
                        StudioView(
                                open,
                                studio,
                                onOpen = { open = true },
                                onClosed = { open = false },
                                onDetails = { details++ },
                            )
                            .takeIf { withView },
                )
            }
        }
        compose.waitForIdle()
    }

    /** The node with [text] in the sheet, not the one in the list behind it. */
    private fun inSheet(text: String): SemanticsNodeInteraction =
        compose.onNode(
            hasText(text) and
                hasAnyAncestor(isRoot() and hasAnyDescendant(hasText("All the details"))),
        )

    /** As a screen reader taps: the sheet opens half way, its end is below the screen's edge. */
    private fun SemanticsNodeInteraction.tap() {
        performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    /** How far below the window's upper edge [text] stands in the sheet. */
    private fun heightOf(text: String): Float =
        inSheet(text).fetchSemanticsNode().positionInWindow.y

    private fun sheets() = compose.onAllNodesWithText("All the details")

    @Test
    fun aTapOnTheCardOpensTheViewAndStartsNothing() {
        card = StatusCardState.Working(7, 40)
        studio = workingOn(mapOf(WorkStep.LYRICS to StepState.RUNNING))
        show()
        sheets().assertCountEquals(0)
        compose.onNode(hasClickLabel("Show what is happening")).clickTopLeft()
        compose.waitForIdle()
        assertTrue(open)
        inSheet("In the studio").assertExists()
        inSheet("7 of 40 songs done.").assertExists()
        inSheet("Looking for lyrics").assertExists()
        inSheet("Up next").assertExists()
        inSheet("and 12 more songs").assertExists()
        inSheet("Just finished").assertExists()
        assertEquals(0, syncs)
        assertEquals(0, cancels)
    }

    @Test
    fun withoutAViewTheCardIsNoButton() {
        card = StatusCardState.Working(7, 40)
        show(withView = false)
        compose.onAllNodes(hasClickLabel("Show what is happening")).assertCountEquals(0)
        compose.onNodeWithText("Songs in the studio").assertExists()
    }

    @Test
    fun theCardsOwnButtonStillDoesWhatItDid() {
        card = StatusCardState.WaitingForCharger(5, alsoNetwork = false)
        show()
        compose.onNode(hasText("Start now") and hasClickAction()).performClick()
        assertFalse("the button does not open the view", open)
        compose.onNodeWithText("Start").assertExists()
    }

    @Test
    fun theTimingCardOpensTheViewTooAndItsCancelDoesNot() {
        card = StatusCardState.Timing
        progress = ProgressCard("Song", 2, 5, 1, 4)
        studio = workingOn(emptyMap())
        show()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(1, cancels)
        assertFalse(open)
        compose.onNode(hasClickLabel("Show what is happening")).clickTopLeft()
        compose.waitForIdle()
        inSheet("In the studio").assertExists()
        inSheet("Cancel").assertWeight(ButtonWeight.LEVEL).tap()
        assertEquals(2, cancels)
        assertTrue("the view stays and shows what comes next", open)
    }

    @Test
    fun theTwoLinesOfWhatIsMissingDoNotContradictEachOther() {
        card = StatusCardState.WaitingForCharger(3, alsoNetwork = false, lookupsGoOn = true)
        studio =
            StudioState(
                StudioWork(),
                StudioRecent(network = StatusCardState.WaitingForNetwork(2)),
            )
        open = true
        show()
        inSheet(
                "2 songs wait for lyrics, tags or covers. " +
                    "The app looks them up when Wi-Fi is there.",
            )
            .assertExists()
        inSheet(
                "3 songs wait. Timing, BPM and the quality check happen only while the phone charges.",
            )
            .assertExists()
    }

    @Test
    fun whatIsMissingIsSaidWithTheCardsOwnButton() {
        card = StatusCardState.WaitingForCharger(5, alsoNetwork = false)
        studio =
            StudioState(
                StudioWork(),
                StudioRecent(network = StatusCardState.WaitingForNetwork(3)),
            )
        open = true
        show()
        inSheet("Still missing").assertExists()
        inSheet("Wi-Fi").assertExists()
        inSheet("Charger").assertExists()
        inSheet("Start now").assertHasClickAction().tap()
        // The dialog the card opens as well; the run starts only there.
        assertFalse(open)
        sheets().assertCountEquals(0)
        assertEquals(0, syncs)
        compose.onNodeWithText("Start").performClick()
        assertEquals(1, syncs)
    }

    @Test
    fun aSongAndTheDetailsCloseTheViewFirst() {
        card = StatusCardState.Working(7, 40)
        studio = workingOn(mapOf(WorkStep.TAGS to StepState.FOUND))
        open = true
        show()
        inSheet("Song 2").tap()
        assertFalse(open)
        assertEquals(listOf(TestRows.uri(2)), songs)
        compose.runOnIdle { open = true }
        compose.waitForIdle()
        inSheet("All the details").tap()
        assertFalse(open)
        assertEquals(1, details)
    }

    @Test
    fun theOpenViewFollowsTheCardWhenTheRunEnds() {
        card = StatusCardState.Working(39, 40)
        studio = workingOn(mapOf(WorkStep.SAVE to StepState.RUNNING))
        open = true
        show()
        inSheet("Saving the result").assertExists()
        compose.runOnIdle { card = StatusCardState.Done(1_000L, 11) }
        compose.waitForIdle()
        inSheet("All in tune").assertExists()
        compose.onAllNodesWithText("Saving the result").assertCountEquals(0)
        inSheet("Just finished").assertExists()
    }

    @Test
    fun beforeTheFirstReadingTheCardsWordsStandAlone() {
        card = StatusCardState.Working(0, null)
        open = true
        show()
        inSheet("In the studio").assertExists()
        inSheet("Checking which songs need studio time.").assertExists()
        compose.onAllNodesWithText("Up next").assertCountEquals(0)
    }

    @Test
    fun theFirstReadingDoesNotMoveTheSheet() {
        card = StatusCardState.Working(7, 40)
        open = true
        show()
        val before = heightOf("In the studio")
        compose.runOnIdle { studio = workingOn(mapOf(WorkStep.LYRICS to StepState.RUNNING)) }
        compose.waitForIdle()
        inSheet("Looking for lyrics").assertExists()
        assertEquals(before, heightOf("In the studio"), 0.5f)
    }

    /** At a phone's height, where the sheet is higher than half the window. */
    @Test
    @Config(qualifiers = "w412dp-h900dp-xhdpi")
    fun theNextSongDoesNotMoveWhatStandsBelowIt() {
        card = StatusCardState.Working(7, 40)
        studio = workingOn(WorkStep.entries.associateWith { StepState.FOUND })
        open = true
        show()
        val before = heightOf("Up next")
        compose.runOnIdle { studio = workingOn(emptyMap()) }
        compose.waitForIdle()
        compose.onAllNodesWithText("Lyrics found").assertCountEquals(0)
        assertEquals(before, heightOf("Up next"), 0.5f)
    }
}
