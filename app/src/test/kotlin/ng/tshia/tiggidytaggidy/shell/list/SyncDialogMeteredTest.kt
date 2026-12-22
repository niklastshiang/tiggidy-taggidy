package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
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
 * The dialog of "Work on songs now" says what the run does about a network with a data limit
 * (SPEC-status F6, question 7): with the switch off the lookups wait for a network without one and
 * the songs that wait for timing start at once; with it on the lookups may use such a network.
 */
@RunWith(RobolectricTestRunner::class)
class SyncDialogMeteredTest {
    @get:Rule val compose = createComposeRule()

    private val off =
        "Lookups for lyrics, tags and covers wait for a network without a data limit; songs that wait for timing start at once."
    private val on =
        "The lookups for lyrics, tags and covers may use a network with a data limit, because you allowed it in the settings."

    private fun show(state: ListState) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SyncDialog(state, lowWithoutCharger = false, onStart = {}, onDismiss = {})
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

    private fun show(state: ListState) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SyncDialog(state, lowWithoutCharger = false, onStart = {}, onDismiss = {})
            }
        }
    }

    @Test
    fun theGermanLinesSayTheSameInBothPositions() {
        show(mainState().copy(progress = null, manualMetered = false))
        compose
            .onNodeWithText(
                "Das Suchen von Songtexten, Tags und Covern wartet auf ein Netz ohne Datenlimit; wartende Songs werden sofort bearbeitet.",
            )
            .assertExists()
    }

    @Test
    fun theGermanLineWithTheSwitchOn() {
        show(mainState().copy(progress = null, manualMetered = true))
        compose
            .onNodeWithText(
                "Das Suchen von Songtexten, Tags und Covern darf ein Netz mit Datenlimit nutzen, weil du es in den Einstellungen erlaubt hast.",
            )
            .assertExists()
    }
}
