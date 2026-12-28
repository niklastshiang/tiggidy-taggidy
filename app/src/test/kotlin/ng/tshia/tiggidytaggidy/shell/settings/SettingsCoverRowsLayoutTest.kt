package ng.tshia.tiggidytaggidy.shell.settings

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import ng.tshia.tiggidytaggidy.R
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The two cover rows, the legend and the disabled quality buttons with their note, at the Pixel 6's
 * width (412 dp), in English and German, at font scale 1.0 and 2.0: every text lays out whole and
 * inside the screen. Native graphics, because the default mode measures text without real glyph
 * widths (CLAUDE.md, lesson of 2026-12-03). The pictures go to `app/build/pictures/app-shell-123/`
 * for the eye.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class SettingsCoverRowsLayoutTest {
    @get:Rule val compose = createComposeRule()

    private fun text(@StringRes id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun show(scale: Float) {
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
                coverFill = true,
                coverImprove = false,
            )
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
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
        compose.onNodeWithText(text, useUnmergedTree = true).performScrollTo()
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

    private fun check(language: String, scale: Float) {
        run {
            show(scale)
            for (id in
                listOf(
                    R.string.settings_cover_fill,
                    R.string.settings_cover_fill_sub,
                    R.string.settings_cover_improve,
                    R.string.settings_cover_improve_sub,
                    R.string.settings_bar_legend,
                    R.string.settings_cover_quality_note,
                    R.string.settings_cover_shrink,
                    R.string.settings_cover_shrink_sub,
                    R.string.settings_cover_limit_title,
                    R.string.settings_cover_limit_1200,
                    R.string.settings_cover_limit_1500,
                    R.string.settings_cover_limit_2000,
                )) {
                assertWhole(text(id))
            }
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            val dir = File("build/pictures/app-shell-123").apply { mkdirs() }
            File(dir, "$language-cover-rows-scale${scale.toInt()}.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test fun inEnglishAtFontScale1() = check("en", 1f)

    @Test fun inEnglishAtFontScale2() = check("en", 2f)

    @Test
    @Config(qualifiers = "de-w412dp-h3200dp-xhdpi")
    fun inGermanAtFontScale1() = check("de", 1f)

    @Test
    @Config(qualifiers = "de-w412dp-h3200dp-xhdpi")
    fun inGermanAtFontScale2() = check("de", 2f)
}
