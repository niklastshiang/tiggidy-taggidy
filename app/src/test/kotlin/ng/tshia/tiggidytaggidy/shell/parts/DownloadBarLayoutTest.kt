package ng.tshia.tiggidytaggidy.shell.parts

import android.text.format.Formatter
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.SetupStepScreen
import ng.tshia.tiggidytaggidy.shell.setup.stepState
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The download bar as it is drawn, at the Pixel 6's width. Native graphics, because the default
 * mode draws nothing and measures text without real glyph widths.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class DownloadBarLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun aQuarterOfTheBytesFillsAQuarterOfTheLine() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) { DownloadBar(100L, 400L, Modifier.width(400.dp)) }
        }
        val drawn = compose.onNodeWithTag(DOWNLOAD_BAR).captureToImage().toPixelMap()
        val line = (0 until drawn.width).map { drawn[it, drawn.height / 2] }
        val filled = line[drawn.width / 10]
        val open = line[drawn.width * 9 / 10]
        assertFalse("both parts look the same", filled == open)
        assertFalse("nothing is drawn", filled == Color.Transparent || filled == Color.White)
        // Material ends the open part with a dot in the colour of the filled one.
        val end =
            (drawn.width / 10 until drawn.width).first { line[it] != filled }.toFloat() /
                drawn.width
        assertEquals(0.25f, end, 0.02f)
    }

    private fun theStepIsWhole(text: String) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SetupStepScreen(
                    stepState(
                        SetupStep.MODELS,
                        fix = Fix.DownloadModels(441_000_000L, true, true, onDisk = 240_000_000L),
                    ),
                    onFix = {},
                    onAdvance = {},
                )
            }
        }
        val size = { bytes: Long ->
            Formatter.formatShortFileSize(RuntimeEnvironment.getApplication(), bytes)
        }
        val node = compose.onNodeWithText(text.format(size(240_000_000L), size(441_000_000L)))
        val results = mutableListOf<TextLayoutResult>()
        val _ =
            node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        assertEquals("the text is on one line", 1, results.single().lineCount)
        val line = node.getBoundsInRoot()
        val bar = compose.onNodeWithTag(DOWNLOAD_BAR).getBoundsInRoot()
        val skip = compose.onNodeWithText(skipText).getBoundsInRoot()
        assertTrue("the bar $bar is under the text $line", bar.top >= line.bottom)
        assertTrue("the bar $bar is above the buttons $skip", bar.bottom <= skip.top)
    }

    private val skipText
        get() = RuntimeEnvironment.getApplication().getString(R.string.setup_skip)

    @Test fun theEnglishStepIsWhole() = theStepIsWhole("Downloading: %s of %s")

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun theGermanStepIsWhole() = theStepIsWhole("Wird heruntergeladen: %s von %s")
}
