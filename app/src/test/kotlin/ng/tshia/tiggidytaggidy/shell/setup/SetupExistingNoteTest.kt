package ng.tshia.tiggidytaggidy.shell.setup

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The sentence under the mode step's switch (SPEC-says-what-it-does 2): the number only when it is
 * above zero, "many nights" from 100 songs and whenever the number is not known, and the other
 * sentence while the switch is off.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class SetupExistingNoteTest {
    @get:Rule val compose = createComposeRule()

    private val toggled = mutableListOf<Boolean>()

    private fun show(on: Boolean = true, count: Int? = null) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SetupStepScreen(
                    stepState(SetupStep.WRITE_MODE),
                    onFix = {},
                    onAdvance = {},
                    existingOn = on,
                    songCount = count,
                    onSelectExisting = { toggled += it },
                )
            }
        }
    }

    private fun noteIs(text: String) {
        compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theCasesAreChosenByTheSwitchAndTheCount() {
        assertEquals(ExistingNote.Off, existingNote(on = false, count = 724))
        assertEquals(ExistingNote.Off, existingNote(on = false, count = null))
        assertEquals(ExistingNote.Unknown, existingNote(on = true, count = null))
        assertEquals(ExistingNote.Unknown, existingNote(on = true, count = 0))
        assertEquals(ExistingNote.Unknown, existingNote(on = true, count = -1))
        assertEquals(ExistingNote.Few(1), existingNote(on = true, count = 1))
        assertEquals(ExistingNote.Few(99), existingNote(on = true, count = 99))
        assertEquals(ExistingNote.Many(100), existingNote(on = true, count = 100))
        assertEquals(ExistingNote.Many(724), existingNote(on = true, count = 724))
    }

    @Test
    fun knownManyNamesTheNumberAndManyNights() {
        show(count = 724)
        noteIs("The 724 songs already on the phone are worked on too. This takes many nights.")
    }

    @Test
    fun exactlyAHundredIsMany() {
        show(count = 100)
        noteIs("The 100 songs already on the phone are worked on too. This takes many nights.")
    }

    @Test
    fun knownFewNamesTheNumberAndNoTimeClaim() {
        show(count = 99)
        noteIs("The 99 songs already on the phone are worked on too.")
        compose.onAllNodesWithText("many nights", substring = true).assertCountEquals(0)
    }

    @Test
    fun exactlyOneSongHasItsOwnSentence() {
        show(count = 1)
        noteIs("The one song already on the phone is worked on too.")
    }

    @Test
    fun unknownAndZeroSayManyNightsWithoutANumber() {
        show(count = null)
        noteIs("The songs already on the phone are worked on too. This takes many nights.")
    }

    @Test
    fun zeroIsTheSentenceOfTheUnknownAndNeverShowsANumber() {
        show(count = 0)
        noteIs("The songs already on the phone are worked on too. This takes many nights.")
        compose.onAllNodesWithText("0 songs", substring = true).assertCountEquals(0)
    }

    @Test
    fun theSwitchOffSaysOnlyNewSongs() {
        show(on = false, count = 724)
        noteIs("Only new songs are worked on. You can change this later in the settings.")
        compose.onAllNodesWithText("many nights", substring = true).assertCountEquals(0)
    }

    @Test
    fun theSwitchIsLabelledAsInTheSettingsAndTellsItsNewValue() {
        show(on = true)
        compose.onNode(hasText("Also work on existing songs")).performScrollTo().assertIsOn()
        compose.onNode(hasText("Also work on existing songs")).performClick()
        assertEquals(listOf(false), toggled)
    }

    @Test
    fun anOffSwitchShowsOff() {
        show(on = false)
        compose.onNode(hasText("Also work on existing songs")).performScrollTo().assertIsOff()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun germanSaysTheSameInGerman() {
        show(count = 724)
        noteIs(
            "Die 724 Songs, die schon auf dem Handy sind, werden auch bearbeitet. Das dauert viele Nächte.",
        )
        compose.onNode(hasText("Auch vorhandene Songs bearbeiten")).performScrollTo().assertIsOn()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun germanFewOneUnknownAndOff() {
        show(count = 1)
        noteIs("Der eine Song, der schon auf dem Handy ist, wird auch bearbeitet.")
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun germanFewNamesTheNumberWithoutATimeClaim() {
        show(count = 42)
        noteIs("Die 42 Songs, die schon auf dem Handy sind, werden auch bearbeitet.")
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun germanUnknownAndOff() {
        show(count = null)
        noteIs(
            "Die Songs, die schon auf dem Handy sind, werden auch bearbeitet. Das dauert viele Nächte.",
        )
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun germanOff() {
        show(on = false)
        noteIs(
            "Nur neue Songs werden bearbeitet. Das kannst du später in den Einstellungen ändern.",
        )
    }
}
