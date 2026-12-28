package ng.tshia.tiggidytaggidy.shell.setup

import android.Manifest
import android.app.Application
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.models.ModelDownloadScheduler
import ng.tshia.tiggidytaggidy.models.ModelGroup
import ng.tshia.tiggidytaggidy.models.genreMoodStore
import ng.tshia.tiggidytaggidy.models.modelStore
import ng.tshia.tiggidytaggidy.shell.index.ScanResult
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SetupWiringTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    @Test
    fun theFlowOnTheRealSystemStartsAtTheFirstStep() {
        val flow = setupFlow(app)
        assertEquals(SetupState.Welcome, flow.current.value)
        flow.beginWithout()
        val state = flow.current.value
        assertTrue(state is SetupState.AtStep)
        assertEquals(SetupStep.READ_MEDIA_AUDIO, (state as SetupState.AtStep).current.step)
    }

    @Test
    fun theViewModelHoldsTheFlow() {
        assertEquals(SetupState.Welcome, SetupViewModel(app).flow.current.value)
    }

    @Test
    fun theConsentIsKeptAndSchedulesTheDownload() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        assertFalse(modelStore(app).hasConsent)
        setupFlow(app).consent(ModelGroup.LYRICS)
        assertTrue(modelStore(app).hasConsent)
        val work =
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK)
                .get()
        assertEquals(1, work.size)
    }

    @Test
    fun theGenreMoodConsentIsItsOwnAndSchedulesItsOwnJob() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        setupFlow(app).consent(ModelGroup.GENRE_MOOD)
        assertTrue(genreMoodStore(app).hasConsent)
        assertFalse(modelStore(app).hasConsent)
        val manager = WorkManager.getInstance(app)
        assertEquals(
            1,
            manager.getWorkInfosForUniqueWork(ModelGroup.GENRE_MOOD.workName).get().size,
        )
        assertEquals(0, manager.getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK).get().size)
    }

    @Test
    fun skippingTheGenreMoodStepIsKeptAsADecisionWithoutConsent() {
        val flow = setupFlow(app).also { it.beginWithout() }
        runBlocking {
            repeat(SetupStep.entries.size - 1) {
                when ((flow.current.value as SetupState.AtStep).current.step) {
                    SetupStep.WRITE_MODE -> flow.confirmMode()
                    SetupStep.BAR -> flow.confirmBar()
                    else -> flow.advance()
                }
            }
        }
        assertFalse(genreMoodStore(app).decided)
        runBlocking { flow.advance() }
        assertTrue(genreMoodStore(app).decided)
        assertFalse(genreMoodStore(app).hasConsent)
        assertFalse(modelStore(app).decided)
    }

    @Test
    fun theBarStepStoresThroughTheSettingsStoreAndTheSetupStore() {
        val flow = setupFlow(app).also { it.beginWithout() }
        assertEquals(BarChoice.DEFAULT, flow.chosenBar.value)
        runBlocking {
            while ((flow.current.value as SetupState.AtStep).current.step != SetupStep.BAR) {
                if (
                    (flow.current.value as SetupState.AtStep).current.step == SetupStep.WRITE_MODE
                ) {
                    flow.confirmMode()
                } else {
                    flow.advance()
                }
            }
        }
        assertFalse(setupStore(app).barChosen)
        flow.selectBar(BarItem.MOOD, false)
        flow.selectBar(BarItem.COVER, false)
        // A tap alone stores nothing.
        assertTrue(settingsStore(app).isOnBar(BarItem.MOOD))
        runBlocking { flow.confirmBar() }
        val settings = settingsStore(app)
        assertFalse(settings.isOnBar(BarItem.MOOD))
        assertFalse(settings.coverFill)
        assertTrue(settings.coverImprove)
        assertTrue(setupStore(app).barChosen)
        assertTrue(readSetupFacts(app).barChosen)
        assertFalse(BarItem.MOOD in readSetupFacts(app).bar)
        // A flow built later opens with what the owner chose.
        val later = setupFlow(app)
        assertEquals(flow.chosenBar.value, later.chosenBar.value)
    }

    @Test
    fun theFirstScanStopsWithoutThePermissions() {
        shadowOf(app).denyPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        val scan = firstScan(app)
        assertEquals(null, scan.progress.value)
        assertEquals(ScanResult.PERMISSION_MISSING, runBlocking { scan.run() })
    }
}
