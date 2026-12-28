package ng.tshia.tiggidytaggidy.shell.list

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import java.io.File
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllEnd
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllNumbers
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllState
import ng.tshia.tiggidytaggidy.shell.owner.SongEnd
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Draws the list with the suggestions (manual and automatic mode, the question, the progress, the
 * end) in native graphics, light and dark, at font scale 1.0 and 2.0, with small real covers, into
 * `app/build/pictures/app-shell-75/` for the eye (drawings:
 * `docs/drawings/release7/list-manual.html`, `list-auto.html`, `accept-all.html`). The asserts are
 * only that something was drawn.
 */
abstract class ListSuggestionsPictures(private val lang: String) {
    @get:Rule val compose = createComposeRule()

    private fun picture(top: Int, bottom: Int, dot: Int): ImageBitmap {
        val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, 96f, top, bottom, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, 96f, 96f, paint)
        paint.shader = null
        paint.color = dot
        canvas.drawCircle(48f, 48f, 24f, paint)
        return bitmap.asImageBitmap()
    }

    private val covers =
        listOf(
            picture(0xFF1B4F72.toInt(), 0xFF5DADE2.toInt(), 0xFFF4D03F.toInt()),
            picture(0xFF922B21.toInt(), 0xFFF5B041.toInt(), 0xFFFDFEFE.toInt()),
            picture(0xFF1D8348.toInt(), 0xFFABEBC6.toInt(), 0xFF212F3C.toInt()),
        )

    private val loader = ThumbnailLoader { name -> covers[name.hashCode().mod(covers.size)] }

    private fun rows(count: Boolean, mode: WriteMode) =
        listOf(
            SongGroup(
                GroupLabel.ThisWeek,
                large = true,
                rows =
                    listOf(
                        row(1, "Nachtschicht", "Die Platzhalter", "mmmmmmmgxm", thumbnail = "a")
                            .copy(suggestions = 5, countSuggestions = count),
                        row(2, "Blinding Lights", "The Weeknd", "mmmmmmmggmm", thumbnail = "b")
                            .copy(suggestions = 1, countSuggestions = count),
                        row(3, "Tilidin", "Capital Bra & Samra", "mmmmmmmmmmm", thumbnail = "c"),
                    ),
            ),
            SongGroup(
                GroupLabel.LastWeek,
                listOf(
                    row(4, "Around the World", "Daft Punk", "mmmmmmmmmmm", thumbnail = "d")
                        .copy(suggestions = 2, countSuggestions = count),
                    row(5, "track07_final.mp3", null, "gggggggggxm", thumbnail = "e"),
                ),
            ),
        )

    private fun base(mode: WriteMode) =
        mainState()
            .copy(
                progress = null,
                mode = mode,
                suggestionSongs = 12,
                writableSongs = 9,
                newSongs = rows(mode == WriteMode.MANUAL, mode),
                suggested =
                    rows(mode == WriteMode.MANUAL, mode)
                        .flatMap { it.rows }
                        .filter { it.suggestions > 0 },
                // The card and the question of the manual mode are at the place Suggestions.
                onlySuggestions = mode == WriteMode.MANUAL,
            )

    private class Look(val state: ListState, val dark: Boolean, val scale: Float)

    private var look by mutableStateOf<Look?>(null)
    private var set = false

    private fun draw(name: String, state: ListState, dark: Boolean, scale: Float) {
        look = Look(state, dark, scale)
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
                            ListScreen(
                                now.state,
                                loader,
                                onOpenSong = {},
                                onOpenSettings = {},
                                onToggleFilter = {},
                                onToggleExisting = {},
                                onFix = {},
                                onCancel = {},
                                onStartSync = {},
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/pictures/app-shell-75").apply { mkdirs() }
        val suffix = (if (dark) "dark" else "light") + (if (scale > 1f) "-scale2" else "")
        File(dir, "$lang-$name-$suffix.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(image.width > 0 && image.height > 200)
    }

    private fun every(name: String, state: ListState, scales: List<Float> = listOf(1f, 2f)) {
        draw(name, state, dark = false, scale = scales.first())
        draw(name, state, dark = true, scale = scales.first())
        for (scale in scales.drop(1)) draw(name, state, dark = false, scale = scale)
    }

    private fun run(written: Int = 3) =
        AcceptAllState(7, 10, written, emptyMap(), null, "Nachtschicht", null)

    @Test fun manual() = every("manual", base(WriteMode.MANUAL))

    @Test
    fun manualSongs() =
        every(
            "manual-songs",
            base(WriteMode.MANUAL).copy(onlySuggestions = false),
            scales = listOf(1f),
        )

    @Test fun automatic() = every("auto", base(WriteMode.AUTOMATIC))

    @Test
    fun automaticSuggestions() =
        every("auto-suggestions", base(WriteMode.AUTOMATIC).copy(onlySuggestions = true))

    @Test
    fun noSuggestions() =
        every(
            "none",
            base(WriteMode.MANUAL)
                .copy(suggestionSongs = 0, writableSongs = 0, suggested = emptyList()),
        )

    @Test
    fun question() =
        every(
            "question",
            base(WriteMode.MANUAL).copy(accept = AcceptAllPart(question = AcceptAllNumbers(9, 3))),
        )

    @Test
    fun progress() =
        every("progress", base(WriteMode.MANUAL).copy(accept = AcceptAllPart(run = run())))

    @Test
    fun cancelling() =
        every(
            "cancelling",
            base(WriteMode.MANUAL).copy(accept = AcceptAllPart(run = run(), cancelling = true)),
            scales = listOf(1f),
        )

    @Test
    fun endDone() =
        every(
            "end-done",
            base(WriteMode.MANUAL)
                .copy(
                    accept =
                        AcceptAllPart(
                            run =
                                AcceptAllState(
                                    7,
                                    10,
                                    7,
                                    mapOf(SongEnd.GONE to 2, SongEnd.FILE_CHANGED to 1),
                                    null,
                                    null,
                                    AcceptAllEnd.DONE,
                                ),
                        ),
                    lastRunSongs = 7,
                    lastRunId = 7,
                ),
        )

    @Test
    fun endStopped() =
        every(
            "end-stopped",
            base(WriteMode.MANUAL)
                .copy(
                    accept =
                        AcceptAllPart(
                            run =
                                AcceptAllState(
                                    7,
                                    10,
                                    4,
                                    mapOf(SongEnd.REFUSED to 1),
                                    null,
                                    null,
                                    AcceptAllEnd.NO_WRITE_ACCESS,
                                ),
                        ),
                    lastRunSongs = 4,
                    lastRunId = 7,
                ),
            scales = listOf(1f),
        )

    @Test
    fun endInAutomaticMode() =
        every(
            "end-auto",
            base(WriteMode.AUTOMATIC)
                .copy(
                    accept =
                        AcceptAllPart(
                            run =
                                AcceptAllState(7, 3, 3, emptyMap(), null, null, AcceptAllEnd.DONE),
                        ),
                    lastRunSongs = 3,
                    lastRunId = 7,
                ),
            scales = listOf(1f),
        )
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h1700dp-xhdpi")
class ListSuggestionsPicturesEnglish : ListSuggestionsPictures("en")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h1700dp-xhdpi")
class ListSuggestionsPicturesGerman : ListSuggestionsPictures("de")
