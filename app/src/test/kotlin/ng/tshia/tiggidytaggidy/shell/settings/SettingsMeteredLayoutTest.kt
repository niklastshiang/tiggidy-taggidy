package ng.tshia.tiggidytaggidy.shell.settings

import android.graphics.Bitmap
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
 * The work section with its two switches for mobile data in native graphics (real text widths), in
 * English and German, at font scale 1.0 and 2.0, with both off and on: every text lays out whole
 * inside the screen (lesson, 2026-12-03). The pictures go to `app/build/pictures/app-shell-84b/`.
 */
abstract class SettingsMeteredLayoutBase(private val lang: String) {
    @get:Rule val compose = createComposeRule()

    private val texts =
        if (lang == "de") {
            listOf(
                "„Jetzt bearbeiten“ darf mobile Daten nutzen",
                "Aus: Das Suchen wartet auf ein Netz ohne Datenlimit.",
                "An: Das Suchen darf dabei ein Netz mit Datenlimit nutzen.",
                "Automatisches Suchen darf mobile Daten nutzen",
                "Aus: Startet die App von selbst, sucht sie nur in einem Netz ohne Datenlimit.",
                "An: Songtexte, Tags und Cover werden auch über mobile Daten gesucht.",
            )
        } else {
            listOf(
                "“Work on songs now” may use mobile data",
                "Off: Lookups wait for a network without a data limit.",
                "On: The lookups of that run may use a network with a data limit.",
                "Automatic lookups may use mobile data",
                "Off: Runs the app starts itself look up only on a network without a data limit.",
                "On: Lyrics, tags and covers are looked up on mobile data too.",
            )
        }

    private fun state(on: Boolean) =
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
            manualMetered = on,
            lookupsMetered = on,
        )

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
        assertTrue("\"$text\" ends right of the screen: $bounds", bounds.right <= 412.dp)
    }

    private fun check(scale: Float, on: Boolean) {
        RuntimeEnvironment.setFontScale(scale)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                TiggidyTheme(darkTheme = false) {
                    SettingsScreen(
                        state(on),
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
        assertWhole(texts[0])
        assertWhole(texts[if (on) 2 else 1])
        compose.onNodeWithText(texts[if (on) 1 else 2]).assertDoesNotExistCompat()
        assertWhole(texts[3])
        assertWhole(texts[if (on) 5 else 4])
        compose.onNodeWithText(texts[if (on) 4 else 5]).assertDoesNotExistCompat()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/pictures/app-shell-84b").apply { mkdirs() }
        File(dir, "$lang-${if (on) "on" else "off"}-scale${scale.toInt()}.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertDoesNotExistCompat() =
        assertFalse(
            "the other position's sub-line is shown",
            runCatching { fetchSemanticsNode() }.isSuccess,
        )

    @Test fun offAtFontScaleOne() = check(1f, on = false)

    @Test fun offAtFontScaleTwo() = check(2f, on = false)

    @Test fun onAtFontScaleOne() = check(1f, on = true)

    @Test fun onAtFontScaleTwo() = check(2f, on = true)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h3200dp-xxhdpi")
class SettingsMeteredLayoutEnglishTest : SettingsMeteredLayoutBase("en")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h3200dp-xxhdpi")
class SettingsMeteredLayoutGermanTest : SettingsMeteredLayoutBase("de")
