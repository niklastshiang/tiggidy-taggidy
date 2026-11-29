package ng.tshia.tiggidytaggidy

import androidx.work.WorkManager
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.LibraryWorkerFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TiggidyApp::class)
class TiggidyAppTest {
    private val app = RuntimeEnvironment.getApplication() as TiggidyApp

    @Test
    fun startingTheAppSchedulesBothJobs() {
        val manager = WorkManager.getInstance(app)
        listOf(LibraryScheduler.TRIGGER_WORK, LibraryScheduler.PERIODIC_WORK).forEach {
            assertEquals(1, manager.getWorkInfosForUniqueWork(it).get().size)
        }
    }

    @Test
    fun workManagerUsesTheLibraryWorkerFactory() {
        assertTrue(app.workManagerConfiguration.workerFactory is LibraryWorkerFactory)
    }
}
