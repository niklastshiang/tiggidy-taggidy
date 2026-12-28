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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllNumbers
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
 * The choice of the mode in the settings' section "Work", German (drawing
 * `release7/settings-mode.html`; app-shell-76).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w412dp-h3200dp-xhdpi")
class SettingsModeGermanTest {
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
    fun theWorkSectionSpeaksGermanWithTwoRadios() {
        show(WriteMode.MANUAL)
        compose
            .onNodeWithText(
                "Soll die App einfach machen oder vorher fragen? Deine Musikdateien ändert sie nur so, wie du es hier einstellst.",
            )
            .performScrollTo()
            .assertExists()
        compose
            .onNodeWithContentDescription("Wie die App arbeitet")
            .assert(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup),
            )
        compose.onNode(radio and hasText("Vorher fragen")).performScrollTo().assertIsSelected()
        compose.onNode(radio and hasText("Einfach machen")).assertIsNotSelected()
        compose
            .onNodeWithText("Alles vorbereiten, nichts schreiben, bis du zustimmst")
            .assertExists()
        compose
            .onNodeWithText(
                "Füllt Lücken und verbessert Titel, Interpreten, Genres und Cover ohne Frage; andere Änderungen werden nur vorgeschlagen",
            )
            .assertExists()
        compose.onNode(radio and hasText("Einfach machen")).performClick()
        assertEquals(listOf(WriteMode.AUTOMATIC), chosen)
    }

    @Test
    fun theQuestionIsDrawnInGermanWithPluralAndSingular() {
        show(WriteMode.MANUAL, ModeSwitch(question = AcceptAllNumbers(9, 2)))
        compose.onNodeWithText("Wieder einfach machen?").assertExists()
        compose
            .onNodeWithText(
                "Die App schreibt dann in 9 Songs, was sie vorbereitet hat: Lücken füllen und Fehler ausbessern. Was etwas Vorhandenes ändern würde, bleibt ein Vorschlag, und was du abgelehnt hast, bleibt abgelehnt.",
            )
            .assertExists()
        compose
            .onNodeWithText(
                "Mit „Letzten Lauf rückgängig machen“ machst du alles auf einmal rückgängig.",
                substring = true,
            )
            .assertExists()
        compose.onNodeWithText("Abbrechen").performClick()
        compose.onNodeWithText("Umstellen").performClick()
        assertEquals(1, cancels)
        assertEquals(1, confirms)
        current = ModeSwitch(question = AcceptAllNumbers(1, 0))
        compose.waitForIdle()
        compose
            .onNodeWithText(
                "Die App schreibt dann in 1 Song, was sie vorbereitet hat",
                substring = true,
            )
            .assertExists()
    }

    @Test
    fun theNotesAreTrueSentencesInGerman() {
        val notes =
            listOf(
                ModeNote(ModeNoteKind.MANUAL) to
                    "Ab jetzt schreibt die App nichts mehr von selbst. Ein Song, den sie in diesem Augenblick schreibt, wird noch fertig.",
                ModeNote(ModeNoteKind.MANUAL_RUN_GOES_ON) to
                    "Ab jetzt schreibt die App nichts mehr von selbst. Ein Song, den sie in diesem Augenblick schreibt, wird noch fertig, und der Lauf von „Alle übernehmen“ geht weiter, bis er zu Ende ist oder du ihn in der Liste abbrichst.",
                ModeNote(ModeNoteKind.STARTED, 9) to
                    "Die App schreibt jetzt in 9 Songs. Die Liste zeigt, wie weit sie ist.",
                ModeNote(ModeNoteKind.STARTED, 1) to
                    "Die App schreibt jetzt in 1 Song. Die Liste zeigt, wie weit sie ist.",
                ModeNote(ModeNoteKind.RUN_AT_WORK) to
                    "Ein Lauf von „Alle übernehmen“ ist gerade am Werk. Die App bleibt bei „Vorher fragen“; stelle noch einmal um, wenn der Lauf zu Ende ist.",
                ModeNote(ModeNoteKind.COULD_NOT_ASK) to
                    "Die App konnte nicht zählen, was wartet, und bleibt deshalb bei „Vorher fragen“.",
                ModeNote(ModeNoteKind.COULD_NOT_START) to
                    "Die App konnte das Schreiben nicht starten und bleibt deshalb bei „Vorher fragen“. Es wurde nichts geschrieben.",
            )
        show(WriteMode.MANUAL)
        for ((note, text) in notes) {
            current = ModeSwitch(note = note)
            compose.waitForIdle()
            compose.onNodeWithText(text).performScrollTo().assertExists()
        }
    }

    @Test
    fun atFontScale2TheGermanQuestionCanBeReached() {
        show(WriteMode.MANUAL, ModeSwitch(question = AcceptAllNumbers(9, 2)), fontScale = 2f)
        compose.onNodeWithText("Wieder einfach machen?").assertIsDisplayed()
        compose.onNodeWithText("Umstellen").assertIsDisplayed()
        compose.onNodeWithText("Abbrechen").assertIsDisplayed()
    }
}
