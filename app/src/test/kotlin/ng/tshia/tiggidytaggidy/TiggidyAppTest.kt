package ng.tshia.tiggidytaggidy

import android.net.Uri
import androidx.work.WorkManager
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.backup.RestoreStep
import ng.tshia.tiggidytaggidy.backup.RestoreSteps
import ng.tshia.tiggidytaggidy.backup.StepKind
import ng.tshia.tiggidytaggidy.library.ChangeItem
import ng.tshia.tiggidytaggidy.library.ChangeRecord
import ng.tshia.tiggidytaggidy.library.ChangeValue
import ng.tshia.tiggidytaggidy.library.ChangedItem
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.library.WrapCounts
import ng.tshia.tiggidytaggidy.library.WrapKind
import ng.tshia.tiggidytaggidy.library.restoreInterruptedWrites
import ng.tshia.tiggidytaggidy.models.ModelDownloadScheduler
import ng.tshia.tiggidytaggidy.models.modelStore
import ng.tshia.tiggidytaggidy.shell.settings.Grouping
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.shell.wrapup.WrapUpScheduler
import ng.tshia.tiggidytaggidy.update.UpdateScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TiggidyApp::class)
class TiggidyAppTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val app = RuntimeEnvironment.getApplication() as TiggidyApp

    @Test
    fun startingTheAppSchedulesBothJobs() {
        val manager = WorkManager.getInstance(app)
        listOf(LibraryScheduler.TRIGGER_WORK, LibraryScheduler.PERIODIC_WORK).forEach {
            assertEquals(1, manager.getWorkInfosForUniqueWork(it).get().size)
        }
    }

    @Test
    fun theStartOfTheAppAsksForOneCatchUpRunWithoutATriggerOrANetworkAndKeepsTheTime() {
        // library-43: the app's own start, the one call of TiggidyApp.onCreate. The call runs off
        // the main thread: the test waits for its end.
        runBlocking { app.catchUpJob.join() }
        val infos =
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK)
                .get()
        val info = infos.single()
        assertTrue(LibraryScheduler.FOLLOW_UP_TAG in info.tags)
        assertTrue(LibraryScheduler.MANUAL_TAG !in info.tags)
        assertTrue(info.constraints.contentUriTriggers.isEmpty())
        assertEquals(androidx.work.NetworkType.NOT_REQUIRED, info.constraints.requiredNetworkType)
        assertTrue(
            app.getSharedPreferences("catch_up", android.content.Context.MODE_PRIVATE)
                .getLong("last_asked", 0L) > 0L,
        )
    }

    @Test
    fun theStartOfTheAppRemovesTheOldModelAndAsksForTheMissingOne() {
        val models = File(app.filesDir, "models").apply { mkdirs() }
        val store = modelStore(app)
        runBlocking { app.modelsJob.join() }
        val jobs = {
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK)
                .get()
        }
        assertEquals(0, jobs().size)
        File(models, "htdemucs.onnx").writeText("x")
        store.consent()
        try {
            app.onCreate()
            runBlocking { app.modelsJob.join() }
            assertEquals(emptyList<String>(), models.list().orEmpty().toList())
            assertEquals(1, jobs().size)
        } finally {
            runBlocking {
                app.catchUpJob.join()
                app.updatesJob.join()
            }
            store.delete()
        }
    }

    @Test
    fun theStartOfTheAppEndsADailyUpdateJobTheSwitchDoesNotWant() {
        runBlocking { app.updatesJob.join() }
        val scheduler = UpdateScheduler(WorkManager.getInstance(app))
        val states = {
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWork(UpdateScheduler.DAILY)
                .get()
                .map { it.state.isFinished }
        }
        assertEquals(emptyList<Boolean>(), states())
        scheduler.follow(true)
        assertEquals(listOf(false), states())
        app.onCreate()
        runBlocking {
            app.catchUpJob.join()
            app.modelsJob.join()
            app.updatesJob.join()
        }
        assertEquals(listOf(true), states())
    }

    @Test
    fun aFailureOfTheResumeOfAnUnfinishedAcceptAllRunDoesNotTakeTheStartDown() {
        // The one call of onCreate that had no guard: WorkManager or the run's files may throw.
        var asked = 0
        app.resumeRun = {
            asked++
            throw IllegalStateException("WorkManager is not there")
        }
        try {
            app.onCreate()
        } finally {
            // The start's own background work, begun again by the second call, is waited for.
            runBlocking {
                app.catchUpJob.join()
                app.modelsJob.join()
                app.updatesJob.join()
            }
        }
        assertEquals(1, asked)
    }

    @Test
    fun theStartFinishesTheSettingsOfARestoreThatADyingProcessLeftBehind() {
        runBlocking { app.catchUpJob.join() }
        val steps = RestoreSteps(QueueDatabase.shared(app))
        steps.add(RestoreStep(StepKind.PENDING, ""))
        steps.add(RestoreStep(StepKind.SETTING, "grouping", "week", "month"))
        app.onCreate()
        runBlocking {
            app.catchUpJob.join()
            app.modelsJob.join()
            app.updatesJob.join()
        }
        assertEquals(Grouping.MONTH, settingsStore(app).grouping)
        assertEquals(emptyList<RestoreStep>(), steps.all(StepKind.PENDING))
    }

    @Test
    fun workManagerUsesTheAppsWorkerFactory() {
        assertTrue(app.workManagerConfiguration.workerFactory is TiggidyWorkerFactory)
    }

    @Test
    fun theUnfinishedWritesOfAnEarlierProcessAreHandledByTheOneFunctionTheStartsCall() {
        // A row and a copy of a song the media store does not hold, while it holds five other
        // songs the app knows (it is known to be gone): both go.
        val rows = SafetyRows(QueueDatabase.shared(app))
        val folder = File(app.filesDir, "safety").apply { mkdirs() }
        File(folder, "x.copy").writeText("bytes")
        rows.begin(
            Uri.parse("content://media/external/audio/media/404"),
            "x.copy",
            FileStamp(5, 1, 1),
        )

        // Without the read permission the media store answers nothing for any song: all stays.
        runBlocking { restoreInterruptedWrites(app) }
        assertEquals(1, rows.writing().size)
        assertEquals(listOf("x.copy"), folder.list().orEmpty().toList())

        org.robolectric.Shadows.shadowOf(app)
            .grantPermissions(android.Manifest.permission.READ_MEDIA_AUDIO)
        org.robolectric.Robolectric.setupContentProvider(
                ng.tshia.tiggidytaggidy.library.FakeFileProvider::class.java,
                "media",
            )
            .idRows = (1L..5L).toList()
        // Five other songs the app knows on the volume, all held by the store (the queue, as in
        // production); the one of the row is not.
        ng.tshia.tiggidytaggidy.library
            .SongQueue(QueueDatabase.shared(app))
            .enqueue(
                "external",
                (1..5).map {
                    ng.tshia.tiggidytaggidy.library.Song(
                        Uri.parse("content://media/external/audio/media/$it"),
                        "Music/",
                        "s$it.mp3",
                        "audio/mpeg",
                        1,
                        1,
                    )
                },
                1,
            )
        runBlocking { restoreInterruptedWrites(app) }

        assertEquals(emptyList<Any>(), rows.writing())
        assertEquals(emptyList<String>(), folder.list().orEmpty().toList())
        // And again: nothing to do.
        runBlocking { restoreInterruptedWrites(app) }
    }

    @Test
    fun theStartAsksForTheJobOfTheWrapUpAndCountsWhatWasImprovedBefore() {
        // SPEC-wrap-up 5 and 15.
        runBlocking { app.catchUpJob.join() }
        val db = QueueDatabase.shared(app)
        val cover = ChangedItem(ChangeItem.COVER, null, ChangeValue.Text("x"))
        UndoSteps(db)
            .add(
                Uri.parse("content://media/external/audio/media/1"),
                null,
                null,
                changes = ChangeRecord(listOf(cover)).toJson(),
            )
        db.writableDatabase.apply {
            execSQL("DROP TABLE wrap_counts")
            execSQL("DROP TABLE wrap_share")
            WrapCounts.create(this)
        }
        app.onCreate()
        runBlocking {
            app.catchUpJob.join()
            app.modelsJob.join()
        }
        val today = LocalDate.now()
        assertEquals(
            mapOf(WrapKind.COVER to 1),
            WrapCounts(db).between(today.minusDays(1), today.plusDays(2)),
        )
        val jobs =
            WorkManager.getInstance(app).getWorkInfosForUniqueWork(WrapUpScheduler.WORK).get()
        assertEquals(1, jobs.size)
    }
}
