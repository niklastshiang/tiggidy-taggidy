package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import java.io.File
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.core.Reason
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Draws the quality card of a damaged and of a low file in native graphics (SPEC-standings 16,
 * CLAUDE.md lesson 2026-12-03): font scale 1.0 and 2.0. The pictures go to
 * `app/build/pictures/quality-card/` for the eye; the asserts are that the card was drawn, that the
 * headline says what the verdict says and that no text ends beyond the right edge.
 */
abstract class QualityCardPictures(
    private val lang: String,
    private val damagedWord: String,
    private val lowWord: String,
) {
    @get:Rule val compose = createComposeRule()

    private fun view(deep: DeepCheck, reasons: List<Reason>) =
        songState(teardrop()).quality.copy(light = Light.RED, deepCheck = deep, reasons = reasons)

    private fun draw(name: String, quality: QualityView, word: String, scale: Float) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                TiggidyTheme {
                    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.background) {
                        Box { QualityCard(quality) }
                    }
                }
            }
        }
        compose.waitForIdle()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/pictures/quality-card").apply { mkdirs() }
        File(dir, "$lang-$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(image.width > 0 && image.height > 100)
        val root = compose.onRoot().fetchSemanticsNode()
        val texts = mutableListOf<String>()
        fun walk(node: androidx.compose.ui.semantics.SemanticsNode) {
            if (SemanticsProperties.Text in node.config) {
                texts += node.config[SemanticsProperties.Text].joinToString("") { it.text }
                assertTrue(
                    "$lang: $texts ends at ${node.boundsInRoot.right}",
                    node.boundsInRoot.right <= root.boundsInRoot.right + 0.5f,
                )
            }
            node.children.forEach(::walk)
        }
        walk(root)
        assertTrue("$lang $name: $texts", texts.any { it.startsWith(word) })
    }

    private val damaged = view(DeepCheck.Checked(null, 0u, true), listOf(Reason.Unreadable))
    private val low =
        view(DeepCheck.Checked(16_100u, 0u, false), listOf(Reason.LowCutoff(16_100u, 128u)))

    @Test fun damagedScale1() = draw("damaged-1", damaged, damagedWord, 1f)

    @Test fun damagedScale2() = draw("damaged-2", damaged, damagedWord, 2f)

    @Test fun lowScale1() = draw("low-1", low, lowWord, 1f)

    @Test fun lowScale2() = draw("low-2", low, lowWord, 2f)
}
