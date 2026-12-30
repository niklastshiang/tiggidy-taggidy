package ng.tshia.tiggidytaggidy.models

import android.content.Context
import androidx.work.Configuration
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private val BYTES = ByteArray(300_000) { (it % 251).toByte() }

private val ONE_FILE =
    Manifest(
        "https://example.invalid/m",
        listOf(
            ModelFile(
                "one.bin",
                BYTES.size.toLong(),
                MessageDigest.getInstance("SHA-256").digest(BYTES).joinToString("") {
                    "%02x".format(it)
                },
            ),
        ),
    )

/** The owner's switch "Download models on mobile data too" and the jobs (SPEC-models-mobile). */
@RunWith(RobolectricTestRunner::class)
class ModelsOnMobileDataTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val dir = File(context.filesDir, "mobile-models")
    private val prefs = context.getSharedPreferences("mobile-test", Context.MODE_PRIVATE)
    private lateinit var store: ModelStore
    private lateinit var manager: WorkManager
    private var on = false
    private val asked = mutableListOf<Long>()

    private val source = ModelSource { _, fromByte ->
        asked += fromByte
        val from = fromByte.toInt()
        Download(
            ByteArrayInputStream(BYTES, from, BYTES.size - from),
            if (from > 0) 206 else 200,
            BYTES.size.toLong(),
        )
    }

    private val scheduler
        get() = ModelDownloadScheduler(manager, store) { on }

    @Before
    fun setUp() {
        dir.deleteRecursively()
        store = ModelStore(dir, prefs, ONE_FILE)
        store.consent()
        start(Configuration.Builder())
    }

    private fun start(configuration: Configuration.Builder) {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            configuration.setExecutor(SynchronousExecutor()).build(),
        )
        manager = WorkManager.getInstance(context)
    }

    @After
    fun cleanUp() {
        manager.cancelAllWork().result.get()
        dir.deleteRecursively()
        File(context.filesDir, "models").deleteRecursively()
    }

    private fun job(group: ModelGroup = ModelGroup.LYRICS) =
        manager.getWorkInfosForUniqueWork(group.workName).get().single()

    private val WorkInfo.network
        get() = constraints.requiredNetworkType

    @Test
    fun theSwitchDecidesWhichNetworkADownloadAsksFor() {
        assertTrue(scheduler.enqueue())
        assertEquals(NetworkType.UNMETERED, job().network)
        scheduler.cancel()
        on = true
        assertTrue(scheduler.enqueue())
        val waiting =
            manager.getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK).get().single {
                !it.state.isFinished
            }
        assertEquals(NetworkType.CONNECTED, waiting.network)
    }

    @Test
    fun aWaitingDownloadFollowsTheSwitchBothWaysAndStaysTheSameJob() {
        scheduler.enqueue()
        val before = job()
        on = true
        scheduler.followSwitch()
        assertEquals(before.id, job().id)
        assertEquals(WorkInfo.State.ENQUEUED, job().state)
        assertEquals(NetworkType.CONNECTED, job().network)
        on = false
        scheduler.followSwitch()
        assertEquals(before.id, job().id)
        assertEquals(NetworkType.UNMETERED, job().network)
    }

    @Test
    fun withoutADownloadTheSwitchStartsNone() {
        on = true
        scheduler.followSwitch()
        assertEquals(
            0,
            manager.getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK).get().size,
        )
        on = false
        scheduler.enqueue()
        scheduler.cancel()
        on = true
        scheduler.followSwitch()
        assertEquals(WorkInfo.State.CANCELLED, job().state)
    }

    /** A download that waits for [gate], in place of the real one. */
    private class Held(
        context: Context,
        params: WorkerParameters,
        private val gate: CompletableDeferred<Unit>,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            gate.await()
            return Result.success()
        }
    }

    private fun awaitState(state: WorkInfo.State) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (job().state != state) {
            check(System.nanoTime() < deadline) { "the download stayed ${job().state}" }
            Thread.sleep(5)
        }
    }

    @Test
    fun aRunningDownloadIsNotReplacedByASecondOne() {
        val gate = CompletableDeferred<Unit>()
        start(
            Configuration.Builder()
                .setWorkerFactory(
                    object : WorkerFactory() {
                        override fun createWorker(
                            appContext: Context,
                            workerClassName: String,
                            workerParameters: WorkerParameters,
                        ): ListenableWorker = Held(appContext, workerParameters, gate)
                    },
                ),
        )
        on = true
        scheduler.enqueue()
        val id = job().id
        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(id)
        awaitState(WorkInfo.State.RUNNING)
        on = false
        scheduler.followSwitch()
        assertEquals(id, job().id)
        assertEquals(WorkInfo.State.RUNNING, job().state)
        // What its next attempt waits for.
        assertEquals(NetworkType.UNMETERED, job().network)
        gate.complete(Unit)
        awaitState(WorkInfo.State.SUCCEEDED)
    }

    private fun worker(asksSwitch: Boolean, mayGoOn: () -> Boolean): ModelDownloadWorker =
        TestListenableWorkerBuilder<ModelDownloadWorker>(context)
            .setInputData(workDataOf(ASKS_SWITCH_KEY to asksSwitch))
            .setWorkerFactory(
                object : WorkerFactory() {
                    override fun createWorker(
                        appContext: Context,
                        workerClassName: String,
                        workerParameters: WorkerParameters,
                    ): ListenableWorker =
                        ModelDownloadWorker(appContext, workerParameters, store, source, mayGoOn)
                },
            )
            .build()

    @Test
    fun turnedOffInTheMiddleTheDownloadStopsKeepsWhatItHasAndGoesOnLater() = runBlocking {
        var questions = 0
        // Before the first request, at the start of the file, after the first piece: then off.
        val stopped = worker(asksSwitch = true) { ++questions <= 3 }
        assertEquals(ListenableWorker.Result.retry(), stopped.doWork())
        val state = store.state().getValue("one.bin")
        assertTrue("$state", state is FileState.Partial && state.bytes in 1 until BYTES.size)

        val later = worker(asksSwitch = false) { false }
        assertEquals(ListenableWorker.Result.success(), later.doWork())
        assertEquals(FileState.Ready, store.state().getValue("one.bin"))
        assertEquals(0L, asked[0])
        assertTrue("the rest only: $asked", asked[1] > 0)
    }

    @Test
    fun withTheSwitchOffNotEvenTheFirstRequestIsMade() = runBlocking {
        assertEquals(
            ListenableWorker.Result.retry(),
            worker(asksSwitch = true) { false }.doWork(),
        )
        assertTrue(asked.isEmpty())
        assertEquals(FileState.Missing, store.state().getValue("one.bin"))
    }

    /** The app's own worker, on Robolectric's phone, whose active network is a mobile one. */
    private fun appsOwn(): ModelDownloadWorker =
        TestListenableWorkerBuilder<ModelDownloadWorker>(context)
            .setInputData(
                workDataOf(GROUP_KEY to ModelGroup.GENRE_MOOD.id, ASKS_SWITCH_KEY to true),
            )
            .setWorkerFactory(ModelDownloadWorkerFactory(context, source))
            .build()

    @Test
    fun theAppsWorkerReadsTheOwnersSwitchOnMobileData() = runBlocking {
        genreMoodStore(context).consent()
        assertEquals(ListenableWorker.Result.retry(), appsOwn().doWork())
        assertTrue(asked.isEmpty())
        settingsStore(context).modelsMetered = true
        val _ = appsOwn().doWork()
        assertTrue(asked.isNotEmpty())
    }

    @Test
    fun theAppsDownloadsOfBothGroupsFollowTheSettingAndNeverWriteIt() {
        for (group in ModelGroup.entries) {
            modelStore(context, group).consent()
            assertTrue(modelDownloads(context, group).enqueue())
            assertEquals(NetworkType.UNMETERED, job(group).network)
        }
        followModelSwitch(context)
        assertFalse(settingsStore(context).modelsMetered)
        settingsStore(context).modelsMetered = true
        followModelSwitch(context)
        for (group in ModelGroup.entries) {
            assertEquals(NetworkType.CONNECTED, job(group).network)
        }
        assertTrue(settingsStore(context).modelsMetered)
    }

    @Test
    fun aJobForAGivenNetworkDoesNotAskTheSwitch() {
        scheduler.enqueue(NetworkType.CONNECTED, ExistingWorkPolicy.REPLACE)
        assertEquals(NetworkType.CONNECTED, job().network)
    }
}
