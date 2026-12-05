package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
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
 * The three cover-quality buttons, in one row, at the Pixel 6's width (412 dp): every name and size
 * shows whole. Native graphics, because the default mode measures text without real glyph widths.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class SettingsCoverButtonsTest {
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

    /** One row; one line, nothing cut, for every name and every size. */
    private fun assertUncut(names: List<String>) {
        show()
        val tops = names.map {
            compose.onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y
        }
        assertEquals("$names are in one row", 1, tops.distinct().size)
        val sizes = CoverQuality.entries.map { "${it.minPx} × ${it.minPx}" }
        for (text in names + sizes) {
            val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            val results = mutableListOf<TextLayoutResult>()
            val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!(results)
            val layout = results.single()
            assertEquals("$text lines", 1, layout.lineCount)
            assertFalse("$text is ellipsised", layout.isLineEllipsized(0))
            assertTrue(
                "$text needs ${layout.multiParagraph.maxIntrinsicWidth} px of ${layout.multiParagraph.width}",
                layout.multiParagraph.maxIntrinsicWidth <= layout.multiParagraph.width,
            )
        }
    }

    @Test
    fun englishNamesAndSizesShowUncutInOneRow() {
        assertUncut(listOf("Okay", "Quite nice", "Huge"))
    }

    @Test
    @Config(qualifiers = "de-w412dp-h3200dp-xhdpi")
    fun germanNamesAndSizesShowUncutInOneRow() {
        assertUncut(listOf("Schon okay", "Ganz nett", "Riesig"))
    }
}
