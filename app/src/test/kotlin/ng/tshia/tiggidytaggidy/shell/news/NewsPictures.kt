package ng.tshia.tiggidytaggidy.shell.news

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import java.io.File
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Draws the news window's panel (the sheet at its full height, on a scrim) in native graphics,
 * light and dark, at font scale 1.0 and 2.0, with one entry, with all of them (a tab each) and with
 * the tick out, into `app/build/pictures/app-shell-79/` for the eye (drawing:
 * `docs/drawings/release7/whats-new.html`). The asserts are only that something was drawn.
 */
abstract class NewsPictures(private val lang: String) {
    @get:Rule val compose = createComposeRule()

    private class Look(
        val entries: List<NewsEntry>,
        val tick: Boolean,
        val dark: Boolean,
        val scale: Float,
    )

    private var look by mutableStateOf<Look?>(null)
    private var set = false

    private fun draw(
        name: String,
        entries: List<NewsEntry>,
        tick: Boolean,
        dark: Boolean,
        scale: Float,
    ) {
        look = Look(entries, tick, dark, scale)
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
                            Box(
                                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                                contentAlignment = Alignment.BottomCenter,
                            ) {
                                NewsPanel(NewsWindow(now.entries, now.tick))
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/pictures/app-shell-79").apply { mkdirs() }
        val suffix = (if (dark) "dark" else "light") + (if (scale > 1f) "-scale2" else "")
        File(dir, "$lang-$name-$suffix.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(image.width > 0 && image.height > 200)
    }

    private fun every(name: String, entries: List<NewsEntry>, tick: Boolean = true) {
        draw(name, entries, tick, dark = false, scale = 1f)
        draw(name, entries, tick, dark = true, scale = 1f)
        draw(name, entries, tick, dark = false, scale = 2f)
    }

    private val seven = NEWS_ENTRIES.first()

    @Test fun oneRelease() = every("one", listOf(seven))

    @Test
    fun severalReleasesEachWithATab() = every("all", NEWS_ENTRIES.sortedByDescending { it.release })

    @Test
    fun releaseEight() =
        every("eight", listOf(NEWS_ENTRIES.single { it.release == ReleaseNumber(8, 0) }))

    @Test
    fun releaseNine() =
        every("nine", listOf(NEWS_ENTRIES.single { it.release == ReleaseNumber(9, 0) }))

    @Test
    fun releaseTen() =
        every("ten", listOf(NEWS_ENTRIES.single { it.release == ReleaseNumber(10, 0) }))

    @Test
    fun releaseEleven() =
        every("eleven", listOf(NEWS_ENTRIES.single { it.release == ReleaseNumber(11, 0) }))

    @Test
    fun releaseTwelve() =
        every("twelve", listOf(NEWS_ENTRIES.single { it.release == ReleaseNumber(12, 0) }))

    @Test
    fun releaseThirteen() =
        every("thirteen", listOf(NEWS_ENTRIES.single { it.release == ReleaseNumber(13, 0) }))

    @Test
    fun releaseFourteen() =
        every("fourteen", listOf(NEWS_ENTRIES.single { it.release == ReleaseNumber(14, 0) }))

    @Test
    fun releaseFifteen() =
        every("fifteen", listOf(NEWS_ENTRIES.single { it.release == ReleaseNumber(15, 0) }))

    @Test
    fun releaseSixteen() =
        every("sixteen", listOf(NEWS_ENTRIES.single { it.release == ReleaseNumber(16, 0) }))

    @Test
    fun releaseSixteenOne() =
        every("sixteen-one", listOf(NEWS_ENTRIES.single { it.release == ReleaseNumber(16, 1) }))

    @Test fun tickTakenOut() = every("tick-out", listOf(seven), tick = false)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class NewsPicturesEnglish : NewsPictures("en")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h915dp-xhdpi")
class NewsPicturesGerman : NewsPictures("de")
