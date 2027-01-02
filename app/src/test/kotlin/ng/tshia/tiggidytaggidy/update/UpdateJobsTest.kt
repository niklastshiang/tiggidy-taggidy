package ng.tshia.tiggidytaggidy.update

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.heldWorkManager
import ng.tshia.tiggidytaggidy.models.ModelSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** The updater's jobs and who starts or ends them (SPEC-auto-update, "Who can change it"). */
@RunWith(RobolectricTestRunner::class)
class UpdateJobsTest {
    private val app = RuntimeEnvironment.getApplication()
    private val github = FakeGitHub()
    private val installer = FakeInstaller()

    /** The app's own store, but read by 14.0: with every release the app itself would be newer. */
    private val store = UpdateStore(updateStore(app).prefs, INSTALLED)
    private lateinit var manager: WorkManager
    private lateinit var jobs: UpdateScheduler

    @Before
    fun aWorkManagerThatHoldsItsJobs() {
        manager = heldWorkManager(app)
        jobs = UpdateScheduler(manager)
    }

    private fun jobsOf(name: String) = manager.getWorkInfosForUniqueWork(name).get()

    private fun daily() = jobsOf(UpdateScheduler.DAILY).filterNot { it.state.isFinished }

    private fun run(source: ModelSource = github, name: String = "updates-test") =
        UpdateRun(
            store,
            UpdateLook(store, source, INSTALLED) { 1L },
            File(app.filesDir, name),
            source,
            installer,
            UpdateWorld({ true }, { false }, { false }, { _, _ -> null }, { false }),
            UpdateProgress(),
            { 1L },
        )

    private fun worker(
        byOwner: Boolean,
        run: UpdateRun = run(),
        attempt: Int = 0,
        installs: Boolean = true,
    ) =
        TestListenableWorkerBuilder<UpdateWorker>(app)
            .setInputData(
                workDataOf(UpdateWorker.BY_OWNER to byOwner, UpdateWorker.INSTALLS to installs),
            )
            .setRunAttemptCount(attempt)
            .setWorkerFactory(
                object : WorkerFactory() {
                    override fun createWorker(
                        appContext: Context,
                        workerClassName: String,
                        workerParameters: WorkerParameters,
                    ): ListenableWorker = UpdateWorker(appContext, workerParameters, run)
                },
            )
            .build()

    @Test
    fun theDailyJobWaitsForTheChargerAndANetworkWithoutALimit() {
        jobs.follow(true)
        val job = daily().single()
        assertEquals(WorkInfo.State.ENQUEUED, job.state)
        assertEquals(NetworkType.UNMETERED, job.constraints.requiredNetworkType)
        assertTrue(job.constraints.requiresCharging())
        assertEquals(TimeUnit.DAYS.toMillis(1), job.periodicityInfo?.repeatIntervalMillis)
    }

    @Test
    fun theDailyJobIsKeptWhenItIsThereAndEndsWithTheSwitch() {
        jobs.follow(true)
        val first = daily().single().id
        jobs.follow(true)
        assertEquals(first, daily().single().id)
        jobs.follow(false)
        assertEquals(emptyList<WorkInfo>(), daily())
        jobs.follow(true)
        assertNotEquals(first, daily().single().id)
    }

    @Test
    fun theDailyJobThatBeginsAnewIsAnotherOneWithTheSameConditions() {
        jobs.follow(true)
        val first = daily().single()
        jobs.again()
        val second = daily().single()
        assertNotEquals(first.id, second.id)
        assertEquals(first.constraints, second.constraints)
        assertEquals(first.periodicityInfo, second.periodicityInfo)
    }

    @Test
    fun aDownloadTakesAnyNetworkAndNeedsNoCharger() {
        jobs.download()
        val job = jobsOf(UpdateScheduler.NOW).single()
        assertEquals(NetworkType.CONNECTED, job.constraints.requiredNetworkType)
        assertFalse(job.constraints.requiresCharging())
        assertEquals(emptyList<WorkInfo>(), daily())
    }

    @Test
    fun aFileThatIsHereIsInstalledWithoutANetwork() {
        fun network() =
            jobsOf(UpdateScheduler.NOW)
                .single { !it.state.isFinished }
                .constraints
                .requiredNetworkType
        jobs.install(here = true)
        assertEquals(NetworkType.NOT_REQUIRED, network())
        jobs.install(here = false)
        assertEquals(NetworkType.CONNECTED, network())
    }

    @Test
    fun aSecondTapBeginsAnewAndNoSecondJobStays() {
        jobs.download()
        jobs.download()
        assertEquals(1, jobsOf(UpdateScheduler.NOW).count { !it.state.isFinished })
    }

    @Test
    fun cancelEndsTheJobOfTheOwnerAndNotTheDailyOne() {
        jobs.follow(true)
        jobs.download()
        jobs.stop()
        assertEquals(0, jobsOf(UpdateScheduler.NOW).count { !it.state.isFinished })
        assertEquals(1, daily().size)
    }

