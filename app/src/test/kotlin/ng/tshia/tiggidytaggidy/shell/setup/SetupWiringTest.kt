package ng.tshia.tiggidytaggidy.shell.setup

import android.Manifest
import android.app.Application
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.models.ModelDownloadScheduler
import ng.tshia.tiggidytaggidy.models.modelStore
import ng.tshia.tiggidytaggidy.shell.index.ScanResult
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
        val state = setupFlow(app).current.value
        assertTrue(state is SetupState.AtStep)
        assertEquals(SetupStep.READ_MEDIA_AUDIO, (state as SetupState.AtStep).current.step)
    }

    @Test
    fun theViewModelHoldsTheFlow() {
        assertTrue(SetupViewModel(app).flow.current.value is SetupState.AtStep)
    }

    @Test
    fun theConsentIsKeptAndSchedulesTheDownload() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        assertFalse(modelStore(app).hasConsent)
        setupFlow(app).consent()
        assertTrue(modelStore(app).hasConsent)
        val work =
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK)
                .get()
        assertEquals(1, work.size)
    }

    @Test
    fun theFirstScanStopsWithoutThePermissions() {
        shadowOf(app).denyPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        val scan = firstScan(app)
        assertEquals(null, scan.progress.value)
        assertEquals(ScanResult.PERMISSION_MISSING, runBlocking { scan.run() })
    }
}
