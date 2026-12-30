package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import ng.tshia.tiggidytaggidy.pipeline.RequestReach
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The dialog of "Start now" says what the run does about a network with a data limit (SPEC-status
 * F6, question 7): with the switch off the lookups wait for one without; with it on they use it.
 * Where there is one without a limit, nothing waits and nothing is said (SPEC-start-now 2).
 */
@RunWith(RobolectricTestRunner::class)
class SyncDialogMeteredTest {
    @get:Rule val compose = createComposeRule()

    private val off = "It looks up lyrics, tags and covers once there is Wi-Fi."
    private val on = "The lookups use mobile data."

    private fun show(state: ListState, reach: RequestReach = RequestReach.METERED) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SyncDialog(
                    state,
                    lowWithoutCharger = false,
                    reach = reach,
                    onStart = {},
                    onDismiss = {},
                )
            }
        }
    }

    @Test
    fun withTheSwitchOffTheDialogSaysTheLookupsWait() {
        show(mainState().copy(progress = null, manualMetered = false))
        compose.onNodeWithText(off).assertExists()
        compose.onAllNodesWithText(on).assertCountEquals(0)
    }

    @Test
    fun withTheSwitchOnTheDialogSaysTheLookupsMayUseTheNetwork() {
        show(mainState().copy(progress = null, manualMetered = true))
        compose.onNodeWithText(on).assertExists()
        compose.onAllNodesWithText(off).assertCountEquals(0)
    }

    @Test
    fun onANetworkWithoutALimitTheDialogSaysNothingAboutIt() {
        show(mainState().copy(progress = null), RequestReach.UNMETERED)
        compose.onAllNodesWithText(off).assertCountEquals(0)
        compose.onAllNodesWithText(on).assertCountEquals(0)
    }

    @Test
    fun withoutAnyNetworkAndTheSwitchOnTheLookupsWaitForInternet() {
        show(mainState().copy(progress = null, manualMetered = true), RequestReach.NONE)
        compose
            .onNodeWithText("It looks up lyrics, tags and covers once there is internet.")
            .assertExists()
        compose.onAllNodesWithText(on).assertCountEquals(0)
    }

    @Test
    fun whileTheServiceRunsTheDialogHasNothingToSayAboutTheNetwork() {
        show(mainState().copy(manualMetered = false))
        compose.onAllNodesWithText(off).assertCountEquals(0)
        compose.onAllNodesWithText(on).assertCountEquals(0)
    }

    @Test
    fun theStateTakesTheSwitchFromTheSettings() {
        assertFalse(ListState::manualMetered.get(mainState()))
        assertTrue(mainState().copy(manualMetered = true).manualMetered)
        assertFalse(SettingsSnapshot().manualMetered)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de")
class SyncDialogMeteredGermanTest {
    @get:Rule val compose = createComposeRule()

    private fun show(state: ListState, reach: RequestReach = RequestReach.METERED) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SyncDialog(
                    state,
                    lowWithoutCharger = false,
                    reach = reach,
                    onStart = {},
                    onDismiss = {},
                )
            }
        }
    }

    @Test
    fun theGermanLinesSayTheSameInBothPositions() {
        show(mainState().copy(progress = null, manualMetered = false))
        compose
            .onNodeWithText(
                "Songtexte, Tags und Cover sucht sie erst im WLAN.",
            )
            .assertExists()
    }

    @Test
    fun theGermanLineWithTheSwitchOn() {
        show(mainState().copy(progress = null, manualMetered = true))
        compose
            .onNodeWithText(
                "Die Suche nutzt mobile Daten.",
            )
            .assertExists()
    }
}
