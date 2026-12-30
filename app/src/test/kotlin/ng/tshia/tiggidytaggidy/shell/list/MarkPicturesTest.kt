package ng.tshia.tiggidytaggidy.shell.list

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.shell.Mark
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.MarksPanel
import ng.tshia.tiggidytaggidy.shell.song.MarkDot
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
 * The strip's marks and the legend of the marks in native graphics (SPEC-standings 3 and 4): the
 * declined segment is two filled halves with a gap, read from the pixels; the segment of a quality
 * that is not measured is a thin line (SPEC-song-status 5); the strip with six states and the
 * legend are drawn, light and dark, at font scale 1.0 and 2.0, English and German, into
 * `app/build/pictures/app-shell-102/` for the eye (drawing:
 * `docs/drawings/release8/declined-mark.html`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class MarkPicturesTest {
    @get:Rule val compose = createComposeRule()

    private val sixStates =
        listOf(
            Mark(BarItem.TITLE, MarkState.MET),
            Mark(BarItem.ARTIST, MarkState.MISSING_FILLABLE),
            Mark(BarItem.ALBUM, MarkState.MISSING_NOT_FILLABLE),
            Mark(BarItem.COVER, MarkState.DECLINED),
            Mark(BarItem.QUALITY, MarkState.LOW_QUALITY),
            Mark(BarItem.BPM, MarkState.NOT_MEASURED),
        )

    @Test
    fun theDeclinedSegmentIsTwoFilledHalvesWithAGapAndTheMetOneIsWhole() {
        var outline = 0
        var primary = 0
        var ground = 0
        var density = 1f
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    outline = MaterialTheme.colorScheme.outline.toArgb()
                    primary = MaterialTheme.colorScheme.primary.toArgb()
                    ground = MaterialTheme.colorScheme.background.toArgb()
                    density = LocalDensity.current.density
                    Box(Modifier.width(300.dp).testTag("strip")) {
                        Strip(
                            listOf(
                                Mark(BarItem.TITLE, MarkState.MET),
                                Mark(BarItem.ARTIST, MarkState.DECLINED),
                            ),
                            height = 14.dp,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        val image = compose.onNodeWithTag("strip").captureToImage().asAndroidBitmap()
        val y = image.height / 2
        fun at(fraction: Float, segmentStart: Float): Int =
            image.getPixel(((segmentStart + 148.5f * fraction) * density).toInt(), y)
        // Two segments of 148.5 dp with a gap of 3 dp.
        assertEquals("met", primary, at(0.25f, 0f))
        assertEquals("met", primary, at(0.5f, 0f))
        assertEquals("met", primary, at(0.75f, 0f))
        assertEquals("left half", outline, at(0.25f, 151.5f))
        assertEquals("gap", ground, at(0.5f, 151.5f))
        assertEquals("right half", outline, at(0.75f, 151.5f))
    }

    @Test
    fun theSegmentOfAnOpenMeasurementIsAThinLineInTheMiddle() {
        var outline = 0
        var ground = 0
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    outline = MaterialTheme.colorScheme.outline.toArgb()
                    ground = MaterialTheme.colorScheme.background.toArgb()
                    Box(Modifier.width(300.dp).testTag("strip")) {
                        Strip(listOf(Mark(BarItem.QUALITY, MarkState.NOT_MEASURED)), height = 14.dp)
                    }
                }
            }
        }
        compose.waitForIdle()
        val image = compose.onNodeWithTag("strip").captureToImage().asAndroidBitmap()
        val x = image.width / 2
        assertEquals("the line", outline, image.getPixel(x, image.height / 2))
        assertEquals("above it", ground, image.getPixel(x, image.height / 5))
        assertEquals("below it", ground, image.getPixel(x, image.height * 4 / 5))
    }

    private fun save(name: String, dark: Boolean, scale: Float, language: String, image: Bitmap) {
        val dir = File("build/pictures/app-shell-102").apply { mkdirs() }
        val suffix = (if (dark) "dark" else "light") + (if (scale > 1f) "-scale2" else "")
        File(dir, "$language-$name-$suffix.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(image.width > 100 && image.height > 10)
    }

    private var look by mutableStateOf<Pair<Boolean, Float>?>(null)
    private var set = false

    private fun draw(language: String, dark: Boolean, scale: Float) {
        look = dark to scale
        if (!set) {
            set = true
            compose.setContent {
                val (nowDark, nowScale) = look ?: return@setContent
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, nowScale)) {
                    TiggidyTheme(darkTheme = nowDark) {
                        Surface(
                            Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.background,
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Box(Modifier.testTag("strips")) {
                                    Strip(sixStates, height = 10.dp, gap = 4.dp)
                                }
                                Box(Modifier.testTag("dots")) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        sixStates.forEach { MarkDot(it.state) }
                                    }
                                }
                                Box(Modifier.testTag("legend")) {
                                    MarksPanel("Teardrop", sixStates) {}
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        save(
            "strip",
            dark,
            scale,
            language,
            compose.onNodeWithTag("strips").captureToImage().asAndroidBitmap(),
        )
        save(
            "dots",
            dark,
            scale,
            language,
            compose.onNodeWithTag("dots").captureToImage().asAndroidBitmap(),
        )
        save(
            "legend",
            dark,
            scale,
            language,
            compose.onNodeWithTag("legend").captureToImage().asAndroidBitmap(),
        )
    }

    @Test
    fun theSixStatesAndTheLegendInEnglish() {
        for (dark in listOf(false, true)) {
            for (scale in listOf(1f, 2f)) draw("en", dark, scale)
        }
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theSixStatesAndTheLegendInGerman() {
        for (dark in listOf(false, true)) {
            for (scale in listOf(1f, 2f)) draw("de", dark, scale)
        }
    }
}
