package ng.tshia.tiggidytaggidy.shell.wrapup

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The texts of a page can be read wherever its lights have drifted to: 4.5 to 1 against the ground
 * as it is drawn, as WCAG 2.2 AA asks (SPEC-wrap-up 10).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h870dp-mdpi")
class WrapUpGroundTest {
    @get:Rule val compose = createComposeRule()

    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    /** The smallest contrast of [ink] with [ground], on every 12th pixel. */
    private fun worst(ground: Bitmap, ink: Color): Float =
        (0 until ground.height step 12).minOf { y ->
            (0 until ground.width step 12).minOf { x ->
                contrast(Color(ground.getPixel(x, y)), ink)
            }
        }

    @Test
    fun theInkCanBeReadOnEveryPartOfTheGround() {
        var page by mutableStateOf(WrapPage.OPENING)
        val clock = StoryClock(moves = true)
        compose.setContent { Box(Modifier.fillMaxSize().wrapGround(lookOf(page), clock)) }
        val weak = mutableSetOf<WrapPage>()
        repeat(6) {
            for (next in WrapPage.entries) {
                page = next
                compose.waitForIdle()
                val ground = compose.onRoot().captureToImage().asAndroidBitmap()
                if (worst(ground, lookOf(next).ink) < 4.5f) weak += next
            }
            repeat(80) { clock.tick(100) }
        }
        assertEquals(emptySet<WrapPage>(), weak)
    }
}