    @Test
    fun theDownloadOfTheOwnerInstallsNothing() = runBlocking {
        store.checked(1L, releaseOf("14.1"))
        val job = worker(byOwner = true, installs = false)
        assertEquals(ListenableWorker.Result.success(), job.doWork())
        assertTrue(store.ready)
        assertEquals(0, installer.committed)
    }

    @Test
    fun theJobOfTheOwnerInstallsWhatWasFoundWithTheSwitchOff() = runBlocking {
        store.checked(1L, releaseOf("14.1"))
        assertEquals(ListenableWorker.Result.success(), worker(byOwner = true).doWork())
        assertEquals(1, installer.committed)
        assertEquals(0, github.looks)
    }

    @Test
    fun theDailyJobAsksNobodyWithTheSwitchOff() = runBlocking {
        assertEquals(ListenableWorker.Result.success(), worker(byOwner = false).doWork())
        assertEquals(emptyList<Any>(), github.asked)
    }

    @Test
    fun aJobThatCouldNotFinishIsTriedAgainAndNotForEver() = runBlocking {
        store.wanted = true
        github.answerStatus = 503
        assertEquals(ListenableWorker.Result.retry(), worker(byOwner = false).doWork())
        val fourth = worker(byOwner = false, attempt = 3)
        assertEquals(ListenableWorker.Result.success(), fourth.doWork())
    }

    @Test
    fun twoJobsAtOnceWaitForEachOther() = runBlocking {
        store.wanted = true
        store.checked(1L, releaseOf("14.1"))
        val inside = AtomicInteger()
        val most = AtomicInteger()
        val slow = ModelSource { url, from ->
            most.accumulateAndGet(inside.incrementAndGet(), ::maxOf)
            Thread.sleep(50)
            inside.decrementAndGet()
            github.open(url, from)
        }
        val both = listOf(true, false).map { worker(it, run(slow, "updates-$it")) }
        both.map { async(Dispatchers.IO) { it.doWork() } }.awaitAll()
        assertEquals(1, most.get())
    }

    @Test
    fun theStartOfTheProcessKeepsWhatTheSwitchSaysAndNeverTurnsIt() = runBlocking {
        followUpdates(app, jobs, on = true)
        assertEquals(emptyList<WorkInfo>(), daily())
        assertFalse(store.wanted)
        assertFalse(store.answered)
        store.wanted = true
        followUpdates(app, jobs, on = true)
        val job = daily().single().id
        followUpdates(app, jobs, on = true)
        assertEquals(job, daily().single().id)
        assertEquals(emptyList<WorkInfo>(), jobsOf(UpdateScheduler.NOW))
    }

    @Test
    fun theStartOfTheProcessBeginsAMissedRunAnewOnceThePermissionIsThere() = runBlocking {
        store.wanted = true
        jobs.follow(true)
        val first = daily().single().id
        store.missed = true
        shadowOf(app.packageManager).setCanRequestPackageInstalls(false)
        followUpdates(app, jobs, on = true)
        assertEquals("not allowed yet", first, daily().single().id)
        assertTrue(store.missed)
        shadowOf(app.packageManager).setCanRequestPackageInstalls(true)
        followUpdates(app, jobs, on = true)
        val second = daily().single().id
        assertNotEquals(first, second)
        assertFalse(store.missed)
        followUpdates(app, jobs, on = true)
        assertEquals("once", second, daily().single().id)
    }

    @Test
    fun aBuildForAStoreEndsTheJobAnEarlierBuildLeft() = runBlocking {
        store.wanted = true
        jobs.follow(true)
        followUpdates(app, jobs, on = false)
        assertEquals(emptyList<WorkInfo>(), daily())
    }

    @Test
    fun theFirstStartOfTheNewVersionClearsUpWhatTheOldOneLeft() = runBlocking {
        store.wanted = true
        store.checked(5L, releaseOf("12.0"))
        store.problem = UpdateProblem.INSTALL
        store.leftAlone = 12_000
        val left = File(updateFolder(app), "12.0-aa/x.apk").apply { parentFile?.mkdirs() }
        left.writeText("x")
        followUpdates(app, jobs, on = true)
        assertFalse(left.exists())
        assertNull(store.problem)
        assertEquals(0, store.leftAlone)
        assertTrue(store.wanted)
        assertEquals(5L, store.checkedAt)
    }

    @Test
    fun aStartLeavesAnUpdateThatIsStillToComeAlone() = runBlocking {
        val coming = releaseOf("999.0")
        store.checked(5L, coming)
        store.leftAlone = coming.number.versionCode
        val half = File(updateFolder(app), "999.0-aa/x.apk.part").apply { parentFile?.mkdirs() }
        half.writeText("x")
        followUpdates(app, jobs, on = true)
        assertTrue(half.exists())
        assertEquals(coming, store.found)
        assertEquals(coming.number.versionCode, store.leftAlone)
    }
}
