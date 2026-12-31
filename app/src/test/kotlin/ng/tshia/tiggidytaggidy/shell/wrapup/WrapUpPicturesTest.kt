package ng.tshia.tiggidytaggidy.shell.wrapup

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.shell.assertNothingCut
import ng.tshia.tiggidytaggidy.shell.news.NEWS_ENTRIES
import ng.tshia.tiggidytaggidy.shell.parts.TiggidySheetSurface
import ng.tshia.tiggidytaggidy.shell.song.moodWordFor
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every page in every language with real glyph widths, in letters of 1.0 and in the largest: no
 * text is cut and no word broken. The pages, the cards and the pictures to share are also drawn
 * into `app/build/pictures/wrap-up/` for the eye.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class WrapUpPicturesTest {
    @get:Rule val compose = createComposeRule()

    private var up = WrapFixtures.full
    private var step by mutableIntStateOf(0)

    private val mood: @Composable (String) -> String = { name ->
        moodWordFor(name)?.let { stringResource(it) } ?: name
    }

    @Composable
    private fun stops() =
        up.tour.map { release ->
            TourStop(release, stringResource(NEWS_ENTRIES.single { it.release == release }.catcher))
        }

    private fun save(name: String, picture: Bitmap = shot()) {
        val dir = File("build/pictures/wrap-up").apply { mkdirs() }
        val which = if (up == WrapFixtures.little) "little-" else ""
        File(dir, "$which${Locale.getDefault().language}-$name.png").outputStream().use {
            picture.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun shot() = compose.onRoot().captureToImage().asAndroidBitmap()

    private fun nothingIsCut() {
        val pages = up.pages
        compose.setContent {
            val density = LocalDensity.current.density
            val letters = if (step >= pages.size) 2f else 1f
            CompositionLocalProvider(LocalDensity provides Density(density, letters)) {
                key(step) {
                    WrapUpStory(
                        up,
                        stops(),
                        rememberWrapWords(),
                        WrapUpPace(moves = false),
                        WrapUpTaps(),
                        mood,
                        first = step % pages.size,
                    )
                }
            }
        }
        // Every page is looked at, so one run names all that is cut.
        val cut = mutableListOf<String>()
        for (next in 0 until 2 * pages.size) {
            step = next
            compose.waitForIdle()
            val name = "${pages[next % pages.size]}${if (next < pages.size) "" else "-large"}"
            save(name)
            try {
                compose.assertNothingCut()
            } catch (found: AssertionError) {
                cut += "$name: ${found.message}"
            }
        }
        assertEquals(emptyList<String>(), cut)
    }

    @Test fun inEnglish() = nothingIsCut()

    @Test @Config(qualifiers = "de-w412dp-h915dp-xhdpi") fun inGerman() = nothingIsCut()

    @Test @Config(qualifiers = "es-w412dp-h915dp-xhdpi") fun inSpanish() = nothingIsCut()

    @Test @Config(qualifiers = "fr-w412dp-h915dp-xhdpi") fun inFrench() = nothingIsCut()

    @Test @Config(qualifiers = "it-w412dp-h915dp-xhdpi") fun inItalian() = nothingIsCut()

    @Test @Config(qualifiers = "nl-w412dp-h915dp-xhdpi") fun inDutch() = nothingIsCut()

    @Test @Config(qualifiers = "pl-w412dp-h915dp-xhdpi") fun inPolish() = nothingIsCut()

    @Test @Config(qualifiers = "pt-w412dp-h915dp-xhdpi") fun inPortuguese() = nothingIsCut()

    @Test @Config(qualifiers = "ro-w412dp-h915dp-xhdpi") fun inRomanian() = nothingIsCut()

    @Test @Config(qualifiers = "tr-w412dp-h915dp-xhdpi") fun inTurkish() = nothingIsCut()

    @Test @Config(qualifiers = "uk-w412dp-h915dp-xhdpi") fun inUkrainian() = nothingIsCut()

    /** SPEC-wrap-up 17: soon after an update. */
    private fun nothingIsCutWithLittle() {
        up = WrapFixtures.little
        nothingIsCut()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun littleInGerman() = nothingIsCutWithLittle()

    @Test
    @Config(qualifiers = "uk-w412dp-h915dp-xhdpi")
    fun littleInUkrainian() = nothingIsCutWithLittle()

    @Test
    @Config(qualifiers = "fr-w360dp-h640dp-xhdpi")
    fun littleOnASmallScreen() = nothingIsCutWithLittle()

    @Test
    @Config(qualifiers = "de-w640dp-h360dp-land-xhdpi")
    fun aPageFitsALowScreen() {
        compose.setContent {
            WrapUpStory(
                up,
                stops(),
                rememberWrapWords(),
                WrapUpPace(moves = false),
                WrapUpTaps(),
                mood,
                first = up.pages.indexOf(WrapPage.STUDIO),
            )
        }
        save("low")
        compose.assertNothingCut()
    }

    /**
     * The hardest step between two neighbours in [rows] rows: a gradient has none, a letter has.
     */
    private fun edge(picture: Bitmap, from: Int, rows: Int): Int {
        val wide = picture.width
        val pixels = IntArray(wide * rows)
        picture.copy(Bitmap.Config.ARGB_8888, false).getPixels(pixels, 0, wide, 0, from, wide, rows)
        return (1 until pixels.size)
            .filter { it % wide != 0 }
            .maxOf { abs(Color.green(pixels[it]) - Color.green(pixels[it - 1])) }
    }

    /**
     * SPEC-wrap-up 16: the pictures have their real size whatever the phone, and a story has no
     * text where the apps lay their signs.
     */
    @Test
    @Config(qualifiers = "de-w360dp-h740dp-hdpi")
    fun aPictureHasTheSizeOfItsShapeOnEveryPhone() {
        val chosen = mutableListOf<Pair<PictureShape, GraphicsLayer>>()
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                key(step) {
                    TiggidySheetSurface {
                        PictureChoice(PicturePage(up, up.pages[step], stops(), mood)) { shape, it ->
                            chosen += shape to it
                        }
                    }
                }
            }
        }
        for (page in up.pages.indices) {
            step = page
            compose.waitForIdle()
            compose.assertNothingCut()
            chosen.clear()
            for (shape in PictureShape.entries) {
                compose.onNodeWithTag(WRAP_UP_PICTURE_TAG + shape.name).performClick()
                compose.waitForIdle()
                val (which, drawn) = chosen.last()
                assertEquals(shape, which)
                val picture = runBlocking { drawn.toImageBitmap() }
                assertEquals(shape.width to shape.height, picture.width to picture.height)
                if (shape == PictureShape.STORY) {
                    val clear = 310
                    val drawing = picture.asAndroidBitmap()
                    val name = "${up.pages[page]}"
                    assertTrue("$name, top", edge(drawing, 0, clear) < A_LETTERS_EDGE)
                    // The record of the first page reaches to the lower edge, without a word.
                    if (up.pages[page] != WrapPage.OPENING) {
                        val low = shape.height - clear
                        assertTrue("$name, bottom", edge(drawing, low, clear) < A_LETTERS_EDGE)
                    }
                }
                save("${up.pages[page]}-$shape", picture.asAndroidBitmap())
            }
        }
        save("choice")
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun theCardsAreDrawnWhole() {
        val soon =
            wrapUp(
                wrapSpanOn(LocalDate.of(2027, 4, 2)),
                LocalDate.of(2027, 4, 2),
                ZoneOffset.UTC,
                WrapFixtures.facts,
            )
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, step + 1f)) {
                TiggidyTheme(darkTheme = step == 1) {
                    Surface {
                        Column(Modifier.padding(vertical = 8.dp)) {
                            WrapUpCard(WrapUpOffer(up, {}, {}))
                            WrapUpCard(WrapUpOffer(soon, {}))
                        }
                    }
                }
            }
        }
        for (next in 0..1) {
            step = next
            compose.waitForIdle()
            compose.assertNothingCut()
            save("cards-$next")
        }
    }
}

private const val A_LETTERS_EDGE = 40
