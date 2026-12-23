package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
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
 * The genre-and-mood section and its consent in German, the language of the longest texts, at the
 * Pixel 6's width (412 dp): every text lays out whole and inside the screen. Native graphics,
 * because the default mode measures text without real glyph widths.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h3200dp-xhdpi")
class SettingsGenreMoodLayoutTest {
    @get:Rule val compose = createComposeRule()

    private val section =
        ModelSection(
            rows =
                listOf(
                    ModelRow(ModelGroup.MOOD, 20_767_040L, ModelCondition.Missing),
                    ModelRow(ModelGroup.GENRE, 92_155_617L, ModelCondition.Failed("hash mismatch")),
                ),
            bytes = 112_922_657L,
            onDisk = true,
        )

    private fun show() {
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
                genreMood = section,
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
                )
            }
        }
    }

    private fun assertWhole(text: String) {
        val node = compose.onNodeWithText(text, useUnmergedTree = true)
        val results = mutableListOf<TextLayoutResult>()
        val _ =
            node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        val layout = results.single()
        assertFalse("\"$text\" is ellipsised", layout.isLineEllipsized(layout.lineCount - 1))
        assertEquals("all of the text is laid out", text.length, layout.layoutInput.text.length)
        val bounds = node.getBoundsInRoot()
        assertTrue("\"$text\" starts left of the screen: $bounds", bounds.left >= 0.dp)
        assertTrue("\"$text\" ends right of the screen: $bounds", bounds.right <= 412.dp)
    }

    @Test
    fun theSectionsTextsAreWholeAndInsideTheScreen() {
        show()
        compose.onNodeWithText("Stimmung (EffNet und Stimmungsmodell)").performScrollTo()
        assertWhole("Stimmung (EffNet und Stimmungsmodell)")
        assertWhole(
            "Frei für nicht-kommerzielle Nutzung: CC BY-NC-ND 4.0 und CC BY-NC-SA 4.0, " +
                "Music Technology Group, Barcelona.",
        )
        compose
            .onNodeWithText(
                "Von MusicBrainz, sonst am Ladegerät gehört. Ein grobes Genre wie „Electronic“ wird ersetzt.",
            )
            .performScrollTo()
        assertWhole(
            "Von MusicBrainz, sonst am Ladegerät gehört. Ein grobes Genre wie „Electronic“ wird ersetzt.",
        )
        val licence =
            compose.onNodeWithText("Frei für nicht-kommerzielle Nutzung", substring = true)
        val delete = compose.onNodeWithText("Modelle löschen")
        assertTrue(licence.getBoundsInRoot().bottom <= delete.getBoundsInRoot().top)
    }

    @Test
    fun theConsentsTextsAreWholeAndInsideTheDialog() {
        show()
        compose.onAllNodesWithText("Herunterladen")[0].performScrollTo().performClick()
        assertWhole("Modelle für Genre und Stimmung herunterladen?")
        assertWhole("Music Technology Group, Universitat Pompeu Fabra")
        assertWhole("CC BY-NC-ND 4.0, CC BY-NC-SA 4.0 · nicht kommerziell")
        assertWhole(
            "Nur in einem Netz ohne Datenlimit (meist WLAN). " +
                "Du kannst die Modelle jederzeit löschen.",
        )
    }
}
