package ng.tshia.tiggidytaggidy.shell.setup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The mode step's screen, English (drawing `release7/setup-mode.html`; app-shell-76). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class SetupModeStepScreenTest {
    @get:Rule val compose = createComposeRule()

    /**
     * A mode note as the screen writes it: with the undo control's own name, read from its string.
     */
    private fun modeNote(note: Int): String {
        val app = RuntimeEnvironment.getApplication()
        return app.getString(note, app.getString(R.string.song_undo_action))
    }

    private val fixes = mutableListOf<Fix>()
    private val selected = mutableListOf<WriteMode>()
    private var advanced = 0
    private var confirmed = 0
    private var notSaved = false

    internal fun show(
        mode: WriteMode = WriteMode.AUTOMATIC,
        fontScale: Float = 1f,
        dark: Boolean = false,
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TiggidyTheme(darkTheme = dark) {
                    SetupStepScreen(
                        stepState(SetupStep.WRITE_MODE),
                        onFix = { fixes += it },
                        onAdvance = { advanced++ },
                        selectedMode = mode,
                        onSelectMode = { selected += it },
                        onConfirmMode = { confirmed++ },
                        modeNotSaved = notSaved,
                    )
                }
            }
        }
    }

    private val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

    @Test
    fun theStepAsksTheQuestionAndShowsItsPlaceAmongTheSteps() {
        show()
        compose.onNodeWithText("Should the app just do it, or ask first?").assertExists()
        compose.onNodeWithText("Step 3 of 10").assertExists()
    }

    @Test
    fun theChoiceIsARealRadioGroupOfTwoWithTheAutomaticModeSelected() {
        show()
        compose
            .onNodeWithContentDescription("How the app works")
            .assert(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup),
            )
        compose.onAllNodes(isSelectable()).assertCountEquals(2)
        compose.onAllNodes(radio).assertCountEquals(2)
        compose.onNode(radio and hasText("Just do it")).assertIsSelected()
        compose.onNode(radio and hasText("Ask first")).assertIsNotSelected()
        compose
            .onNodeWithText(
                "The app fills gaps right away and also improves what is there: titles, artists, genres and covers. Other changes it only suggests.",
            )
            .assertExists()
        compose
            .onNodeWithText("The app prepares everything and writes only when you agree.")
            .assertExists()
    }

    @Test
    fun theSelectionFollowsWhatTheFlowHolds() {
        show(WriteMode.MANUAL)
        compose.onNode(radio and hasText("Ask first")).assertIsSelected()
        compose.onNode(radio and hasText("Just do it")).assertIsNotSelected()
    }

    @Test
    fun eachRadioIsAtLeast48DpHighAndWide() {
        show()
        for (name in listOf("Just do it", "Ask first")) {
            compose
                .onNode(radio and hasText(name))
                .assertHeightIsAtLeast(48.dp)
                .assertWidthIsAtLeast(48.dp)
        }
    }

    @Test
    fun aTapOnARadioTellsTheModeAndStoresNothingItself() {
        show()
        compose.onNode(radio and hasText("Ask first")).performClick()
        assertEquals(listOf(WriteMode.MANUAL), selected)
        assertEquals(0, confirmed)
        assertEquals(0, advanced)
        assertEquals(emptyList<Fix>(), fixes)
    }

    @Test
    fun continueConfirmsAndThereIsNoSkip() {
        show()
        compose.onAllNodesWithText("Skip").assertCountEquals(0)
        compose.onNodeWithText("Continue").performClick()
        assertEquals(1, confirmed)
        assertEquals(0, advanced)
        assertEquals(emptyList<Fix>(), fixes)
    }

    @Test
    fun theNoteSaysTruthfullyWhatTheChosenModeDoes() {
        show(WriteMode.AUTOMATIC)
        compose
            .onNodeWithText(
                modeNote(R.string.setup_mode_note_auto),
            )
            .assertExists()
    }

    @Test
    fun theNoteOfTheManualModeSaysTheAppWritesOnlyWhenYouAccept() {
        show(WriteMode.MANUAL)
        compose
            .onNodeWithText(
                modeNote(R.string.setup_mode_note_manual),
            )
            .assertExists()
        compose.onAllNodesWithText("by itself", substring = true).assertCountEquals(0)
    }

    @Test
    fun atFontScale2EverythingCanBeReachedAndTheButtonStaysOnScreen() {
        show(fontScale = 2f)
        compose
            .onNodeWithText("Should the app just do it, or ask first?")
            .performScrollTo()
            .assertIsDisplayed()
        compose.onNode(radio and hasText("Just do it")).performScrollTo().assertIsDisplayed()
        compose.onNode(radio and hasText("Ask first")).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Continue").assertIsDisplayed()
    }

    @Test
    fun theDarkThemeDrawsTheSameStep() {
        show(dark = true)
        compose.onNode(radio and hasText("Just do it")).assertIsSelected()
    }

    @Test
    fun aChoiceThatCouldNotBeSavedIsToldAndTheStepStaysAsItIs() {
        notSaved = true
        show()
        compose
            .onNodeWithText("The choice could not be saved. Please try again.")
            .performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText("Continue").assertIsDisplayed()
    }

    @Test
    fun withoutAFailureThereIsNoSuchNote() {
        show()
        compose
            .onAllNodesWithText("The choice could not be saved. Please try again.")
            .assertCountEquals(0)
    }
}
