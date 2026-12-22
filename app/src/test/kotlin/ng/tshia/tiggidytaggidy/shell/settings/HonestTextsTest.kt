package ng.tshia.tiggidytaggidy.shell.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.SetupStepScreen
import ng.tshia.tiggidytaggidy.shell.setup.stepState
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The honest texts of SPEC-says-what-it-does Part C (app-shell-120): the strings name what "Just do
 * it" changes in an item that is not empty, the legend says what bold means, and the notes name the
 * undo control by its own string. The strings are read from the resources, not copied.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class HonestTextsTest {
    @get:Rule val compose = createComposeRule()

    private fun text(@StringRes id: Int, vararg args: Any) =
        RuntimeEnvironment.getApplication().getString(id, *args)

    private fun named(language: String, owner: Int, vararg words: String) {
        RuntimeEnvironment.setQualifiers("$language-w412dp-h3200dp-xhdpi")
        val line = text(owner)
        for (word in words) {
            assertTrue("$language: \"$line\" must name \"$word\"", line.contains(word))
        }
    }

    @Test
    fun everyChangeOfTheTableIsNamed() {
        for (language in listOf("en", "de")) {
            // C1: the title loses what only says what kind of upload it is, and the artist at the
            // front.
            named(language, R.string.settings_sub_title, "Official Video", "[HD]")
            // C2: the artist loses a trailing " - Topic".
            named(language, R.string.settings_sub_artist, "Topic")
            // C3: a broad genre is replaced as a whole.
            named(language, R.string.settings_sub_subgenre, "Electronic")
            // C7: a range of the BPM counts as empty.
            named(language, R.string.settings_sub_bpm, "120–130")
            // The mode's texts name what it improves: titles, artists, genres and covers.
            val words =
                if (language == "en") arrayOf("titles", "artists", "genres", "covers")
                else arrayOf("Titel", "Interpreten", "Genres", "Cover")
            named(language, R.string.setup_mode_auto_text, *words)
            named(language, R.string.settings_mode_auto_sub, *words)
        }
    }

    @Test
    fun theSubLinesOfTitleAndArtistAreTheirOwn() {
        assertEquals(R.string.settings_sub_title, BarItem.TITLE.subLine)
        assertEquals(R.string.settings_sub_artist, BarItem.ARTIST.subLine)
        assertEquals(R.string.settings_sub_fills, BarItem.ALBUM.subLine)
        assertEquals(R.string.settings_sub_fills, BarItem.TRACK_NUMBER.subLine)
    }

    private var mode by mutableStateOf(WriteMode.AUTOMATIC)

    private fun showNote() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SetupStepScreen(
                    stepState(SetupStep.WRITE_MODE),
                    onFix = {},
                    onAdvance = {},
                    selectedMode = mode,
                    onSelectMode = {},
                    onConfirmMode = {},
                )
            }
        }
    }

    @Test
    fun modeNoteNamesTheRealControl() {
        showNote()
        for (chosen in listOf(WriteMode.AUTOMATIC, WriteMode.MANUAL)) {
            mode = chosen
            val note =
                if (chosen == WriteMode.AUTOMATIC) R.string.setup_mode_note_auto
                else R.string.setup_mode_note_manual
            val control = text(R.string.song_undo_action)
            val shown = text(note, control)
            assertTrue("the note must contain the control's name", shown.contains(control))
            compose.onNodeWithText(shown).assertExists()
        }
    }

    @Test
    fun theLegendStandsUnderTheBarsHintAndIsTrueForTheBoldItems() {
        val state =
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
                modelBytes = 0L,
                modelsOnDisk = false,
                requirements = emptyList(),
            )
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SettingsScreen(
                    state,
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
                    onDeleteUndo = {},
                    onLicences = {},
                    onCleanUp = {},
                )
            }
        }
        compose.onNodeWithText(text(R.string.settings_bar_legend)).performScrollTo().assertExists()
        for (item in BarItem.entries) {
            val line = if (item == BarItem.COVER) text(item.subLine, 600) else text(item.subLine)
            val nodes =
                compose.onAllNodesWithText(line, useUnmergedTree = true).fetchSemanticsNodes()
            assertTrue("a sub-line for $item", nodes.isNotEmpty())
            for (node in nodes) {
                val layout = mutableListOf<TextLayoutResult>()
                val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!(layout)
                val bold = layout.single().layoutInput.style.fontWeight == FontWeight(650)
                assertEquals("$item drawn bold only when isFilled", item.isFilled, bold)
            }
        }
    }
}
