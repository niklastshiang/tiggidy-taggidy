package ng.tshia.tiggidytaggidy.shell.list

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.pipeline.AlignmentService
import ng.tshia.tiggidytaggidy.shell.index.thumbnailFolder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ListWiringTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val folder = Files.createTempDirectory("thumbs").toFile()

    @Before
    fun initWorkManager() {
        // The controller reaches WorkManager; no other test class may have set it up first.
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
    }

    @After
    fun cleanUp() {
        folder.deleteRecursively()
    }

    @Test
    fun theControllerOnTheRealSystemBuildsAnEmptyListWithTheSetupNotices() {
        val controller =
            listController(app, CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined)
        controller.reload()
        val state = controller.state.value!!
        assertEquals(emptyList<SongGroup>(), state.newSongs)
        assertEquals(0, state.existing.summary.songs)
        assertTrue(state.notices.isNotEmpty())
    }

    @Test
    fun comingToTheFrontScansWithoutThePermissionAndStillBuilds() {
        shadowOf(app).denyPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        val controller =
            listController(app, CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined)
        controller.cameToFront()
        assertNotNull(controller.state.value)
    }

    @Test
    fun cancelSendsTheNotificationsCancelToTheService() {
        val controller =
            listController(app, CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined)
        controller.cancel()
        assertEquals(
            AlignmentService.ACTION_CANCEL,
            shadowOf(app).nextStartedService.action,
        )
    }

    @Test
    fun theViewModelHoldsTheController() {
        assertNotNull(ListViewModel(app).controller)
    }

    @Test
    fun theLoaderDecodesAThumbnailFileAndAnswersNullForAMissingOne() {
        val file = File(folder, "a.png")
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val loader = CacheThumbnailLoader(folder, Dispatchers.Unconfined)
        assertNotNull(runBlocking { loader.load("a.png") })
        assertNull(runBlocking { loader.load("missing.webp") })
    }

    @Test
    fun theLoaderOnTheRealCacheFolderReadsFromTheThumbnailFolder() {
        val real = thumbnailFolder(app)
        real.mkdirs()
        val file = File(real, "r.png")
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        try {
            assertNotNull(runBlocking { thumbnailLoader(app).load("r.png") })
        } finally {
            file.delete()
        }
    }
}
