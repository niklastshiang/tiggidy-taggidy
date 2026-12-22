package ng.tshia.tiggidytaggidy.shell.setup

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import java.io.File
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The setup's question steps at the Pixel 6's size (412 dp by 915 dp), in native graphics (the
 * default mode measures text without real glyph widths, CLAUDE.md, lesson of 2026-12-03), at font
 * scale 1.0 and 2.0: every text lays out whole and inside the screen, can be scrolled to, and
 * Continue stays on the screen. The pictures go to `app/build/pictures/app-shell-128/` for the eye.
 */
abstract class SetupStepsLayoutTest(private val lang: String) {
    @get:Rule val compose = createComposeRule()

    private val app
        get() = RuntimeEnvironment.getApplication()

    private var shown by mutableStateOf<(@Composable () -> Unit)?>(null)
    private var fontScale by mutableFloatStateOf(1f)
    private var hosted = false

    /** The content and the font scale are state, because the test rule sets its content once. */
    private fun draw(scale: Float, content: @Composable () -> Unit) {
        shown = content
        fontScale = scale
        if (!hosted) {
            hosted = true
            compose.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale),
                ) {
                    TiggidyTheme(darkTheme = false) {
                        Surface(
                            Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.background,
                        ) {
                            shown?.invoke()
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** Draws [content] at both scales; [texts] are laid out whole and reachable; Continue shows. */
    private fun check(name: String, texts: List<String>, content: @Composable () -> Unit) {
        for (scale in listOf(1f, 2f)) {
            draw(scale, content)
            val root = compose.onRoot().getBoundsInRoot()
            for (text in texts) {
                val node = compose.onNodeWithText(text, useUnmergedTree = true)
                node.performScrollTo().assertIsDisplayed()
                val results = mutableListOf<TextLayoutResult>()
                val _ =
                    node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(
                        results,
                    )
                val layout = results.first()
                assertFalse(
                    "'$text' is ellipsised at $scale",
                    (0 until layout.lineCount).any { layout.isLineEllipsized(it) },
                )
                assertEquals(text.length, layout.layoutInput.text.length)
                val bounds = node.getBoundsInRoot()
                assertTrue(
                    "'$text' leaves the screen at $scale: $bounds",
                    bounds.right <= root.right,
                )
                assertTrue(bounds.left.value >= 0f)
            }
            compose
                .onNodeWithText(app.getString(ng.tshia.tiggidytaggidy.R.string.setup_continue))
                .assertIsDisplayed()
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            val dir = File("build/pictures/app-shell-128").apply { mkdirs() }
            File(dir, "$lang-$name-scale${scale.toInt()}.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            assertTrue(image.width > 0 && image.height > 200)
        }
    }

    private fun modeStep(on: Boolean, count: Int?): @Composable () -> Unit = {
        SetupStepScreen(
            stepState(SetupStep.WRITE_MODE),
            onFix = {},
            onAdvance = {},
            existingOn = on,
            songCount = count,
        )
    }

    private fun modeTexts(note: String) =
        listOf(app.getString(ng.tshia.tiggidytaggidy.R.string.settings_work_existing), note)

    @Test
    fun modeStepKnownMany() {
        val note =
            app.resources.getQuantityString(
                ng.tshia.tiggidytaggidy.R.plurals.setup_existing_note_many,
                724,
                724,
            )
        check("mode-724", modeTexts(note), modeStep(on = true, count = 724))
    }

    @Test
    fun modeStepKnownFew() {
        val note =
            app.resources.getQuantityString(
                ng.tshia.tiggidytaggidy.R.plurals.setup_existing_note_few,
                42,
                42,
            )
        check("mode-42", modeTexts(note), modeStep(on = true, count = 42))
    }

    @Test
    fun modeStepUnknown() {
        val note = app.getString(ng.tshia.tiggidytaggidy.R.string.setup_existing_note_unknown)
        check("mode-unknown", modeTexts(note), modeStep(on = true, count = null))
    }

    @Test
    fun modeStepSwitchOff() {
        val note = app.getString(ng.tshia.tiggidytaggidy.R.string.setup_existing_note_off)
        check("mode-off", modeTexts(note), modeStep(on = false, count = 724))
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class SetupStepsLayoutEnglishTest : SetupStepsLayoutTest("en")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h915dp-xhdpi")
class SetupStepsLayoutGermanTest : SetupStepsLayoutTest("de")
