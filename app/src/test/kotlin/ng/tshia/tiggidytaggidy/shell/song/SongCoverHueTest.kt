package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.parts.CoverFlight
import ng.tshia.tiggidytaggidy.shell.parts.CoverStart
import ng.tshia.tiggidytaggidy.shell.parts.LocalCoverFlight
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.theme.LightColorScheme
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import ng.tshia.tiggidytaggidy.shell.theme.schemeFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Where the song view's colours come from (SPEC-expressive-look, 15): the hue of the row's small
 * cover or of the large one, found once; and that the screen is drawn in that hue's scheme.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class SongCoverHueTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun picture(): ImageBitmap =
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).asImageBitmap()

    private val small = picture()
    private val large = picture()
    private var row: IndexedSong = TestRows.complete(1)
    private val entry = Song(TestRows.uri(1), "Music/", "file1.flac", "audio/flac", 1L, 1L)
    private var decodes: ImageBitmap? = large
    private val asked = mutableListOf<ImageBitmap>()
    private val runs = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val controller by lazy {
        SongController(
            scope = CoroutineScope(Dispatchers.Unconfined),
            io = Dispatchers.Unconfined,
            uri = TestRows.uri(1),
            sources = SongSources({ row }, { entry }, { false }, { SettingsSnapshot() }),
            builder = SongStateBuilder { _: Uri, _: FileStamp -> Memory.New },
            covers =
                object : CoverSource {
                    override suspend fun cover(song: Song): ByteArray? = byteArrayOf(1)
                },
            decode = { _, _ -> decodes },
            retry = {},
            runs = runs,
            hueOf = {
                asked += it
                if (it === small) 140 else 250
            },
        )
    }

    @Test
    fun theHueComesFromTheLargeCoverWhenTheSongWasNotOpenedFromTheList() {
        assertNull(controller.coverHue.value)
        controller.show(1080)
        assertEquals(250, controller.coverHue.value)
        assertEquals(listOf(large), asked)
    }

    @Test
    fun theHueComesFromTheRowsSmallCoverWhenThereIsOneAndIsNotSoughtAgain() {
        controller.show(1080, small)
        assertEquals(140, controller.coverHue.value)
        // The large cover is decoded all the same, and does not change the colours.
        assertSame(large, controller.cover.value)
        assertEquals(listOf(small), asked)
    }

    @Test
    fun aRebuildOfTheSongDoesNotSeekTheHueAgain() {
        // Who can change the view's colours: opening it. A run, Retry and a take-back build the
        // state again and leave the colours alone.
        controller.show(1080)
        runs.tryEmit(Unit)
        controller.retry(1080)
        controller.takeBack(1080)
        controller.show(1080, small)
        assertEquals(250, controller.coverHue.value)
        assertEquals(listOf(large), asked)
    }

    @Test
    fun aSongWithoutACoverHasNoHue() {
        row = TestRows.bare(1)
        controller.show(1080)
        assertNull(controller.coverHue.value)
        assertEquals(emptyList<ImageBitmap>(), asked)
    }

    @Test
    fun aCoverThatCannotBeDecodedHasNoHue() {
        decodes = null
        controller.show(1080)
        assertNull(controller.coverHue.value)
        assertEquals(emptyList<ImageBitmap>(), asked)
    }

    @Test
    fun aCoverTakenBackLeavesNeitherTheLargeNorTheRowsSmallOne() {
        val flight = CoverFlight()
        flight.depart(TestRows.uri(1), CoverStart().apply { picture = small })
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                CompositionLocalProvider(LocalCoverFlight provides flight) {
                    SongRoute(controller, onBack = {}, onTop = true)
                }
            }
        }
        compose.onNodeWithText("No cover yet").assertDoesNotExist()
        row = TestRows.bare(1).copy(stamp = FileStamp(9, 9, 9))
        controller.takeBack(1080)
        compose.onNodeWithText("No cover yet").assertExists()
    }

    @Test
    fun theScreenIsDrawnInTheCoversSchemeAndHandsTheRowsCoverOver() {
        val flight = CoverFlight()
        flight.depart(TestRows.uri(1), CoverStart().apply { picture = small })
        var primary: Color? = null
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                CompositionLocalProvider(LocalCoverFlight provides flight) {
                    SongRoute(controller, onBack = {}, onTop = true)
                }
                primary = MaterialTheme.colorScheme.primary
            }
        }
        compose.waitForIdle()
        assertEquals(listOf(small), asked)
        // The screen's ground, read off a pixel beside the title, is the cover scheme's.
        val ground = compose.onRoot().captureToImage().toPixelMap()[4, 824 + 12]
        assertEquals(schemeFor(140.0, dark = false).background, ground)
        // Around the song view the app's colours stay.
        assertEquals(LightColorScheme.primary, primary)
    }
}
