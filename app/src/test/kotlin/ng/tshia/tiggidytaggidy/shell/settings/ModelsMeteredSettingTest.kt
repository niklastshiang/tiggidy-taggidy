package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.work.NetworkType
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.models.ModelDownloadScheduler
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

/**
 * The switch "Download models on mobile data too" in the settings (SPEC-models-mobile): off until
 * the owner turns it on, on the pages of both groups, and what the pages say with it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class ModelsMeteredSettingTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val app = RuntimeEnvironment.getApplication()
    private val name = "Download models on mobile data too"
    private val off = "Off: The download waits for a network without a data limit."
    private val on = "On: The download may use a network with a data limit."

    private var state by mutableStateOf(everySetting())
    private var place by mutableStateOf(SettingsPlace.LYRICS)
    private val taps = mutableListOf<Boolean>()

    private fun show() {
        val actions =
            PageActions(
                modelsMetered = {
                    taps += it
                    state = state.copy(modelsMetered = it)
                },
            )
        compose.setContent {
            TiggidyTheme(darkTheme = false) { Column { PlaceContent(place, state, actions) } }
        }
    }

    @Test
    fun itIsOffAtFirstAndKept() {
        assertFalse(settingsStore(app).modelsMetered)
        assertFalse(settingsStore(app).snapshot().modelsMetered)
        settingsStore(app).modelsMetered = true
        assertTrue(settingsStore(app).snapshot().modelsMetered)
        assertFalse(settingsStore(app).snapshot().manualMetered)
    }

    @Test
    fun oneSwitchStandsOnThePagesOfBothGroups() {
        show()
        for (page in listOf(SettingsPlace.LYRICS, SettingsPlace.GENRE_MOOD)) {
            place = page
            state = everySetting()
            compose.waitForIdle()
            compose.onNodeWithText(off).assertExists()
            compose.onNodeWithText(name).performClick()
            compose.waitForIdle()
            compose.onNodeWithText(on).assertExists()
        }
        assertEquals(listOf(true, true), taps)
    }

    @Test
    fun theConsentOfEitherGroupSaysWhichNetworkItMeans() {
        state =
            everySetting()
                .copy(
                    models = lyricsModels(ModelCondition.Missing),
                    modelsConsented = false,
                    genreMood = ModelSection(rows = lyricsModels(ModelCondition.Missing)),
                    modelsMetered = true,
                )
        show()
        for (page in listOf(SettingsPlace.LYRICS, SettingsPlace.GENRE_MOOD)) {
            place = page
            compose.waitForIdle()
            compose.onAllNodesWithText("Download").onFirst().performClick()
            compose.waitForIdle()
            val said =
                if (page == SettingsPlace.LYRICS)
                    "The download starts as soon as there is a network."
                else "On mobile data too. You can delete the models at any time."
            compose.onNodeWithText(said, substring = true).assertExists()
            compose.onNodeWithText("usually Wi-Fi", substring = true).assertDoesNotExist()
            compose.onNodeWithText("Cancel").performClick()
        }
    }

    @Test
    fun aWaitingOrInterruptedModelSaysWhichNetworkItWaitsFor() {
        fun row(condition: ModelCondition, metered: Boolean) =
            ModelRow(ModelGroup.ALIGNER, 1_000_000L, condition, metered)
        show()
        val failed = ModelCondition.Failed("network")
        for ((row, text) in
            listOf(
                row(ModelCondition.Waiting, false) to "Waiting for a network without a data limit",
                row(ModelCondition.Waiting, true) to "Waiting for a network",
                row(failed, false) to "as soon as a network without a data limit is there.",
                row(failed, true) to "as soon as there is a network.",
            )) {
            state = everySetting().copy(models = listOf(row), modelsMetered = row.metered)
            compose.waitForIdle()
            compose.onNodeWithText(text, substring = true).assertExists()
            // The row and, while the switch is off, the line of the switch.
            compose
                .onAllNodesWithText("without a data limit", substring = true)
                .assertCountEquals(if (row.metered) 0 else 2)
        }
    }

    @Test
    fun theOwnersTapReachesTheWaitingDownload() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        val controller =
            settingsController(app, CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined)
        fun jobs() =
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK)
                .get()
        controller.setModelsMetered(true)
        assertTrue(settingsStore(app).modelsMetered)
        assertEquals("the switch starts no download", 0, jobs().size)
        controller.setModelsMetered(false)
        controller.download()
        assertEquals(NetworkType.UNMETERED, jobs().single().constraints.requiredNetworkType)
        controller.setModelsMetered(true)
        assertEquals(NetworkType.CONNECTED, jobs().single().constraints.requiredNetworkType)
        val shown = controller.state.value!!
        assertTrue(shown.modelsMetered)
        assertTrue((shown.models + shown.genreMood.rows).all { it.metered })
    }
}
