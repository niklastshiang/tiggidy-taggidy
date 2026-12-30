package ng.tshia.tiggidytaggidy.pipeline

import androidx.work.Configuration
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.QueueDatabase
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

/** The networks a phone can have, as WorkManager's constraint sees them. */
private enum class Net {
    NONE,
    METERED,
    UNMETERED,
}

/**
 * Whether WorkManager would start work with [constraints] on [net]. The fake behaves as the system
 * was seen to (the documentation of `NetworkType`): UNMETERED needs a network without a data limit
 * (Wi-Fi), CONNECTED any network, NOT_REQUIRED none, and a phone with no network meets only
 * NOT_REQUIRED.
 */
private fun meets(constraints: Constraints, net: Net): Boolean =
    when (constraints.requiredNetworkType) {
        NetworkType.NOT_REQUIRED -> true
        NetworkType.CONNECTED,
        NetworkType.NOT_ROAMING -> net != Net.NONE
        NetworkType.UNMETERED -> net == Net.UNMETERED
        NetworkType.METERED -> net == Net.METERED
        else -> error("a network type this test does not know")
    }

/**
 * "Work on songs now" on a network with a data limit (SPEC-status F6, SPEC-library, owner,
 * 2026-12-18): with the switch off the manual run's follow-up waits for a network without a data
 * limit, with it on it may use any network; the automatic jobs never change.
 */
@RunWith(RobolectricTestRunner::class)
class ManualMeteredTest {
    private val context = RuntimeEnvironment.getApplication()
    private val name = "manual-metered-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var manager: WorkManager
    private val quiet =
        object : BatteryNotice {
            override fun show(waiting: Int, forGenre: Int) = Unit

            override fun clear() = Unit
        }

    @Before
    fun setUp() {
        db = QueueDatabase(context, name)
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

    private fun alignment() =
        AfterRun(BatteryCheck({ 0 }, { true }, quiet), { false }, { true }, {})

    private fun constraintsOf(work: String) =
        manager.getWorkInfosForUniqueWork(work).get().single().constraints

    @Test
    fun withTheSwitchOffTheFollowUpWaitsForAnUnmeteredNetwork() {
        ManualSync(LibraryScheduler(manager), alignment()) { false }.start()
        val constraints = constraintsOf(LibraryScheduler.FOLLOW_UP_WORK)
        assertTrue(meets(constraints, Net.UNMETERED))
        assertFalse(meets(constraints, Net.METERED))
        assertFalse(meets(constraints, Net.NONE))
    }

    @Test
    fun withTheSwitchOnTheFollowUpMayUseAnyNetwork() {
        ManualSync(LibraryScheduler(manager), alignment()) { true }.start()
        val constraints = constraintsOf(LibraryScheduler.FOLLOW_UP_WORK)
        assertTrue(meets(constraints, Net.UNMETERED))
        assertTrue(meets(constraints, Net.METERED))
        // Without any network nothing could be looked up; the run still waits for one.
        assertFalse(meets(constraints, Net.NONE))
    }

    /** What waits to start on [net]: a run behind another one is not among it. */
    private fun startable(net: Net) =
        manager.getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).get().filter {
            it.state == WorkInfo.State.ENQUEUED && meets(it.constraints, net)
        }

    @Test
    fun withTheSwitchOnTheRunDoesNotWaitBehindAFollowUpThatWaitsForWiFi() {
        val scheduler = LibraryScheduler(manager)
        // A folder left out, a song assigned, a restore: each queues such a follow-up.
        scheduler.enqueueFollowUp(ExistingWorkPolicy.KEEP)
        ManualSync(scheduler, alignment()) { true }.start()
        assertTrue(LibraryScheduler.MANUAL_TAG in startable(Net.METERED).single().tags)
        // A second tap changes nothing about it.
        ManualSync(scheduler, alignment()) { true }.start()
        assertTrue(LibraryScheduler.MANUAL_TAG in startable(Net.METERED).single().tags)
    }

