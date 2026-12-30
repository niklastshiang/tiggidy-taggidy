package ng.tshia.tiggidytaggidy.shell.setup

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.work.NetworkType
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.models.ModelDownloadScheduler
import ng.tshia.tiggidytaggidy.models.ModelGroup
import ng.tshia.tiggidytaggidy.models.modelStore
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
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

/** The switch "Download models on mobile data too" in the model steps (SPEC-models-mobile). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class SetupModelsMeteredTest {
    @get:Rule val compose = createComposeRule()

    private val app = RuntimeEnvironment.getApplication()
    private val taps = mutableListOf<Boolean>()

    private fun show(step: SetupStep, metered: Boolean = false, met: Boolean = false) {
        val fix = Fix.DownloadModels(382_000_000L, wifiOnly = !metered, consented = false)
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SetupStepScreen(
                    stepState(step, met = met, fix = fix),
                    onFix = {},
                    onAdvance = {},
                    onSelectModelsMetered = { taps += it },
                )
            }
        }
    }

    @Test
    fun itIsOffAndATapIsReported() {
        show(SetupStep.MODELS)
        compose.onNode(isToggleable()).assertIsOff().performClick()
        assertEquals(listOf(true), taps)
        compose.onNodeWithText("usually Wi-Fi", substring = true).assertExists()
    }

    @Test
    fun turnedOnTheStepSaysSo() {
        show(SetupStep.GENRE_MOOD_MODELS, metered = true)
        compose.onNode(isToggleable()).assertIsOn()
        compose.onNodeWithText("on mobile data too.", substring = true).assertExists()
        compose.onNodeWithText("usually Wi-Fi", substring = true).assertDoesNotExist()
    }

    @Test
    fun withTheModelsThereIsNoSwitch() {
        show(SetupStep.MODELS, met = true)
        compose.onNode(isToggleable()).assertDoesNotExist()
    }

    @Test
    fun anotherStepHasNoSwitch() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SetupStepScreen(stepState(SetupStep.BATTERY), onFix = {}, onAdvance = {})
            }
        }
        compose.onNode(isToggleable()).assertDoesNotExist()
    }

    /** The switch's line shows whole above the state line, without scrolling. */
    private fun assertSwitchFits() {
        show(SetupStep.MODELS)
        val line = app.getString(R.string.settings_models_metered_off)
        val node = compose.onNodeWithText(line, useUnmergedTree = true)
        val results = mutableListOf<TextLayoutResult>()
        val _ =
            node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        val layout = results.single()
        assertFalse("\"$line\" is cut", layout.isLineEllipsized(layout.lineCount - 1))
        val bounds = node.getBoundsInRoot()
        val state =
            compose.onNodeWithText(app.getString(R.string.setup_models_state_off)).getBoundsInRoot()
        assertTrue("the switch ends at $bounds, the state is at $state", bounds.bottom <= state.top)
        assertTrue("the switch has its height: $bounds", bounds.bottom > bounds.top)
    }

    @Test fun theSwitchFitsInEnglish() = assertSwitchFits()

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun theSwitchFitsInGerman() = assertSwitchFits()

    @Test
    @Config(qualifiers = "uk-w412dp-h915dp-xhdpi")
    fun theSwitchFitsInUkrainian() = assertSwitchFits()

    @Test
    fun theFlowStoresItAtOnceGivesNoConsentAndTheDownloadUsesIt() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        fun jobs() =
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK)
                .get()
        val flow = setupFlow(app).also { it.beginWithout() }
        runBlocking { flow.setModelsMetered(true) }
        assertTrue(settingsStore(app).modelsMetered)
        assertFalse(modelStore(app).hasConsent)
        assertEquals(0, jobs().size)
        val models =
            (flow.current.value as SetupState.AtStep).statuses.filter {
                it.fix is Fix.DownloadModels
            }
        assertEquals(2, models.size)
        assertTrue(models.none { (it.fix as Fix.DownloadModels).wifiOnly })

        flow.consent(ModelGroup.LYRICS)
        assertEquals(NetworkType.CONNECTED, jobs().single().constraints.requiredNetworkType)
        runBlocking { flow.setModelsMetered(false) }
        assertEquals(NetworkType.UNMETERED, jobs().single().constraints.requiredNetworkType)
    }
}
