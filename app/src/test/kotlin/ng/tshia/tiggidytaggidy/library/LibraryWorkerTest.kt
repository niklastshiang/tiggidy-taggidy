package ng.tshia.tiggidytaggidy.library

import android.content.Context
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLog

private class NoSource(private val failing: () -> Boolean) : MediaSource {
    override fun volumes(): Set<String> =
        check(!failing()) { "media index failed" }.let { setOf("v") }

    override fun generation(volume: String) = 0L

    override fun rowsModifiedAbove(volume: String, generation: Long?) = emptyList<MediaRow>()
}

@RunWith(RobolectricTestRunner::class)
class LibraryWorkerTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "worker-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var queue: SongQueue
    private lateinit var manager: WorkManager
    private var permissions = PermissionState(Requirement.entries.associateWith { true }, false)
    private var plugged = true
    private var failing = false
    private var lastParams: WorkerParameters? = null

    @Before
    fun setUp() {
        db = QueueDatabase(context, name)
        queue = SongQueue(db)
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        manager = WorkManager.getInstance(context)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun build(vararg tags: String) =
        TestListenableWorkerBuilder<LibraryWorker>(context)
            .setTags(tags.toList())
            .setWorkerFactory(
                object : WorkerFactory() {
                    override fun createWorker(
                        appContext: Context,
                        workerClassName: String,
                        workerParameters: WorkerParameters,
                    ): ListenableWorker {
                        lastParams = workerParameters
                        return LibraryWorker(
                            appContext,
                            workerParameters,
                            {
                                LibraryRun(
                                    MediaIndex(NoSource { failing }, queue),
                                    queue,
                                    { true },
                                    { permissions },
                                    { plugged },
                                )
                            },
                            LibraryScheduler(manager),
                        )
                    }
                },
            )
            .build()

    private fun triggers() = manager.getWorkInfosForUniqueWork(LibraryScheduler.TRIGGER_WORK).get()

    @Test
    fun successForEveryOutcome() = runBlocking {
        assertEquals(ListenableWorker.Result.success(), build().doWork())
        plugged = false
        assertEquals(ListenableWorker.Result.success(), build().doWork())
        permissions = PermissionState(emptyMap(), false)
        assertEquals(ListenableWorker.Result.success(), build().doWork())
    }

    @Test
    fun triggerRunRegistersTheTriggerAgain() = runBlocking {
        assertEquals(0, triggers().size)
        val result = build(LibraryScheduler.TRIGGER_TAG).doWork()
        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(1, triggers().size)
    }

    @Test
    fun otherRunsRestoreAMissingTrigger() = runBlocking {
        build("something-else").doWork()
        assertEquals(1, triggers().size)
    }

    @Test
    fun aFailingRunStillSucceedsAndRegistersTheTriggerAgain() = runBlocking {
        failing = true
        val result = build(LibraryScheduler.TRIGGER_TAG).doWork()
        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(1, triggers().size)
        assertTrue(
            ShadowLog.getLogsForTag("TiggidyLibrary").any { it.msg.contains("media index failed") },
        )
    }

    @Test
    fun factoryBuildsTheWorkerAndNothingElse() {
        build()
        val params = lastParams!!
        val factory = LibraryWorkerFactory(context)
        val worker = factory.createWorker(context, LibraryWorker::class.java.name, params)
        assertTrue(worker is LibraryWorker)
        assertNull(factory.createWorker(context, "some.Other", params))
    }

    @Test
    fun factoryWorkerRunsWithTheRealDependencies() = runBlocking {
        // No permission is granted under Robolectric, so the real run pauses and touches nothing.
        val worker =
            TestListenableWorkerBuilder<LibraryWorker>(context)
                .setWorkerFactory(LibraryWorkerFactory(context))
                .build()
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertEquals(1, triggers().size)
    }
}
