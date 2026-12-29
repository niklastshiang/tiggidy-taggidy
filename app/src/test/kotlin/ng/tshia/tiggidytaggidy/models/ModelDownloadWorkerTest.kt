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
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private fun sha(bytes: ByteArray) =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

private val BIG = ByteArray(200_000) { (it % 251).toByte() }
private val SMALL = "small".toByteArray()

private val MANIFEST =
    Manifest(
        "https://example.invalid/m",
        listOf(
            ModelFile("big.bin", BIG.size.toLong(), sha(BIG)),
            ModelFile("small.bin", SMALL.size.toLong(), sha(SMALL)),
        ),
    )

/** Serves the two files; [onRead] runs before each read of the big file's stream. */
private class Served(var onRead: (Int) -> Unit = {}) : ModelSource {
    var failure: IOException? = null
    var status = 0
    var corrupt = false
    val calls = mutableListOf<Pair<String, Long>>()

    override fun open(url: String, fromByte: Long): Download {
        calls += url to fromByte
        failure?.let { throw it }
        val name = url.substringAfterLast('/')
        if (status != 0) return Download(ByteArrayInputStream(ByteArray(0)), status)
        var bytes = if (name == "big.bin") BIG else SMALL
        if (corrupt) bytes = bytes.copyOf().also { it[0] = (it[0] + 1).toByte() }
        val body: InputStream =
            ByteArrayInputStream(bytes, fromByte.toInt(), bytes.size - fromByte.toInt())
        val stream =
            if (name != "big.bin") body
            else
                object : InputStream() {
                    var reads = 0

                    override fun read() = throw UnsupportedOperationException()

                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        onRead(++reads)
                        return body.read(b, off, len)
                    }
                }
        return Download(stream, if (fromByte > 0) 206 else 200, bytes.size.toLong())
    }
}

