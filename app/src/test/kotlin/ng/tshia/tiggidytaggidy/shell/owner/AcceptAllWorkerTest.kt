package ng.tshia.tiggidytaggidy.shell.owner

import android.content.Context
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.File
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.UndoSteps
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The work that carries the run (library-32): it restores unfinished writes first, runs the run
 * and, when its budget ran out, asks for its own continuation; the work asks for no network and no
 * charger, is one at a time, and is started again at the app's start while a run is unfinished.
 */
@RunWith(RobolectricTestRunner::class)
class AcceptAllWorkerTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var manager: WorkManager

    /** What WorkManager started under any name: the work itself is not run here. */
    private val started = mutableListOf<String>()

    @Before
    fun setUp() {
        val factory =
            object : WorkerFactory() {
                override fun createWorker(
                    appContext: Context,
                    workerClassName: String,
                    workerParameters: WorkerParameters,
                ): ListenableWorker =
                    object : androidx.work.Worker(appContext, workerParameters) {
                        override fun doWork(): Result {
                            started += workerClassName
                            return Result.success()
                        }
                    }
            }
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder()
                .setExecutor(SynchronousExecutor())
                .setWorkerFactory(factory)
                .build(),
        )
        manager = WorkManager.getInstance(context)
    }

    @After
    fun tearDown() {
        File(context.filesDir, "accept-all").deleteRecursively()
    }

    private fun infos() = manager.getWorkInfosForUniqueWork(AcceptAllScheduler.WORK).get()

    private fun build(
        events: MutableList<String>,
        ran: () -> Ran,
        restore: suspend () -> Unit = { events += "restore" },
    ) =
        TestListenableWorkerBuilder<AcceptAllWorker>(context)
            .setWorkerFactory(
                object : WorkerFactory() {
                    override fun createWorker(
                        appContext: Context,
                        workerClassName: String,
                        workerParameters: WorkerParameters,
                    ): ListenableWorker =
                        AcceptAllWorker(
                            appContext,
                            workerParameters,
                            { FakeRun(ran, events) },
                            AcceptAllScheduler(manager),
                            restore,
                        )
                },
            )
            .build()

    /** A run that answers what it is told. */
    private class FakeRun(val ran: () -> Ran, val events: MutableList<String>) : AcceptAllRunner {
        override suspend fun run(): Ran {
            events += "run"
            return ran()
        }
    }

    @Test
    fun theUnfinishedWritesAreRestoredBeforeTheRunAndAnEndedRunSucceedsWithoutAContinuation() {
        val events = mutableListOf<String>()
        val result = runBlocking { build(events, { Ran.Ended(AcceptAllEnd.DONE) }).doWork() }
        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(listOf("restore", "run"), events)
        assertEquals(emptyList<String>(), started)
    }

    @Test
    fun aRunThatRanOutOfBudgetAsksForItsContinuation() {
        val events = mutableListOf<String>()
        val result = runBlocking { build(events, { Ran.MoreToDo }).doWork() }
        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(listOf(AcceptAllWorker::class.java.name), started)
    }

    @Test
    fun aRestoreThatFailsDoesNotStopTheRun() {
        val events = mutableListOf<String>()
        val result = runBlocking {
            build(events, { Ran.NoRun }, { error("no grant") }).doWork()
        }
        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(listOf("run"), events)
    }

    @Test
    fun theWorkNeedsNeitherNetworkNorChargerNorAFullBattery() {
        AcceptAllScheduler(manager).enqueue()
        val info = infos().first()
        assertEquals(NetworkType.NOT_REQUIRED, info.constraints.requiredNetworkType)
        assertFalse(info.constraints.requiresCharging())
        assertFalse(info.constraints.requiresBatteryNotLow())
        assertFalse(info.constraints.requiresStorageNotLow())
        assertTrue(AcceptAllScheduler.TAG in info.tags)
        assertEquals(listOf(AcceptAllWorker::class.java.name), started)
    }

    @Test
    fun theAppsStartTakesUpARunThatWasNotFinishedAndNoneElse() {
        resumeAcceptAll(context)
        assertEquals(emptyList<String>(), started)
        val db = QueueDatabase.shared(context)
        val store = acceptAllStore(context)
        val plan =
            AcceptAllPlan(
                listOf(
                    PlannedSong(
                        ng.tshia.tiggidytaggidy.shell.TestRows.uri(1),
                        ng.tshia.tiggidytaggidy.shell.TestRows.stamp,
                        mapOf(SuggestionItem.ALBUM to "h"),
                    ),
                ),
                0,
            )
        assertTrue(store.begin(plan, UndoSteps(db).reserveRun(), 1))
        assertTrue(acceptAllAtWork(context))
        assertEquals(emptyList<String>(), started)
        resumeAcceptAll(context)
        assertEquals(listOf(AcceptAllWorker::class.java.name), started)
        store.end(AcceptAllEnd.CANCELLED)
        assertFalse(acceptAllAtWork(context))
    }

    @Test
    fun aTapOnAnUnfinishedRunWithNoWorkQueuedResumesItInsteadOfAnsweringAlreadyRunningForEver() {
        val store = acceptAllStore(context)
        val plan =
            AcceptAllPlan(
                listOf(
                    PlannedSong(
                        ng.tshia.tiggidytaggidy.shell.TestRows.uri(1),
                        ng.tshia.tiggidytaggidy.shell.TestRows.stamp,
                        mapOf(SuggestionItem.ALBUM to "h"),
                    ),
                ),
                0,
            )
        assertTrue(store.begin(plan, UndoSteps(QueueDatabase.shared(context)).reserveRun(), 1))
        assertEquals(emptyList<String>(), started)
        assertEquals(Started.AlreadyRunning, startAcceptAll(context, plan))
        assertEquals(listOf(AcceptAllWorker::class.java.name), started)
        store.endAnyway(AcceptAllEnd.CANCELLED)
    }
}
