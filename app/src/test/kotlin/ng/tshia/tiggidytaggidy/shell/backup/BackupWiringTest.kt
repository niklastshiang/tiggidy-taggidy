package ng.tshia.tiggidytaggidy.shell.backup

import android.app.Application
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.backup.RestoreStep
import ng.tshia.tiggidytaggidy.backup.RestoreSteps
import ng.tshia.tiggidytaggidy.backup.StepKind
import ng.tshia.tiggidytaggidy.identify.acoustIdKeys
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.checkIntervalStore
import ng.tshia.tiggidytaggidy.shell.setup.setupStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Saving and restoring on the app's real stores and scheduler. */
@RunWith(RobolectricTestRunner::class)
class BackupWiringTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val app: Application = RuntimeEnvironment.getApplication()

    @Before
    fun workManager() = WorkManagerTestInitHelper.initializeTestWorkManager(app)

    private fun runs() =
        WorkManager.getInstance(app)
            .getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK)
            .get()
            .size

    @Test
    fun theDayOfTheLastBackupIsKept() {
        val sources = backupSources(app)
        assertNull(sources.saved())
        sources.keepSaved(5)
        assertEquals(5L, backupSources(app).saved())
        BackupStore(app).saved = null
        assertNull(sources.saved())
        assertEquals(BuildConfig.VERSION_NAME, "${sources.version}")
        assertTrue(sources.now() > 0)
    }

    @Test
    fun theKeyIsTheOneOfTheApp() {
        val sources = backupSources(app)
        assertFalse(sources.keyThere())
        acoustIdKeys(app).connected("not-a-real-key")
        assertTrue(sources.keyThere())
    }

    @Test
    fun beforeTheSetupIsOverNothingRuns() {
        val sources = backupSources(app)
        sources.startRun()
        assertEquals(emptyList<Any>(), sources.readAgain())
        assertEquals(0, runs())
        setupStore(app).finished = true
        sources.startRun()
        assertEquals(1, runs())
    }

    @Test
    fun aRestoredIntervalChangesThePeriodicRun() {
        val steps = RestoreSteps(QueueDatabase.shared(app))
        steps.add(RestoreStep(StepKind.PENDING, ""))
        steps.add(RestoreStep(StepKind.SETTING, "interval", "min_15", "week_1"))
        restoreOn(app).applySettings()
        assertEquals(CheckInterval.WEEK_1, checkIntervalStore(app).interval)
        val periodic =
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(LibraryScheduler.PERIODIC_WORK)
                .get()
        assertEquals(1, periodic.size)
    }

    @Test
    fun foldersThatCannotBeSettledStopNoRun() {
        var asked = 0
        settleRestoredFolders(app) {
            asked++
            error("the database is busy")
        }
        assertEquals(1, asked)
        settleRestoredFolders(app)
        assertNull(restoreOn(app).left())
    }

    @Test
    fun theViewModelHoldsTheController() {
        val model = BackupViewModel(app)
        assertEquals(BackupState(), model.controller.state.value)
    }
}
