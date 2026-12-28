package ng.tshia.tiggidytaggidy.shell.setup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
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

/** The mode step's screen in German (drawing `release7/setup-mode.html`; app-shell-76). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w412dp-h915dp-xhdpi")
class SetupModeStepGermanTest {
    @get:Rule val compose = createComposeRule()

    /**
     * A mode note as the screen writes it: with the undo control's own name, read from its string.
     */
    private fun modeNote(note: Int): String {
        val app = RuntimeEnvironment.getApplication()
        return app.getString(note, app.getString(R.string.song_undo_action))
    }

    private val selected = mutableListOf<WriteMode>()
    private var confirmed = 0
    private var notSaved = false
    private val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

    private fun show(mode: WriteMode = WriteMode.AUTOMATIC, fontScale: Float = 1f) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TiggidyTheme(darkTheme = false) {
                    SetupStepScreen(
                        stepState(SetupStep.WRITE_MODE),
                        onFix = {},
                        onAdvance = {},
                        selectedMode = mode,
                        onSelectMode = { selected += it },
                        onConfirmMode = { confirmed++ },
                        modeNotSaved = notSaved,
                    )
                }
            }
        }
    }

    @Test
    fun theStepSpeaksGermanWithTheRadiosAndTheNote() {
        show()
        compose.onNodeWithText("Soll die App einfach machen oder vorher fragen?").assertExists()
        compose.onNodeWithText("Schritt 3 von 10").assertExists()
        compose.onNodeWithContentDescription("Wie die App arbeitet").assertExists()
        compose.onNode(radio and hasText("Einfach machen")).assertIsSelected()
        compose.onNode(radio and hasText("Vorher fragen")).performClick()
        assertEquals(listOf(WriteMode.MANUAL), selected)
        compose
            .onNodeWithText(
                modeNote(R.string.setup_mode_note_auto),
            )
            .assertExists()
        compose.onAllNodesWithText("Überspringen").assertCountEquals(0)
        compose.onNodeWithText("Weiter").performClick()
        assertEquals(1, confirmed)
    }

    @Test
    fun theNoteOfTheManualModeIsTrueToo() {
        show(WriteMode.MANUAL)
        compose
            .onNodeWithText(
                modeNote(R.string.setup_mode_note_manual),
            )
            .assertExists()
    }

    @Test
    fun atFontScale2TheGermanStepCanBeReached() {
        show(fontScale = 2f)
        compose.onNode(radio and hasText("Einfach machen")).performScrollTo().assertIsDisplayed()
        compose.onNode(radio and hasText("Vorher fragen")).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Weiter").assertIsDisplayed()
    }

    @Test
    fun aChoiceThatCouldNotBeSavedIsToldAndTheStepStaysAsItIs() {
        notSaved = true
        show()
        compose
            .onNodeWithText("Die Wahl ließ sich nicht speichern. Bitte versuche es noch einmal.")
            .performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText("Weiter").assertIsDisplayed()
    }

    @Test
    fun withoutAFailureThereIsNoSuchNote() {
        show()
        compose
            .onAllNodesWithText(
                "Die Wahl ließ sich nicht speichern. Bitte versuche es noch einmal.",
            )
            .assertCountEquals(0)
    }
}
