package ng.tshia.tiggidytaggidy.shell.update

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import ng.tshia.tiggidytaggidy.shell.assertNothingCut
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import ng.tshia.tiggidytaggidy.update.UpdateProblem
import ng.tshia.tiggidytaggidy.update.UpdateWork
import ng.tshia.tiggidytaggidy.update.releaseOf
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Draws every state of the sheet in German with real letters, light, dark and with the largest
 * letters, into `app/build/pictures/update-sheet/` for the eye (drawing:
 * `docs/drawings/release16/update-sheet.png`), and checks that no text is cut.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h915dp-xhdpi")
class UpdateSheetPictures {
    @get:Rule val compose = createComposeRule()

    private class Look(
        val name: String,
        val state: UpdateState,
        val all: Boolean = false,
        val dark: Boolean = false,
        val scale: Float = 1f,
    )

    private val offer =
        UpdateState(found = releaseOf("99.1").copy(bytes = 47_000_000), news = SHEET_NEWS)

    private val states =
        listOf(
            "offer" to offer,
            "loading" to offer.copy(work = UpdateWork.Downloading(29_000_000, 47_000_000)),
            "stopped" to offer.copy(problem = UpdateProblem.DOWNLOAD),
            "ready" to offer.copy(ready = true),
            "installing" to offer.copy(ready = true, work = UpdateWork.Installing),
        )

    @Test
    fun everyState() {
        val looks =
            states.flatMap { (name, state) ->
                listOf(
                    Look(name, state),
                    Look("$name-dark", state, dark = true),
                    Look("$name-large", state, scale = 2f),
                )
            } + Look("all", offer, all = true) + Look("all-large", offer, all = true, scale = 2f)
        var look by mutableStateOf(looks.first())
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, look.scale)) {
                TiggidyTheme(darkTheme = look.dark) {
                    Box(
                        Modifier.fillMaxSize().background(Color.Gray),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        key(look) { UpdatePanel(look.state, look.all) }
                    }
                }
            }
        }
        val folder = File("build/pictures/update-sheet").apply { mkdirs() }
        for (next in looks) {
            look = next
            compose.waitForIdle()
            compose.assertNothingCut()
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            File(folder, "${next.name}.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            assertTrue(next.name, image.width > 0 && image.height > 0)
        }
    }
}
