package ng.tshia.tiggidytaggidy.shell.settings

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import java.io.File
import ng.tshia.tiggidytaggidy.shell.assertNothingCut
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * What the settings' search shows, whole at font scale 1 and 2 in both languages, with real glyph
 * widths. The pictures go to `app/build/pictures/settings-search/` for the eye.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class SettingsSearchLayoutTest {
    @get:Rule val compose = createComposeRule()

    private fun check(language: String, scale: Float, vararg typed: String) {
        val search = SettingsSearch().apply { field.open() }
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                TiggidyTheme(darkTheme = false) {
                    SettingsTiles(everySetting(), {}, details = doing(), search = search)
                }
            }
        }
        for (words in typed) {
            compose.onNode(hasSetTextAction()).performTextReplacement(words)
            compose.waitForIdle()
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            val dir = File("build/pictures/settings-search").apply { mkdirs() }
            File(dir, "$language-$words-${scale.toInt()}.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            compose.assertNothingCut()
        }
    }

    @Test fun inEnglishAtFontScale1() = check("en", 1f, "cover", "work", "recorder")

    @Test fun inEnglishAtFontScale2() = check("en", 2f, "cover", "work", "recorder")

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun inGermanAtFontScale1() = check("de", 1f, "cover", "arbeit", "blockflöte")

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun inGermanAtFontScale2() = check("de", 2f, "cover", "arbeit", "blockflöte")
}
