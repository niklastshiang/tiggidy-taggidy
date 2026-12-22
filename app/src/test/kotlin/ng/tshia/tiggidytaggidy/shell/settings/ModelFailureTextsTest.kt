package ng.tshia.tiggidytaggidy.shell.settings

import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import java.io.File
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.models.HASH_MISMATCH
import ng.tshia.tiggidytaggidy.models.ModelProblem
import ng.tshia.tiggidytaggidy.models.NO_SPACE_REASON
import ng.tshia.tiggidytaggidy.shell.list.Notice
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.SetupStepScreen
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.setup.stepState
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A failed model download in the settings' row, in the setup's step and in the list's notice, with
 * real glyph widths (CLAUDE.md, layouts that depend on text widths; SPEC-changes-shown 19 and 22):
 * for each of the six groups the short reason and the next step show whole, the raw stored text and
 * the platform's words never do, and the button that the next step names is on the screen. Both
 * languages, at font scale 1.0 and 2.0; the pictures go to `app/build/pictures/app-shell-143/` for
 * the eye.
 */
abstract class ModelFailureCases(private val lang: String, private val scale: Float) {
    @get:Rule val compose = createComposeRule()

    private val app = RuntimeEnvironment.getApplication()
    private val res = app.resources

    @Before
    fun fontScale() {
        RuntimeEnvironment.setFontScale(scale)
    }

    /**
     * One stored text of each group; the last is a platform text of a release before the fixed
     * ones.
     */
    private val stored =
        listOf(
            ModelProblem.MISSING to "HTTP 404",
            ModelProblem.BUSY to "HTTP 503",
            ModelProblem.WRONG to HASH_MISMATCH,
            ModelProblem.INTERRUPTED to "incomplete",
            ModelProblem.NO_SPACE to NO_SPACE_REASON,
            ModelProblem.OTHER to "Unable to resolve host \"models.example.test\"",
        )

    private var reason by mutableStateOf(stored.first().second)
    private var set = false

    private fun short(group: ModelProblem) =
        res.getString(R.string.settings_model_failed, res.getString(group.reasonRes))

    private fun next(group: ModelProblem) = res.getString(group.nextRes)

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val _ = fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        return results.single()
    }

    private fun showOnce(content: @androidx.compose.runtime.Composable () -> Unit) {
        if (set) return
        set = true
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.testTag("screen").verticalScroll(rememberScrollState())) {
                        content()
                    }
                }
            }
        }
    }

    private fun whole(text: String) {
        val node = compose.onNode(hasText(text)).performScrollTo()
        node.assertIsDisplayed()
        val layout = node.layout()
        assertFalse("ellipsised: $text", layout.isLineEllipsized(layout.lineCount - 1))
        assertEquals("all of the text is laid out", text.length, layout.layoutInput.text.length)
        val bounds = node.getBoundsInRoot()
        assertTrue("$text starts left of the screen", bounds.left >= 0.dp)
        assertTrue("$text ends right of the screen", bounds.right <= 412.dp)
    }

    private fun noRaw(raw: String) {
        assertEquals(
            "the raw text is on the screen: $raw",
            0,
            compose.onAllNodes(hasText(raw, substring = true)).fetchSemanticsNodes().size,
        )
    }

    private fun picture(name: String) {
        val image = compose.onNodeWithTag("screen").captureToImage().asAndroidBitmap()
        val dir = File("build/pictures/app-shell-143").apply { mkdirs() }
        val suffix = if (scale > 1f) "-scale2" else ""
        File(dir, "$lang-$name$suffix.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(image.width > 0 && image.height > 50)
    }

    @Test
    fun theSettingsRowSaysTheShortReasonAndTheNextStepOfEveryGroup() {
        val size = Formatter.formatShortFileSize(app, 356_188_273L)
        showOnce {
            ModelRowView(
                ModelRow(ModelGroup.ALIGNER, 356_188_273L, ModelCondition.Failed(reason)),
                onDownload = {},
            )
        }
        for ((group, raw) in stored) {
            reason = raw
            compose.waitForIdle()
            whole(res.getString(R.string.settings_model_line, size, short(group)))
            whole(next(group))
            compose.onNodeWithText(res.getString(R.string.list_download)).assertIsDisplayed()
            noRaw(raw)
            picture("settings-" + group.name.lowercase())
        }
    }

    @Test
    fun theSetupStepSaysTheShortReasonAndTheNextStepOfEveryGroup() {
        showOnce {
            SetupStepScreen(
                stepState(
                    SetupStep.MODELS,
                    fix = Fix.DownloadModels(441_000_000L, true, true, failure = reason),
                ),
                onFix = {},
                onAdvance = {},
            )
        }
        for ((group, raw) in stored) {
            reason = raw
            compose.waitForIdle()
            whole(short(group) + ". " + next(group))
            compose.onNodeWithText(res.getString(R.string.setup_models_action)).assertIsDisplayed()
            noRaw(raw)
            picture("setup-" + group.name.lowercase())
        }
    }

    @Test
    fun theListNoticeSaysTheShortReasonAndTheNextStepAndOffersTheButton() {
        showOnce {
            Notice(
                StepStatus(
                    SetupStep.MODELS,
                    false,
                    Fix.DownloadModels(441_000_000L, true, true, failure = reason),
                ),
                waiting = 0,
                onFix = {},
            )
        }
        for ((group, raw) in stored) {
            reason = raw
            compose.waitForIdle()
            whole(short(group) + ". " + next(group))
            // The next step of a wrong file says "tap Download": the button is there, also while
            // the download is consented.
            compose.onNodeWithText(res.getString(R.string.list_download)).assertIsDisplayed()
            noRaw(raw)
            picture("notice-" + group.name.lowercase())
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class ModelFailureTextsEnglishTest : ModelFailureCases("en", 1f)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class ModelFailureTextsEnglishLargeTest : ModelFailureCases("en", 2f)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h915dp-xhdpi")
class ModelFailureTextsGermanTest : ModelFailureCases("de", 1f)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h915dp-xhdpi")
class ModelFailureTextsGermanLargeTest : ModelFailureCases("de", 2f)