    @Test
    fun withTheSwitchOnTheRunDoesNotWaitBehindAManualRunFromBeforeTheSwitch() {
        val scheduler = LibraryScheduler(manager)
        ManualSync(scheduler, alignment()) { false }.start()
        assertEquals(emptyList<WorkInfo>(), startable(Net.METERED))
        ManualSync(scheduler, alignment()) { true }.start()
        assertEquals(1, startable(Net.METERED).size)
    }

    @Test
    fun withTheSwitchOffTheRunQueuesBehindTheFollowUpAsBefore() {
        val scheduler = LibraryScheduler(manager)
        scheduler.enqueueFollowUp(ExistingWorkPolicy.KEEP)
        ManualSync(scheduler, alignment()) { false }.start()
        val runs = manager.getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).get()
        assertEquals(
            listOf(WorkInfo.State.BLOCKED, WorkInfo.State.ENQUEUED),
            runs.map { it.state }.sortedBy { it.name },
        )
        assertEquals(emptyList<WorkInfo>(), startable(Net.METERED))
    }

    @Test
    fun theSwitchIsReadWhenTheRunStartsNotWhenTheObjectIsMade() {
        var on = false
        val sync = ManualSync(LibraryScheduler(manager), alignment()) { on }
        on = true
        sync.start()
        assertTrue(meets(constraintsOf(LibraryScheduler.FOLLOW_UP_WORK), Net.METERED))
    }

    @Test
    fun theRealWiringReadsTheSettingsSwitch() {
        val store = settingsStore(context)
        fun startAgain(): Constraints {
            manager.cancelUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).result.get()
            manager.pruneWork().result.get()
            ManualSync.of(context, PipelineMemory(db)).start()
            return constraintsOf(LibraryScheduler.FOLLOW_UP_WORK)
        }
        assertFalse(meets(startAgain(), Net.METERED))
        store.manualMetered = true
        assertTrue(meets(startAgain(), Net.METERED))
        store.manualMetered = false
        assertFalse(meets(startAgain(), Net.METERED))
    }

    @Test
    fun theAutomaticJobsKeepTheirConstraintWhateverTheSwitchSays() {
        settingsStore(context).manualMetered = true
        val scheduler = LibraryScheduler(manager)
        scheduler.start(CheckInterval.HOUR_1)
        scheduler.schedulePeriodic(CheckInterval.HOUR_4, ExistingPeriodicWorkPolicy.UPDATE)
        scheduler.enqueueFollowUp(ExistingWorkPolicy.REPLACE)
        scheduler.enqueueFollowUp(ExistingWorkPolicy.REPLACE, continuation = true)
        scheduler.enqueueWhenCharging()
        for (work in
            listOf(
                LibraryScheduler.TRIGGER_WORK,
                LibraryScheduler.PERIODIC_WORK,
                LibraryScheduler.FOLLOW_UP_WORK,
                LibraryScheduler.CHARGING_WORK,
            )) {
            val constraints = constraintsOf(work)
            assertEquals(work, NetworkType.UNMETERED, constraints.requiredNetworkType)
            assertFalse(work, meets(constraints, Net.METERED))
        }
    }

    @Test
    fun theSwitchIsNotFlippedByTheRunItselfAndSettingItStartsNoRun() {
        val store = settingsStore(context)
        ManualSync(LibraryScheduler(manager), alignment()) { store.manualMetered }.start()
        assertFalse(store.manualMetered)
        assertEquals(
            1,
            manager.getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).get().size,
        )
        store.manualMetered = true
        store.manualMetered = false
        assertEquals(
            emptyList<Any>(),
            listOf(
                    LibraryScheduler.TRIGGER_WORK,
                    LibraryScheduler.PERIODIC_WORK,
                    LibraryScheduler.CHARGING_WORK,
                )
                .flatMap { manager.getWorkInfosForUniqueWork(it).get() },
        )
        assertEquals(
            1,
            manager.getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).get().size,
        )
    }
}
