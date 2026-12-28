package ng.tshia.tiggidytaggidy.shell.list

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.models.ModelDownloadScheduler
import ng.tshia.tiggidytaggidy.models.ModelGroup
import ng.tshia.tiggidytaggidy.models.genreMoodStore
import ng.tshia.tiggidytaggidy.models.modelStore
import ng.tshia.tiggidytaggidy.pipeline.AlignmentService
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.shell.index.thumbnailFolder
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ListWiringTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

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
    fun theSongsToCheckInTheRealMemoryCountAsWaitingForAlignment() {
        val song =
            Song(
                Uri.parse("content://media/external/audio/media/501"),
                "Music/",
                "check.mp3",
                "audio/mpeg",
                1_000L,
                1L,
            )
        val database = QueueDatabase.shared(app)
        SongQueue(database).enqueue("wiring-test", listOf(song), 1L)
        PipelineMemory(database)
            .rememberCheck(song.uri, FileStamp(1, 2, 3), listOf(TimedLine(1_000u, "la")))
        val controller =
            listController(app, CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined)
        controller.reload()
        assertEquals(1, controller.state.value!!.waitingForAlignment)
    }

    @Test
    fun aNewSongIsCountedAndKeptAsSeenInTheRealQueue() {
        val database = QueueDatabase.shared(app)
        val queue = SongQueue(database)
        val uri = Uri.parse("content://media/external/audio/media/701")
        queue.enqueue("wiring-test", emptyList(), 1L)
        queue.enqueue(
            "wiring-test",
            listOf(Song(uri, "Music/", "new.mp3", "audio/mpeg", 1_000L, 2L)),
            2L,
        )
        ng.tshia.tiggidytaggidy.shell.index
            .SongIndex(database)
            .put(ng.tshia.tiggidytaggidy.shell.TestRows.complete(701))
        val controller = controller()
        assertEquals(setOf(uri), controller.state.value!!.arrived)
        controller.watchSongs(true)
        assertEquals(emptySet<Uri>(), queue.unseen())
    }

    @Test
    fun theTopBarsQuestionListsTheLastRunsSongsFromTheRealStores() {
        val database = QueueDatabase.shared(app)
        val uris = (601..603).map { Uri.parse("content://media/external/audio/media/$it") }
        // 603 has a step but no row in the queue any more: its file is gone.
        SongQueue(database)
            .enqueue(
                "wiring-test",
                uris.take(2).mapIndexed { i, uri ->
                    Song(uri, "Music/", "file${601 + i}.mp3", "audio/mpeg", 1_000L, 1L)
                },
                1L,
            )
        val index = ng.tshia.tiggidytaggidy.shell.index.SongIndex(database)
        index.put(ng.tshia.tiggidytaggidy.shell.TestRows.complete(601).copy(title = "Zebra"))
        index.put(ng.tshia.tiggidytaggidy.shell.TestRows.complete(602).copy(title = "Apple"))
        val steps = ng.tshia.tiggidytaggidy.library.UndoSteps(database)
        val record =
            ng.tshia.tiggidytaggidy.library.ChangeRecord(
                listOf(
                    ng.tshia.tiggidytaggidy.library.ChangedItem(
                        ng.tshia.tiggidytaggidy.library.ChangeItem.YEAR,
                        null,
                        ng.tshia.tiggidytaggidy.library.ChangeValue.Number(1999),
                    ),
                ),
            )
        for (uri in uris) steps.add(uri, "p", null, run = 5, changes = record.toJson())
        val controller = controller()
        controller.askTakeBackLastRun()
        val accept = controller.state.value!!.accept
        assertEquals(TakeBackAsk(5, 3), accept.takeBack)
        assertEquals(listOf("Apple", "Zebra", null), accept.takeBackList.orEmpty().map { it.title })
        assertEquals(listOf(false, false, true), accept.takeBackList.orEmpty().map { it.gone })
    }

    private fun controller() =
        listController(app, CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined)

    private fun ListController.offer(): Long? {
        reload()
        return state.value!!.genreMoodOffer
    }

    @Test
    fun theGenreMoodOfferIsMadeOnTheRealSystemUntilItIsAnswered() {
        assertNotNull(controller().offer())
        assertFalse(genreMoodStore(app).decided)
    }

    @Test
    fun notNowEndsTheOfferForGoodAndTheSettingsKeepIt() {
        val first = controller()
        assertNotNull(first.offer())
        first.notNowGenreMood()
        assertNull(first.state.value!!.genreMoodOffer)
        assertTrue(genreMoodStore(app).decided)
        assertFalse(genreMoodStore(app).hasConsent)
        // a restart builds a new controller over the same preferences
        assertNull(controller().offer())
        assertEquals(
            0,
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(ModelGroup.GENRE_MOOD.workName)
                .get()
                .size,
        )
    }

    @Test
    fun acceptingGivesTheConsentAndStartsTheGenreMoodDownloadOnly() {
        val controller = controller()
        assertNotNull(controller.offer())
        controller.acceptGenreMood()
        assertTrue(genreMoodStore(app).hasConsent)
        assertFalse(modelStore(app).hasConsent)
        assertNull(controller.state.value!!.genreMoodOffer)
        val manager = WorkManager.getInstance(app)
        assertEquals(
            1,
            manager.getWorkInfosForUniqueWork(ModelGroup.GENRE_MOOD.workName).get().size,
        )
        assertEquals(0, manager.getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK).get().size)
        assertNull(controller().offer())
    }

    @Test
    fun aSetupThatAlreadyAskedLeavesNoOffer() {
        genreMoodStore(app).decide()
        assertNull(controller().offer())
    }

    @Test
    fun theLyricsConsentIsNoAnswerAboutTheGenreMoodModels() {
        modelStore(app).consent()
        assertNotNull(controller().offer())
    }

    @Test
    fun modelsThatAreOnThePhoneAreNotOffered() {
        val dir = File(app.filesDir, "models").also { it.mkdirs() }
        ModelGroup.GENRE_MOOD.manifest.files.forEach { File(dir, it.name).writeText("x") }
        assertNull(controller().offer())
    }

    @Test
    fun withoutSubgenreAndMoodOnTheBarThereIsNoOffer() {
        val settings = settingsStore(app)
        settings.setOnBar(ng.tshia.tiggidytaggidy.core.BarItem.SUBGENRE, false)
        settings.setOnBar(ng.tshia.tiggidytaggidy.core.BarItem.MOOD, false)
        assertNull(controller().offer())
        settings.setOnBar(ng.tshia.tiggidytaggidy.core.BarItem.MOOD, true)
        assertNotNull(controller().offer())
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
        val state = ListViewModel(app).controller.state
        // The first build runs on Dispatchers.IO. A test that ended before it left it to run in
        // the next test's Robolectric environment, and its exception failed that one (CI,
        // 2026-12-08: UncaughtExceptionsBeforeTest in SettingsAcoustIdRouteTest).
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
        while (state.value == null && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertNotNull(state.value)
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
