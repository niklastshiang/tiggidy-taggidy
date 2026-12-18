package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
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
 * The settings' news section in German, on a small screen (320 dp wide) at font scale 2.0: every
 * text lays out whole (none is ellipsised) and inside the width. Native graphics, because the
 * default mode measures text without real glyph widths (lesson, 2026-12-03).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w320dp-h3200dp-xhdpi")
class SettingsNewsLayoutTest {
    @get:Rule val compose = createComposeRule()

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
            )
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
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
    }

    private fun assertWhole(text: String) {
        val node =
            compose.onNodeWithText(text, useUnmergedTree = true).also { it.performScrollTo() }
        val results = mutableListOf<TextLayoutResult>()
        val _ =
            node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        val layout = results.single()
        assertFalse("\"$text\" is ellipsised", layout.isLineEllipsized(layout.lineCount - 1))
        assertFalse("\"$text\" is cut", layout.didOverflowHeight)
        assertEquals("all of the text is laid out", text.length, layout.layoutInput.text.length)
        val bounds = node.getBoundsInRoot()
        assertTrue("\"$text\" starts left of the screen: $bounds", bounds.left >= 0.dp)
        assertTrue("\"$text\" ends right of the screen: $bounds", bounds.right <= 320.dp)
    }

    @Test
    fun theNewsSectionIsWholeAndInsideTheScreenAtFontScale2() {
        show()
        assertWhole("Neuigkeiten")
        assertWhole("Neuigkeiten nach einem Update")
        assertWhole("Ein Fenster sagt beim ersten Öffnen, was in einer Version neu ist")
        assertWhole("Was ist neu")
        assertWhole("Zeigt die Neuigkeiten dieser Version noch einmal")
    }
}
