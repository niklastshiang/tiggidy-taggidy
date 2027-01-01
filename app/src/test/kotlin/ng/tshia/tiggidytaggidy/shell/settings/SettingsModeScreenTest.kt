package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllNumbers
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.assertWeight
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The choice of the mode in the settings' section "Work", English (drawing
 * `release7/settings-mode.html`; app-shell-76).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class SettingsModeScreenTest {
    @get:Rule val compose = createComposeRule()

    private val chosen = mutableListOf<WriteMode>()
    private var confirms = 0
    private var cancels = 0
    private var current by mutableStateOf(ModeSwitch())
    private val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

    private fun state(mode: WriteMode) =
        SettingsState(
            bar = BarItem.entries.map { BarSwitch(it, true) },
            grouping = Grouping.WEEK,
            coverQuality = CoverQuality.NICE,
            colours = ColourSource.ORIGINAL,
            colourBlock = ColourBlocks.VIOLET,
            workOnExisting = true,
            checkLyrics = false,
            interval = CheckInterval.HOUR_1,
            models = emptyList(),
            modelsConsented = true,
            modelBytes = 441_000_000L,
            modelsOnDisk = false,
            requirements = emptyList(),
            writeMode = mode,
        )

    private fun show(
        mode: WriteMode,
        switch: ModeSwitch = ModeSwitch(),
        fontScale: Float = 1f,
        dark: Boolean = false,
    ) {
        current = switch
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TiggidyTheme(darkTheme = dark) {
                    SettingsScreen(
                        state(mode),
                        onBack = {},
                        onBar = { _, _ -> },
                        onGrouping = {},
                        onCoverQuality = {},
                        onColours = {},
                        onColourBlock = {},
                        onWorkOnExisting = {},
                        onCheckLyrics = {},
                        onInterval = {},
                        onDownload = {},
                        onDeleteModels = {},
                        onFix = {},
                        modeSwitch = current,
                        onWriteMode = { chosen += it },
                        onConfirmModeSwitch = { confirms++ },
                        onCancelModeSwitch = { cancels++ },
                    )
                }
            }
        }
    }

    @Test
    fun theWorkSectionHasTheSentenceAndTwoRadiosWithTheSetModeSelected() {
        show(WriteMode.MANUAL)
        compose
            .onNodeWithText(
                "Shall the app just do it, or ask first? It changes your music files only as you choose here.",
            )
            .performScrollTo()
            .assertExists()
        compose
            .onNodeWithContentDescription("How the app works")
            .assert(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup),
            )
        compose.onAllNodes(isSelectable()).assertCountEquals(2)
        compose.onNode(radio and hasText("Ask first")).performScrollTo().assertIsSelected()
        compose.onNode(radio and hasText("Just do it")).assertIsNotSelected()
        compose
            .onNodeWithText("Prepares everything and writes nothing until you agree")
            .assertExists()
        compose
            .onNodeWithText(
                "Fills gaps and improves titles, artists, genres and covers without a question; other changes are only suggested",
            )
            .assertExists()
    }

    @Test
    fun theAutomaticModeIsShownSelectedWhenItIsSet() {
        show(WriteMode.AUTOMATIC)
        compose.onNode(radio and hasText("Just do it")).performScrollTo().assertIsSelected()
        compose.onNode(radio and hasText("Ask first")).assertIsNotSelected()
    }

    @Test
    fun eachRadioIsAtLeast48DpHighAndWideAndATapTellsTheMode() {
        show(WriteMode.AUTOMATIC)
        for (name in listOf("Just do it", "Ask first")) {
            compose
                .onNode(radio and hasText(name))
                .performScrollTo()
                .assertHeightIsAtLeast(48.dp)
                .assertWidthIsAtLeast(48.dp)
        }
        compose.onNode(radio and hasText("Ask first")).performClick()
        assertEquals(listOf(WriteMode.MANUAL), chosen)
    }

    @Test
    fun theQuestionNamesTheSongsAndHasCancelAndSwitch() {
        show(WriteMode.MANUAL, ModeSwitch(question = AcceptAllNumbers(9, 2)))
        compose.onNodeWithText("Back to “Just do it”?").assertExists()
        compose
            .onNodeWithText(
                "The app then writes into 9 songs what it has prepared: it fills gaps and repairs mistakes. What would change something that is already there stays a suggestion, and what you declined stays declined.",
            )
            .assertExists()
        compose.onNodeWithText("“Undo the last run” undoes everything at once.").assertExists()
        compose.onNodeWithText("Switch").assertWeight(ButtonWeight.PREFERRED)
        compose.onNodeWithText("Cancel").assertWeight(ButtonWeight.QUIET)
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Switch").performClick()
        assertEquals(1, cancels)
        assertEquals(1, confirms)
        assertEquals(emptyList<WriteMode>(), chosen)
    }

    @Test
    fun theQuestionSaysOneSongInTheSingular() {
        show(WriteMode.MANUAL, ModeSwitch(question = AcceptAllNumbers(1, 0)))
        compose
            .onNodeWithText(
                "The app then writes into 1 song what it has prepared",
                substring = true,
            )
            .assertExists()
    }

    @Test
    fun theNotesAreTrueSentences() {
        val notes =
            listOf(
                ModeNote(ModeNoteKind.MANUAL) to
                    "From now on the app writes nothing by itself. A song it is writing at this very moment is still finished.",
                ModeNote(ModeNoteKind.MANUAL_RUN_GOES_ON) to
                    "From now on the app writes nothing by itself. A song it is writing at this very moment is still finished, and the run of “Accept all” goes on until it ends or you cancel it in the list.",
                ModeNote(ModeNoteKind.STARTED, 9) to
                    "The app is writing into 9 songs now. The list shows how far it is.",
                ModeNote(ModeNoteKind.STARTED, 1) to
                    "The app is writing into 1 song now. The list shows how far it is.",
                ModeNote(ModeNoteKind.RUN_AT_WORK) to
                    "A run of “Accept all” is at work. The app stays on “Ask first”; switch again when the run is over.",
                ModeNote(ModeNoteKind.COULD_NOT_ASK) to
                    "The app could not count what waits, so it stays on “Ask first”.",
                ModeNote(ModeNoteKind.COULD_NOT_START) to
                    "The app could not start writing, so it stays on “Ask first”. Nothing was written.",
            )
        show(WriteMode.MANUAL)
        for ((note, text) in notes) {
            current = ModeSwitch(note = note)
            compose.waitForIdle()
            compose.onNodeWithText(text).performScrollTo().assertExists()
        }
    }

    @Test
    fun atFontScale2TheSectionAndTheQuestionCanBeReached() {
        show(WriteMode.MANUAL, ModeSwitch(question = AcceptAllNumbers(9, 2)), fontScale = 2f)
        compose.onNodeWithText("Back to “Just do it”?").assertIsDisplayed()
        compose.onNodeWithText("Switch").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertIsDisplayed()
    }

    @Test
    fun theDarkThemeDrawsTheSameChoice() {
        show(WriteMode.AUTOMATIC, dark = true)
        compose.onNode(radio and hasText("Just do it")).performScrollTo().assertIsSelected()
    }
}