@RunWith(RobolectricTestRunner::class)
class ModelDownloadWorkerTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val dir = File(context.filesDir, "worker-models")
    private val prefs = context.getSharedPreferences("worker-test", Context.MODE_PRIVATE)
    private lateinit var store: ModelStore
    private lateinit var manager: WorkManager
    private val served = Served()
    private var lastParams: WorkerParameters? = null
    private var readyCalls = 0
    private var readyFails: RuntimeException? = null

    @Before
    fun setUp() {
        dir.deleteRecursively()
        prefs.edit().clear().commit()
        store = ModelStore(dir, prefs, MANIFEST)
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        manager = WorkManager.getInstance(context)
    }

    @After
    fun cleanUp() {
        WorkManager.getInstance(context).cancelAllWork().result.get()
        dir.deleteRecursively()
        prefs.edit().clear().commit()
    }

    private fun build(): ModelDownloadWorker =
        TestListenableWorkerBuilder<ModelDownloadWorker>(context)
            .setWorkerFactory(
                object : WorkerFactory() {
                    override fun createWorker(
                        appContext: Context,
                        workerClassName: String,
                        workerParameters: WorkerParameters,
                    ): ListenableWorker {
                        lastParams = workerParameters
                        return ModelDownloadWorker(appContext, workerParameters, store, served) {
                            readyCalls++
                            readyFails?.let { throw it }
                        }
                    }
                },
            )
            .build()

    @Test
    fun successWhenEveryFileIsReady() = runBlocking {
        store.consent()
        assertEquals(ListenableWorker.Result.success(), build().doWork())
        assertTrue(store.state().values.all { it == FileState.Ready })
        assertEquals(1, readyCalls)
    }

    @Test
    fun aFailureOfTheStepAfterTheDownloadLeavesItASuccess() = runBlocking {
        store.consent()
        readyFails = IllegalStateException("WorkManager is not there")
        assertEquals(ListenableWorker.Result.success(), build().doWork())
        assertEquals(1, readyCalls)
    }

    @Test
    fun withoutEveryFileReadyNoStepFollowsTheDownload() = runBlocking {
        build().doWork()
        store.consent()
        served.status = 503
        build().doWork()
        served.status = 0
        served.corrupt = true
        build().doWork()
        served.corrupt = false
        val stopped = build()
        served.onRead = { if (it == 2) stopped.stop(WorkInfo.STOP_REASON_USER) }
        stopped.doWork()
        assertEquals(0, readyCalls)
    }

    /** A library run that waits for [gate], in place of the real one. */
    private class HeldRun(
        context: Context,
        params: WorkerParameters,
        private val gate: CompletableDeferred<Unit>,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            gate.await()
            return Result.success()
        }
    }

    private fun followUps() =
        manager.getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).get()

    /** The app's own worker of [group], whose files are all on the disk, runs to its success. */
    private fun finishDownloadOf(group: ModelGroup) {
        val models = File(context.filesDir, "models").also { it.mkdirs() }
        try {
            group.manifest.files.forEach { File(models, it.name).writeText("x") }
            modelStore(context, group).consent()
            val worker =
                ModelDownloadWorkerFactory(context, served)
                    .createWorker(
                        context,
                        ModelDownloadWorker::class.java.name,
                        paramsOf(group),
                    )
            assertEquals(
                ListenableWorker.Result.success(),
                runBlocking { (worker as ModelDownloadWorker).doWork() },
            )
        } finally {
            models.deleteRecursively()
            context.getSharedPreferences("models", Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    @Test
    fun aFinishedLyricsDownloadEnqueuesOneLibraryRun() {
        finishDownloadOf(ModelGroup.GENRE_MOOD)
        assertEquals(0, followUps().size)
        finishDownloadOf(ModelGroup.LYRICS)
        val run = followUps().single()
        assertEquals(WorkInfo.State.ENQUEUED, run.state)
        assertTrue(LibraryScheduler.FOLLOW_UP_TAG in run.tags)
        assertFalse(LibraryScheduler.MANUAL_TAG in run.tags)
        assertFalse(LibraryScheduler.CONTINUATION_TAG in run.tags)
        assertEquals(NetworkType.UNMETERED, run.constraints.requiredNetworkType)
        assertTrue(served.calls.isEmpty())
    }

    @Test
    fun itsRunIsAppendedBehindARunningFollowUpAndRunsAfterIt() {
        val gate = CompletableDeferred<Unit>()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder()
                .setExecutor(SynchronousExecutor())
                .setWorkerFactory(
                    object : WorkerFactory() {
                        override fun createWorker(
                            appContext: Context,
                            workerClassName: String,
                            workerParameters: WorkerParameters,
                        ): ListenableWorker = HeldRun(appContext, workerParameters, gate)
                    },
                )
                .build(),
        )
        manager = WorkManager.getInstance(context)
        val driver = WorkManagerTestInitHelper.getTestDriver(context)!!
        LibraryScheduler(manager).enqueueFollowUp(ExistingWorkPolicy.KEEP)
        val first = followUps().single().id
        driver.setAllConstraintsMet(first)
        awaitState(first) { it == WorkInfo.State.RUNNING }

        finishDownloadOf(ModelGroup.LYRICS)
        val second = followUps().single { it.id != first }
        assertEquals(WorkInfo.State.BLOCKED, second.state)

        gate.complete(Unit)
        awaitState(first) { it == WorkInfo.State.SUCCEEDED }
        driver.setAllConstraintsMet(second.id)
        awaitState(second.id) { it == WorkInfo.State.SUCCEEDED }
    }

    @Test
    fun itsRunReplacesACancelledChain() {
        LibraryScheduler(manager).enqueueFollowUp(ExistingWorkPolicy.KEEP)
        manager.cancelUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).result.get()
        finishDownloadOf(ModelGroup.LYRICS)
        assertEquals(
            1,
            followUps().count { it.state == WorkInfo.State.ENQUEUED },
        )
    }

    private fun awaitState(id: UUID, reached: (WorkInfo.State?) -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (!reached(manager.getWorkInfoById(id).get()?.state)) {
            check(System.nanoTime() < deadline) {
                "the run stayed ${manager.getWorkInfoById(id).get()?.state}"
            }
            Thread.sleep(5)
        }
    }

    @Test
    fun withoutConsentTheJobFailsAndReadsNothing() = runBlocking {
        assertEquals(ListenableWorker.Result.failure(), build().doWork())
        assertTrue(served.calls.isEmpty())
    }

    @Test
    fun anIoFailureRetriesAndKeepsWhatIsOnDisk() = runBlocking {
        store.consent()
        served.onRead = { if (it == 2) throw IOException("reset") }
        assertEquals(ListenableWorker.Result.retry(), build().doWork())
        val state = store.state().getValue("big.bin")
        assertEquals("reset", (state as FileState.Failed).reason)
        assertTrue(File(dir, "big.bin.part").length() > 0)
    }

    @Test
    fun aConnectionFailureRetries() = runBlocking {
        store.consent()
        served.failure = IOException("no route")
        assertEquals(ListenableWorker.Result.retry(), build().doWork())
    }

    @Test
    fun anErrorStatusRetries() = runBlocking {
        store.consent()
        served.status = 503
        assertEquals(ListenableWorker.Result.retry(), build().doWork())
        assertEquals(FileState.Failed("HTTP 503"), store.state().getValue("big.bin"))
    }

    @Test
    fun aHashMismatchFailsForGoodAndIsReported() = runBlocking {
        store.consent()
        served.corrupt = true
        assertEquals(ListenableWorker.Result.failure(), build().doWork())
        assertEquals(FileState.Failed("hash mismatch"), store.state().getValue("big.bin"))
        assertFalse(File(dir, "big.bin").exists())
    }

    @Test
    fun aStoppedJobStopsAtOnceKeepsThePartAndResumesLater() = runBlocking {
        store.consent()
        val worker = build()
        served.onRead = { if (it == 2) worker.stop(WorkInfo.STOP_REASON_USER) }
        assertEquals(ListenableWorker.Result.retry(), worker.doWork())
        val partial = store.state().getValue("big.bin")
        assertTrue("$partial", partial is FileState.Partial && partial.bytes in 1 until BIG.size)
        assertEquals(1, served.calls.size)

        served.onRead = {}
        assertEquals(ListenableWorker.Result.success(), build().doWork())
        assertTrue(served.calls[1].second > 0)
    }

    @Test
    fun progressIsThrottledAndAlwaysEndsOnTheTotal() {
        val throttle = ProgressThrottle(100)
        assertTrue(throttle.due(0, 1000))
        assertFalse(throttle.due(50, 1000))
        assertTrue(throttle.due(100, 1000))
        assertFalse(throttle.due(199, 1000))
        assertTrue(throttle.due(200, 1000))
        assertTrue(throttle.due(1000, 1000))
    }

    @Test
    fun progressDataRoundTrips() {
        val data = progressData(5, 9)
        assertEquals(Progress(5, 9), parseProgress(data))
        assertNull(parseProgress(androidx.work.Data.EMPTY))
    }

    @Test
    fun theSchedulerNeedsConsentAndKeepsOneUnmeteredJob() {
        val scheduler = ModelDownloadScheduler(manager, store)
        assertFalse(scheduler.enqueue())
        assertEquals(0, manager.getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK).get().size)

        assertFalse(prefs.contains(ModelGroup.LYRICS.askedKey))
        store.consent()
        assertTrue(scheduler.enqueue())
        assertEquals(
            setOf("big.bin", "small.bin"),
            prefs.getStringSet(ModelGroup.LYRICS.askedKey, null),
        )
        val first = manager.getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK).get().single()
        assertEquals(NetworkType.UNMETERED, first.constraints.requiredNetworkType)

        assertTrue(scheduler.enqueue())
        val again = manager.getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK).get().single()
        assertEquals(first.id, again.id)
    }

    @Test
    fun cancelStopsTheWaitingJob() {
        val scheduler = ModelDownloadScheduler(manager, store)
        store.consent()
        scheduler.enqueue()
        scheduler.cancel()
        val info = manager.getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK).get().single()
        assertEquals(androidx.work.WorkInfo.State.CANCELLED, info.state)
    }

    @Test
    fun eachGroupHasItsOwnConsentJobAndUniqueName() {
        val other = ModelStore(dir, prefs, MANIFEST, ModelGroup.GENRE_MOOD.consentKey)
        val lyrics = ModelDownloadScheduler(manager, store)
        val genreMood = ModelDownloadScheduler(manager, other, ModelGroup.GENRE_MOOD)
        assertTrue(ModelGroup.LYRICS.workName != ModelGroup.GENRE_MOOD.workName)

        assertFalse(genreMood.enqueue())
        store.consent()
        assertFalse(genreMood.enqueue())
        assertTrue(lyrics.enqueue())
        val name = ModelGroup.GENRE_MOOD.workName
        assertEquals(0, manager.getWorkInfosForUniqueWork(name).get().size)

        other.consent()
        assertTrue(genreMood.enqueue())
        assertEquals(1, manager.getWorkInfosForUniqueWork(name).get().size)
        assertEquals(1, manager.getWorkInfosForUniqueWork(ModelGroup.LYRICS.workName).get().size)

        genreMood.cancel()
        assertEquals(
            WorkInfo.State.CANCELLED,
            manager.getWorkInfosForUniqueWork(name).get().single().state,
        )
        assertEquals(
            WorkInfo.State.ENQUEUED,
            manager.getWorkInfosForUniqueWork(ModelGroup.LYRICS.workName).get().single().state,
        )
    }

    @Test
    fun theEnqueuedJobCarriesItsGroupInItsInput() {
        assertEquals(
            mapOf(
                ModelGroup.LYRICS.workName to "lyrics",
                ModelGroup.GENRE_MOOD.workName to "genre-mood",
            ),
            groupInputOfEachJob(),
        )
    }

    /**
     * Runs one download job per group on a test WorkManager and returns, by unique work name, the
     * group each job's worker was built with. WorkManager builds and runs a worker on its own task
     * executor, not on the test's thread, so the test waits for both jobs to end (and leaves no
     * work running) before it looks at anything; the order of the two workers is not guaranteed and
     * not asserted.
     */
    private fun groupInputOfEachJob(): Map<String, String?> {
        val seen = ConcurrentHashMap<UUID, String?>()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder()
                .setExecutor(SynchronousExecutor())
                .setWorkerFactory(
                    object : WorkerFactory() {
                        override fun createWorker(
                            appContext: Context,
                            workerClassName: String,
                            workerParameters: WorkerParameters,
                        ): ListenableWorker {
                            seen[workerParameters.id] =
                                workerParameters.inputData.getString(GROUP_KEY)
                            return ModelDownloadWorker(appContext, workerParameters, store, served)
                        }
                    },
                )
                .build(),
        )
        val testManager = WorkManager.getInstance(context)
        val otherDir = File(context.filesDir, "worker-models-other")
        otherDir.deleteRecursively()
        try {
            val other = ModelStore(otherDir, prefs, MANIFEST, ModelGroup.GENRE_MOOD.consentKey)
            store.consent()
            other.consent()
            ModelDownloadScheduler(testManager, store).enqueue()
            ModelDownloadScheduler(testManager, other, ModelGroup.GENRE_MOOD).enqueue()
            val driver = WorkManagerTestInitHelper.getTestDriver(context)!!
            val ids =
                listOf(ModelGroup.LYRICS.workName, ModelGroup.GENRE_MOOD.workName).associateWith {
                    testManager.getWorkInfosForUniqueWork(it).get().single().id
                }
            ids.values.forEach { driver.setAllConstraintsMet(it) }
            ids.forEach { (name, id) -> awaitEnd(testManager, name, id) }
            return ids.mapValues { seen[it.value] }
        } finally {
            WorkManager.getInstance(context).cancelAllWork().result.get()
            otherDir.deleteRecursively()
        }
    }

    private fun awaitEnd(manager: WorkManager, name: String, id: UUID) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (manager.getWorkInfoById(id).get()?.state?.isFinished != true) {
            check(System.nanoTime() < deadline) {
                "job '$name' did not end within 20 s, last state " +
                    "${manager.getWorkInfoById(id).get()?.state}"
            }
            Thread.sleep(5)
        }
    }

    @Test
    fun theFactoryBuildsTheWorkerOfTheGroupNamedInTheInput() {
        val factory = ModelDownloadWorkerFactory(context, served)
        val prefsOfApp = context.getSharedPreferences("models", Context.MODE_PRIVATE)
        prefsOfApp.edit().clear().commit()
        try {
            genreMoodStore(context).consent()
            val genreMood =
                factory.createWorker(
                    context,
                    ModelDownloadWorker::class.java.name,
                    paramsOf(ModelGroup.GENRE_MOOD),
                )
            val lyrics =
                factory.createWorker(
                    context,
                    ModelDownloadWorker::class.java.name,
                    paramsOf(ModelGroup.LYRICS),
                )
            val none =
                factory.createWorker(context, ModelDownloadWorker::class.java.name, paramsOf(null))
            val unknown =
                factory.createWorker(
                    context,
                    ModelDownloadWorker::class.java.name,
                    paramsWith("no-such-group"),
                )
            assertEquals(
                ListenableWorker.Result.retry(),
                runBlocking { (genreMood as ModelDownloadWorker).doWork() },
            )
            assertTrue(served.calls.all { it.first.contains("genre-mood-2") })
            served.calls.clear()
            assertEquals(
                ListenableWorker.Result.failure(),
                runBlocking { (lyrics as ModelDownloadWorker).doWork() },
            )
            assertEquals(
                ListenableWorker.Result.failure(),
                runBlocking { (none as ModelDownloadWorker).doWork() },
            )
            assertTrue(served.calls.isEmpty())
            assertNull(unknown)
        } finally {
            prefsOfApp.edit().clear().commit()
            File(context.filesDir, "models").deleteRecursively()
        }
    }

    private fun paramsOf(group: ModelGroup?) = paramsWith(group?.id)

    private fun paramsWith(id: String?): WorkerParameters {
        val builder = TestListenableWorkerBuilder<ModelDownloadWorker>(context)
        if (id != null) builder.setInputData(workDataOf(GROUP_KEY to id))
        builder.setWorkerFactory(
            object : WorkerFactory() {
                override fun createWorker(
                    appContext: Context,
                    workerClassName: String,
                    workerParameters: WorkerParameters,
                ): ListenableWorker {
                    lastParams = workerParameters
                    return ModelDownloadWorker(appContext, workerParameters, store, served)
                }
            },
        )
        builder.build()
        return lastParams!!
    }

    @Test
    fun theFactoryBuildsOnlyTheDownloadWorker() {
        build()
        val factory = ModelDownloadWorkerFactory(context, served)
        val params = lastParams!!
        assertNull(factory.createWorker(context, "some.Other", params))
        val worker = factory.createWorker(context, ModelDownloadWorker::class.java.name, params)
        assertTrue(worker is ModelDownloadWorker)
    }

    @Test
    fun theFactoryDefaultsToTheHttpSource() {
        build()
        val worker =
            ModelDownloadWorkerFactory(context)
                .createWorker(context, ModelDownloadWorker::class.java.name, lastParams!!)
        assertTrue(worker is ModelDownloadWorker)
    }
}
