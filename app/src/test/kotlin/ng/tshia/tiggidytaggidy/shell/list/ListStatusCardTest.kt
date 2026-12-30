package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.pipeline.AligningKind
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.status.AsksAgain
import ng.tshia.tiggidytaggidy.shell.status.StatusCardState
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
 * The status card at the top of the list (SPEC-status 1): where it stands, which state draws what,
 * and what a tap on its button leads to. Native graphics, so that text has its real widths.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class ListStatusCardTest {
    @get:Rule val compose = createComposeRule()

    private var cancelled = 0
    private var syncs = 0
    private var looks = 0
    private var retries = 0

    private fun show(state: ListState, card: StatusCardState?, fontScale: Float = 1f) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TiggidyTheme(darkTheme = false) {
                    ListScreen(
                        state,
                        ThumbnailLoader { null },
                        onOpenSong = {},
                        onOpenSettings = {},
                        onToggleFilter = {},
                        onToggleExisting = {},
                        onFix = {},
                        onCancel = { cancelled++ },
                        onStartSync = { syncs++ },
                        onLookThrough = { looks++ },
                        onTryGrantsAgain = { retries++ },
                        statusCard = card,
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    /** The list of the fixtures without its running progress card. */
    private fun plain() = mainState().copy(progress = null)

    @Test
    fun theCardStandsAboveTheNoticesAndSaysPaused() {
        show(
            plain().copy(notices = listOf(notice(SetupStep.READ_MEDIA_AUDIO))),
            StatusCardState.Paused,
        )
        val card = compose.onNodeWithText("Paused").getBoundsInRoot()
        val notice = compose.onNodeWithText("Music access needed").getBoundsInRoot()
        assertTrue("the card is above the notice", card.bottom <= notice.top)
        compose.onAllNodesWithText("Work on songs now").assertCountEquals(0)
    }

    @Test
    fun workingShowsTheCountAndABarWithAValue() {
        show(plain(), StatusCardState.Working(7, 40))
        compose.onNodeWithText("Songs in the studio").assertExists()
        compose.onNodeWithText("7 of 40 songs done.").assertExists()
        compose.onNodeWithContentDescription("Progress: 17%").assertExists()
    }

    @Test
    fun workingWithoutATotalLooksAtTheSongsAndHasABarWithoutAValue() {
        show(plain(), StatusCardState.Working(0, null))
        compose.onNodeWithText("Checking which songs need studio time.").assertExists()
        compose.onAllNodesWithContentDescription("Progress", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("0 of 0", substring = true).assertCountEquals(0)
    }

    @Test
    fun theChargerWaitHasOneButtonThatOpensTheDialogAndStartsNothingItself() {
        show(plain(), StatusCardState.WaitingForCharger(5, alsoNetwork = false))
        compose.onNodeWithText("Back on at the charger").assertExists()
        assertEquals(0, syncs)
        compose
            .onNodeWithText("Work on songs now")
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        // Today's dialog opens; the run starts only with its own Start.
        compose.onNodeWithText("Start").assertExists()
        assertEquals(0, syncs)
        compose.onNodeWithText("Start").performClick()
        assertEquals(1, syncs)
    }

    @Test
    fun theNetworkWaitAndTheCannotTellCardHaveNoButton() {
        show(plain(), StatusCardState.WaitingForNetwork(3))
        compose.onNodeWithText("Back on with a network without a data limit").assertExists()
        compose.onAllNodesWithText("Work on songs now").assertCountEquals(0)
    }

    @Test
    fun theNetworkWaitThatATapEndsHasTheButton() {
        show(plain(), StatusCardState.WaitingForNetwork(3, tapHelps = true))
        compose.onNodeWithText("Work on songs now").assertHasClickAction()
    }

    @Test
    fun theTimingStateShowsTheProgressCardOnceWithItsCancel() {
        show(
            mainState().copy(progress = ProgressCard("Song", 2, 5, 1, 4)),
            StatusCardState.Timing,
        )
        compose.onAllNodesWithText("Cancel").assertCountEquals(1)
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(1, cancelled)
    }

    @Test
    fun withoutAStatusCardTheProgressCardKeepsItsPlace() {
        show(mainState().copy(progress = ProgressCard("Song", 2, 5, 1, 4)), null)
        compose.onAllNodesWithText("Cancel").assertCountEquals(1)
    }

    @Test
    fun theDoneStateIsHiddenAndSoIsNoState() {
        show(plain(), StatusCardState.Done(1_000L, 11))
        compose.onAllNodesWithText("All in tune").assertCountEquals(0)
        compose.onAllNodesWithText("Last looked", substring = true).assertCountEquals(0)
    }

    @Test
    fun showingTheCardStartsNothing() {
        show(plain(), StatusCardState.WaitingForCharger(5, alsoNetwork = true))
        assertEquals(0, syncs)
        assertEquals(0, cancelled)
    }

    @Test
    fun theHearingShowsTheProgressCardInItsHearingFormOnceWithItsCancel() {
        show(
            plain().copy(progress = ProgressCard("Song", 2, 5, 0, 0, AligningKind.HEARING)),
            StatusCardState.Listening,
        )
        compose.onNodeWithText("Listening for the genre").assertExists()
        compose.onAllNodesWithText("Timing lyrics").assertCountEquals(0)
        compose.onAllNodesWithText("Cancel").assertCountEquals(1)
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(1, cancelled)
    }

    @Test
    fun theDialogsRunningLineNamesTheHearing() {
        show(
            plain().copy(progress = ProgressCard("Song", 2, 5, 0, 0, AligningKind.HEARING)),
            StatusCardState.Listening,
        )
        compose.onNodeWithContentDescription("Work on songs now").performClick()
        compose
            .onNodeWithText(
                "The genre of a song is being listened for right now.",
                substring = true,
            )
            .assertExists()
        compose.onAllNodesWithText("Lyrics are being timed", substring = true).assertCountEquals(0)
    }

    @Test
    fun theLowBatteryAndTheSilentServiceOfferWorkOnSongsNowAndTheOwnerWaitOffersLookThrough() {
        show(plain(), StatusCardState.StoppedAtLowBattery(18, 5))
        compose.onNodeWithText("Stopped at 18 % battery").assertExists()
        compose.onNodeWithText("Work on songs now").assertHasClickAction()
    }

    @Test
    fun theSilentServiceShowsItsNameAndWhenItIsAskedAgain() {
        show(plain(), StatusCardState.ServiceSilent("LRCLIB", 4, AsksAgain.InMinutes(15)))
        compose.onNodeWithText("LRCLIB did not answer").assertExists()
        compose.onNodeWithText("Work on songs now").performClick()
        compose.onNodeWithText("Start").assertExists()
        assertEquals(0, syncs)
    }

    @Test
    fun theOwnerWaitLeadsBackToTheSuggestionsAndStartsNothingElse() {
        show(plain(), StatusCardState.WaitingForOwner(3))
        compose.onNodeWithText("That’s your cue").assertExists()
        compose.onAllNodesWithText("Work on songs now").assertCountEquals(0)
        assertEquals(0, looks)
        compose.onNodeWithText("Look through").performClick()
        assertEquals(1, looks)
        assertEquals(0, syncs)
    }

    @Test
    fun theRefusedSongsCardReplacesTheAmberNoticeAndItsButtonStartsOnePass() {
        show(plain().copy(grantsLeft = 3), StatusCardState.SongsCannotBeWritten(3))
        compose.onNodeWithText("3 songs could not be unlocked for writing").assertExists()
        compose.onAllNodesWithText("Try again").assertCountEquals(1)
        compose.onNodeWithText("Try again").performClick()
        assertEquals(1, retries)
        assertEquals(0, syncs)
    }

    @Test
    fun withoutAWiredCardTheAmberNoticeStaysWhereTheListNeedsIt() {
        show(plain().copy(grantsLeft = 3), null)
        compose.onNodeWithText("3 songs could not be unlocked for writing").assertExists()
        compose.onAllNodesWithText("Try again").assertCountEquals(1)
    }

    @Test
    fun gettingWriteAccessHasNoButton() {
        show(plain(), StatusCardState.GettingWriteAccess(3))
        compose.onNodeWithText("Getting write access").assertExists()
        compose.onNodeWithText("Asking Android for write access to 3 songs.").assertExists()
        compose.onAllNodesWithText("Try again").assertCountEquals(0)
        compose.onAllNodesWithText("Work on songs now").assertCountEquals(0)
    }
}
