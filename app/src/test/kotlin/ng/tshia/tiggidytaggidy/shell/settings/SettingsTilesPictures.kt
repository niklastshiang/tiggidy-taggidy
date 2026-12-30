package ng.tshia.tiggidytaggidy.shell.settings

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import java.io.File
import ng.tshia.tiggidytaggidy.identify.KeyStanding
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.BarCounts
import ng.tshia.tiggidytaggidy.shell.assertNothingCut
import ng.tshia.tiggidytaggidy.shell.status.StatusDetails
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Draws the tiles and every page of the settings in native graphics, light and dark, at font scale
 * 1.0 and 2.0, into `app/build/pictures/app-shell-152/` for the eye (drawing:
 * `docs/drawings/release9/settings-tiles.html`). Asserted: no text of a tile is cut, and a page's
 * picture is drawn and changes with the setting it shows.
 */
abstract class SettingsTilesPictures(private val lang: String) {
    @get:Rule val compose = createComposeRule()

    private class Look(
        val dark: Boolean,
        val scale: Float,
        val content: @Composable () -> Unit,
    )

    private var look by mutableStateOf<Look?>(null)
    private var set = false

    private fun draw(dark: Boolean, scale: Float, content: @Composable () -> Unit) {
        look = Look(dark, scale, content)
        if (!set) {
            set = true
            compose.setContent {
                val now = look ?: return@setContent
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, now.scale),
                ) {
                    TiggidyTheme(darkTheme = now.dark) {
                        Surface(
                            Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.background,
                        ) {
                            now.content()
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun save(name: String) {
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/pictures/app-shell-152").apply { mkdirs() }
        File(dir, "$lang-$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun theTilesHaveNoCutText() {
        val tiles: @Composable () -> Unit = {
            SettingsTiles(everySetting(), onOpen = {}, details = doing(), counts = BarCounts(2, 12))
        }
        for ((name, dark, scale) in
            listOf(
                Triple("tiles-light", false, 1f),
                Triple("tiles-dark", true, 1f),
                Triple("tiles-scale2", false, 2f),
            )) {
            draw(dark, scale, tiles)
            compose.assertNothingCut()
            save(name)
        }
    }

    @Test
    fun theButtonsOfThePagesAreNotCutWithLargeLetters() {
        for (place in listOf(SettingsPlace.COVER, SettingsPlace.LOOK, SettingsPlace.WORK)) {
            draw(dark = false, scale = 2f) {
                SettingsPage(place, everySetting(), PageActions(), {}, details = doing())
            }
            compose.assertNothingCut()
            save("page-${place.name.lowercase()}-scale2")
        }
    }

    private fun picture(
        place: SettingsPlace,
        state: SettingsState,
        details: StatusDetails?,
    ): Bitmap {
        draw(dark = false, scale = 1f) {
            SettingsPage(place, state, PageActions(), {}, details = details)
        }
        return compose.onNodeWithTag(PAGE_PICTURE_TAG).captureToImage().asAndroidBitmap()
    }

    /** The same place with another setting: its picture has to look different. */
    private fun changed(place: SettingsPlace): Pair<SettingsState, StatusDetails> {
        val state = everySetting()
        return when (place) {
            SettingsPlace.BAR -> state.copy(bar = state.bar.map { it.copy(on = false) })
            SettingsPlace.COVER -> state.copy(coverQuality = CoverQuality.HUGE)
            SettingsPlace.LYRICS -> state.copy(models = lyricsModels(ModelCondition.Missing))
            SettingsPlace.WORK -> state.copy(writeMode = WriteMode.AUTOMATIC)
            SettingsPlace.LEAVE_OUT -> state.copy(leftOutFolders = 2)
            SettingsPlace.GENRE_MOOD ->
                state.copy(
                    genreMood = state.genreMood.copy(rows = lyricsModels(ModelCondition.Missing)),
                )
            SettingsPlace.ACOUSTID ->
                state.copy(acoustId = AcoustIdView(KeyStanding.Connected("Q2f")))
            SettingsPlace.LOOK -> state.copy(colours = ColourSource.OWN, colourBlock = 0)
            SettingsPlace.UNDO -> state.copy(undoSteps = 0, undoBytes = 0)
            SettingsPlace.SETUP ->
                state.copy(requirements = state.requirements.map { it.copy(met = true) })
            SettingsPlace.RUNNING,
            SettingsPlace.BACKUP,
            SettingsPlace.ABOUT -> state
        } to doing(service = place == SettingsPlace.RUNNING)
    }

    @Test
    fun everyPictureShowsHowItsPlaceIsSet() {
        for (place in SettingsPlace.entries) {
            val before = picture(place, everySetting(), doing())
            save("page-${place.name.lowercase()}")
            val corner = before.getPixel(before.width / 2, 2)
            val drawn =
                (0 until before.width step 2).any { x ->
                    (0 until before.height step 2).any { y -> before.getPixel(x, y) != corner }
                }
            assertTrue("$place has a picture", drawn)
            // The version is all the picture of "About" says, and "Backup" always shows two phones.
            if (place == SettingsPlace.ABOUT || place == SettingsPlace.BACKUP) continue
            val (state, details) = changed(place)
            assertFalse(
                "$place looks the same with another setting",
                before.sameAs(picture(place, state, details)),
            )
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class SettingsTilesPicturesEnglish : SettingsTilesPictures("en")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
class SettingsTilesPicturesGerman : SettingsTilesPictures("de")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w412dp-h2400dp-xhdpi")
class SettingsTilesPicturesSpanish : SettingsTilesPictures("es")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "fr-w412dp-h2400dp-xhdpi")
class SettingsTilesPicturesFrench : SettingsTilesPictures("fr")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w412dp-h2400dp-xhdpi")
class SettingsTilesPicturesItalian : SettingsTilesPictures("it")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "nl-w412dp-h2400dp-xhdpi")
class SettingsTilesPicturesDutch : SettingsTilesPictures("nl")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "pl-w412dp-h2400dp-xhdpi")
class SettingsTilesPicturesPolish : SettingsTilesPictures("pl")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "pt-w412dp-h2400dp-xhdpi")
class SettingsTilesPicturesPortuguese : SettingsTilesPictures("pt")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ro-w412dp-h2400dp-xhdpi")
class SettingsTilesPicturesRomanian : SettingsTilesPictures("ro")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "tr-w412dp-h2400dp-xhdpi")
class SettingsTilesPicturesTurkish : SettingsTilesPictures("tr")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "uk-w412dp-h2400dp-xhdpi")
class SettingsTilesPicturesUkrainian : SettingsTilesPictures("uk")
