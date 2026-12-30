package ng.tshia.tiggidytaggidy.shell.settings

import android.app.Application
import android.net.Uri
import androidx.work.NetworkType
import androidx.work.WorkManager
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.heldWorkManager
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.LrcChange
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.library.checkIntervalStore
import ng.tshia.tiggidytaggidy.library.undoStore
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.models.ModelDownloadScheduler
import ng.tshia.tiggidytaggidy.models.genreMoodStore
import ng.tshia.tiggidytaggidy.models.modelStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SettingsWiringTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val app: Application = RuntimeEnvironment.getApplication()

    private fun controller() =
        settingsController(app, CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined)

    @Test
    fun theFirstStateHasEverySwitchTheModelsAndTheRequirementsWithoutTheModelsStep() {
        val controller = controller()
        controller.reload()
        val state = controller.state.value!!
        assertEquals(BarItem.entries.size, state.bar.size)
        assertEquals(
            setOf(BarItem.ALBUM_ARTIST, BarItem.DISC_NUMBER, BarItem.LOUDNESS),
            state.bar.filterNot { it.on }.map { it.item }.toSet(),
        )
        assertEquals(
            listOf(ModelGroup.ALIGNER, ModelGroup.SEPARATION),
            state.models.map { it.group },
        )
        assertTrue(state.requirements.isNotEmpty())
        assertFalse(state.modelsConsented)
    }

    @Test
    fun aSwitchIsWrittenToTheRealPreferences() {
        val controller = controller()
        controller.setOnBar(BarItem.MOOD, false)
        assertFalse(settingsStore(app).isOnBar(BarItem.MOOD))
        controller.setGrouping(Grouping.MONTH)
        assertEquals(Grouping.MONTH, settingsStore(app).grouping)
        controller.setWorkOnExisting(false)
        assertFalse(settingsStore(app).workOnExisting)
        controller.setCheckLyrics(true)
        assertTrue(settingsStore(app).checkLyrics)
    }

    @Test
    fun theIntervalIsStoredAndThePeriodicRunScheduledAgain() {
        heldWorkManager(app)
        LibraryScheduler(WorkManager.getInstance(app)).start(CheckInterval.DEFAULT)
        controller().setInterval(CheckInterval.HOUR_12)
        assertEquals(CheckInterval.HOUR_12, checkIntervalStore(app).interval)
        val info =
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(LibraryScheduler.PERIODIC_WORK)
                .get()
                .single()
        assertEquals(TimeUnit.HOURS.toMillis(12), info.periodicityInfo!!.repeatIntervalMillis)
    }

    @Test
    fun downloadKeepsTheConsentAndSchedulesTheDownload() {
        heldWorkManager(app)
        val controller = controller()
        controller.download()
        assertTrue(modelStore(app).hasConsent)
        assertEquals(
            1,
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK)
                .get()
                .size,
        )
        assertTrue(controller.state.value!!.modelsConsented)
    }

    @Test
    fun deleteTakesTheConsentBackCancelsTheDownloadAndDownloadAsksAgain() {
        heldWorkManager(app)
        val controller = controller()
        controller.download()
        assertTrue(controller.state.value!!.modelsConsented)
        controller.deleteModels()
        assertFalse(modelStore(app).hasConsent)
        assertFalse(controller.state.value!!.modelsConsented)
        val work =
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK)
                .get()
        assertTrue(work.all { it.state == androidx.work.WorkInfo.State.CANCELLED })
        controller.download()
        assertTrue(modelStore(app).hasConsent)
        assertTrue(
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK)
                .get()
                .any { !it.state.isFinished },
        )
    }

    @Test
    fun deleteRemovesTheModelFilesAndTheStateShowsThemMissing() {
        heldWorkManager(app)
        val dir = File(app.filesDir, "models").also { it.mkdirs() }
        File(dir, "htd_16k.onnx").writeText("x")
        val controller = controller()
        controller.reload()
        val before = controller.state.value!!.models.single { it.group == ModelGroup.SEPARATION }
        assertEquals(ModelCondition.Ready, before.condition)
        controller.deleteModels()
        assertFalse(File(dir, "htd_16k.onnx").exists())
        val after = controller.state.value!!.models.single { it.group == ModelGroup.SEPARATION }
        assertEquals(ModelCondition.Missing, after.condition)
    }

    @Test
    fun theGenreMoodSectionIsListedWithItsOwnConsentAndJob() {
        heldWorkManager(app)
        val controller = controller()
        controller.reload()
        assertEquals(
            listOf(ModelGroup.MOOD, ModelGroup.GENRE),
            controller.state.value!!.genreMood.rows.map { it.group },
        )
        assertFalse(controller.state.value!!.genreMood.consented)

        controller.downloadGenreMood()
        assertTrue(genreMoodStore(app).hasConsent)
        assertFalse(modelStore(app).hasConsent)
        assertTrue(controller.state.value!!.genreMood.consented)
        assertFalse(controller.state.value!!.modelsConsented)
        val manager = WorkManager.getInstance(app)
        assertTrue(
            manager
                .getWorkInfosForUniqueWork(
                    ng.tshia.tiggidytaggidy.models.ModelGroup.GENRE_MOOD.workName,
                )
                .get()
                .any { !it.state.isFinished },
        )
        assertEquals(0, manager.getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK).get().size)
    }

    @Test
    fun deletingTheGenreMoodModelsLeavesTheLyricsModelsAndTheDecisionStays() {
        heldWorkManager(app)
        val dir = File(app.filesDir, "models").also { it.mkdirs() }
        File(dir, "htd_16k.onnx").writeText("x")
        File(dir, "discogs-maest-30s-pw-73e-ts-quantized.onnx").writeText("y")
        modelStore(app).consent()
        val controller = controller()
        controller.downloadGenreMood()
        controller.reload()
        assertTrue(controller.state.value!!.genreMood.onDisk)

        controller.deleteGenreMood()

        assertFalse(File(dir, "discogs-maest-30s-pw-73e-ts-quantized.onnx").exists())
        assertTrue(File(dir, "htd_16k.onnx").exists())
        assertTrue(modelStore(app).hasConsent)
        assertFalse(genreMoodStore(app).hasConsent)
        assertTrue(genreMoodStore(app).decided)
        val after = controller.state.value!!
        assertFalse(after.genreMood.consented)
        assertFalse(after.genreMood.onDisk)
        assertTrue(after.modelsConsented)
        assertTrue(after.modelsOnDisk)
        val work =
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(
                    ng.tshia.tiggidytaggidy.models.ModelGroup.GENRE_MOOD.workName,
                )
                .get()
        assertTrue(work.all { it.state == androidx.work.WorkInfo.State.CANCELLED })
    }

    @Test
    fun theUndoDataIsCountedAndDeletedWithItsParts() {
        heldWorkManager(app)
        val store = undoStore(app)
        val uri = Uri.parse("content://media/external/audio/media/7")
        store.recordLrc(uri, null, LrcChange.CREATED, null)
        val parts = File(app.filesDir, "undo").also { it.mkdirs() }
        File(parts, "left-over.part").writeText("12345")
        val controller = controller()
        controller.reload()
        assertEquals(1, controller.state.value!!.undoSteps)
        assertEquals(5L, controller.state.value!!.undoBytes)
        controller.deleteUndo()
        assertEquals(0, controller.state.value!!.undoSteps)
        assertEquals(0L, controller.state.value!!.undoBytes)
        assertEquals(emptyList<String>(), parts.list()!!.toList())
        assertNull(UndoSteps(QueueDatabase.shared(app)).newest(uri))
    }

    @Test
    fun theStateBuilderCarriesTheUndoFigures() {
        val input =
            SettingsInput(
                SettingsSnapshot(),
                CheckInterval.HOUR_1,
                emptyMap(),
                false,
                Manifest.PINNED,
                emptyList(),
                undoSteps = 3,
                undoBytes = 9,
            )
        assertEquals(3, buildSettingsState(input).undoSteps)
        assertEquals(9L, buildSettingsState(input).undoBytes)
    }

    @Test
    fun theViewModelHoldsTheController() {
        assertNotNull(SettingsViewModel(app).controller)
    }

    @Test
    fun theSwitchesForMobileDataAreStoredAndTheRunForTheLookupsFollowsThem() {
        val manager = heldWorkManager(app)
        fun network(): NetworkType =
            manager
                .getWorkInfosForUniqueWork(LibraryScheduler.LOOKUPS_WORK)
                .get()
                .single()
                .constraints
                .requiredNetworkType
        val controller = controller()
        controller.setLookupsMetered(true)
        assertTrue(settingsStore(app).lookupsMetered)
        assertTrue(controller.state.value!!.lookupsMetered)
        // Turning it starts no run.
        assertEquals(
            0,
            manager.getWorkInfosForUniqueWork(LibraryScheduler.LOOKUPS_WORK).get().size,
        )
        controller.setLookupsMetered(false)
        LibraryScheduler(manager).enqueueForLookups()
        assertEquals(NetworkType.UNMETERED, network())
        controller.setLookupsMetered(true)
        assertEquals(NetworkType.CONNECTED, network())
        controller.setLookupsMetered(false)
        // The other switch is for the owner's runs only, and this is none.
        controller.setManualMetered(true)
        assertTrue(settingsStore(app).manualMetered)
        assertEquals(NetworkType.UNMETERED, network())
    }
}
