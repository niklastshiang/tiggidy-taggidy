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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import java.io.File
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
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
            picture(name, scale, "top")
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
            // To the very end of the list, as a swipe would: the last card shows whole.
            repeat(3) {
                compose.onRoot().performTouchInput {
                    swipeUp(startY = height * 0.7f, endY = height * 0.1f, durationMillis = 100)
                }
                compose.waitForIdle()
            }
            picture(name, scale, "end")
        }
    }

    /** The screen as it is drawn now, into `app/build/pictures/app-shell-128/`. */
    private fun picture(name: String, scale: Float, where: String) {
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/pictures/app-shell-128").apply { mkdirs() }
        File(dir, "$lang-$name-scale${scale.toInt()}-$where.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(image.width > 0 && image.height > 200)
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

    private fun barStep(bar: BarChoice, notSaved: Boolean = false): @Composable () -> Unit = {
        SetupStepScreen(
            stepState(SetupStep.BAR),
            onFix = {},
            onAdvance = {},
            bar = bar,
            barNotSaved = notSaved,
        )
    }

    /**
     * The fifteen rows' labels and lines, the title, the text and the note, as the app words them.
     */
    private fun barTexts(): List<String> {
        fun label(id: Int) = app.getString(id).replaceFirstChar(Char::titlecase)
        return listOf(
            app.getString(R.string.setup_bar_title),
            app.getString(R.string.setup_bar_text),
            label(R.string.bar_item_title),
            app.getString(R.string.settings_sub_title),
            label(R.string.bar_item_artist),
            app.getString(R.string.settings_sub_artist),
            label(R.string.bar_item_album),
            app.getString(R.string.setup_bar_line_album),
            label(R.string.bar_item_album_artist),
            app.getString(R.string.settings_sub_album_artist),
            label(R.string.bar_item_year),
            app.getString(R.string.setup_bar_line_year),
            label(R.string.bar_item_track_number),
            app.getString(R.string.setup_bar_line_track),
            label(R.string.bar_item_disc_number),
            app.getString(R.string.settings_sub_disc),
            app.getString(R.string.settings_cover_fill),
            app.getString(R.string.settings_cover_fill_sub),
            app.getString(R.string.settings_cover_improve),
            app.getString(R.string.settings_cover_improve_sub),
            label(R.string.bar_item_subgenre),
            app.getString(R.string.settings_sub_subgenre),
            label(R.string.bar_item_mood),
            app.getString(R.string.setup_bar_line_mood),
            label(R.string.bar_item_bpm),
            app.getString(R.string.settings_sub_bpm),
            label(R.string.bar_item_loudness),
            app.getString(R.string.settings_sub_loudness),
            label(R.string.bar_item_synced_lyrics),
            app.getString(R.string.setup_bar_line_lyrics),
            label(R.string.bar_item_quality),
            app.getString(R.string.setup_bar_line_quality),
            app.getString(R.string.setup_bar_note),
        )
    }

    private val allOn = BarChoice(BarItem.entries.toSet(), improve = true)

    @Test
    fun barStepAllOn() {
        check("bar-all-on", barTexts(), barStep(allOn))
    }

    @Test
    fun barStepWithOneOffAndTheCoverImproveOff() {
        check(
            "bar-some-off",
            barTexts(),
            barStep(BarChoice(BarItem.entries.toSet() - BarItem.MOOD, improve = false)),
        )
    }

    @Test
    fun barStepEverythingOffShowsTheHintWhole() {
        val hint = app.getString(ng.tshia.tiggidytaggidy.R.string.setup_bar_nothing)
        check("bar-nothing", barTexts() + hint, barStep(BarChoice(emptySet(), improve = false)))
    }

    @Test
    fun barStepNotSavedShowsTheNoteWhole() {
        val note = app.getString(ng.tshia.tiggidytaggidy.R.string.setup_mode_not_saved)
        check("bar-not-saved", barTexts() + note, barStep(allOn, notSaved = true))
    }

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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w412dp-h915dp-xhdpi")
class SetupStepsLayoutSpanishTest : SetupStepsLayoutTest("es")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "fr-w412dp-h915dp-xhdpi")
class SetupStepsLayoutFrenchTest : SetupStepsLayoutTest("fr")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w412dp-h915dp-xhdpi")
class SetupStepsLayoutItalianTest : SetupStepsLayoutTest("it")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "nl-w412dp-h915dp-xhdpi")
class SetupStepsLayoutDutchTest : SetupStepsLayoutTest("nl")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "pl-w412dp-h915dp-xhdpi")
class SetupStepsLayoutPolishTest : SetupStepsLayoutTest("pl")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "pt-w412dp-h915dp-xhdpi")
class SetupStepsLayoutPortugueseTest : SetupStepsLayoutTest("pt")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ro-w412dp-h915dp-xhdpi")
class SetupStepsLayoutRomanianTest : SetupStepsLayoutTest("ro")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "tr-w412dp-h915dp-xhdpi")
class SetupStepsLayoutTurkishTest : SetupStepsLayoutTest("tr")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "uk-w412dp-h915dp-xhdpi")
class SetupStepsLayoutUkrainianTest : SetupStepsLayoutTest("uk")
