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
 * What the settings' search shows, whole at font scale 1 and 2 in every language, with real glyph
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

    @Test
    @Config(qualifiers = "es-w412dp-h2400dp-xhdpi")
    fun inSpanishAtFontScale1() = check("es", 1f, "portada", "trabajo", "flauta")

    @Test
    @Config(qualifiers = "es-w412dp-h2400dp-xhdpi")
    fun inSpanishAtFontScale2() = check("es", 2f, "portada", "trabajo", "flauta")

    @Test
    @Config(qualifiers = "fr-w412dp-h2400dp-xhdpi")
    fun inFrenchAtFontScale1() = check("fr", 1f, "pochette", "travail", "flûte")

    @Test
    @Config(qualifiers = "fr-w412dp-h2400dp-xhdpi")
    fun inFrenchAtFontScale2() = check("fr", 2f, "pochette", "travail", "flûte")

    @Test
    @Config(qualifiers = "it-w412dp-h2400dp-xhdpi")
    fun inItalianAtFontScale1() = check("it", 1f, "copertina", "lavoro", "flauto")

    @Test
    @Config(qualifiers = "it-w412dp-h2400dp-xhdpi")
    fun inItalianAtFontScale2() = check("it", 2f, "copertina", "lavoro", "flauto")

    @Test
    @Config(qualifiers = "nl-w412dp-h2400dp-xhdpi")
    fun inDutchAtFontScale1() = check("nl", 1f, "hoes", "werk", "blokfluit")

    @Test
    @Config(qualifiers = "nl-w412dp-h2400dp-xhdpi")
    fun inDutchAtFontScale2() = check("nl", 2f, "hoes", "werk", "blokfluit")

    @Test
    @Config(qualifiers = "pl-w412dp-h2400dp-xhdpi")
    fun inPolishAtFontScale1() = check("pl", 1f, "okładka", "praca", "flet")

    @Test
    @Config(qualifiers = "pl-w412dp-h2400dp-xhdpi")
    fun inPolishAtFontScale2() = check("pl", 2f, "okładka", "praca", "flet")

    @Test
    @Config(qualifiers = "pt-w412dp-h2400dp-xhdpi")
    fun inPortugueseAtFontScale1() = check("pt", 1f, "capa", "trabalho", "flauta")

    @Test
    @Config(qualifiers = "pt-w412dp-h2400dp-xhdpi")
    fun inPortugueseAtFontScale2() = check("pt", 2f, "capa", "trabalho", "flauta")

    @Test
    @Config(qualifiers = "ro-w412dp-h2400dp-xhdpi")
    fun inRomanianAtFontScale1() = check("ro", 1f, "copertă", "lucru", "flaut")

    @Test
    @Config(qualifiers = "ro-w412dp-h2400dp-xhdpi")
    fun inRomanianAtFontScale2() = check("ro", 2f, "copertă", "lucru", "flaut")

    @Test
    @Config(qualifiers = "tr-w412dp-h2400dp-xhdpi")
    fun inTurkishAtFontScale1() = check("tr", 1f, "kapak", "çalışma", "flüt")

    @Test
    @Config(qualifiers = "tr-w412dp-h2400dp-xhdpi")
    fun inTurkishAtFontScale2() = check("tr", 2f, "kapak", "çalışma", "flüt")

    @Test
    @Config(qualifiers = "uk-w412dp-h2400dp-xhdpi")
    fun inUkrainianAtFontScale1() = check("uk", 1f, "обкладинка", "робота", "сопілка")

    @Test
    @Config(qualifiers = "uk-w412dp-h2400dp-xhdpi")
    fun inUkrainianAtFontScale2() = check("uk", 2f, "обкладинка", "робота", "сопілка")
}
