package ng.tshia.tiggidytaggidy.pipeline

import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import ng.tshia.tiggidytaggidy.heldWorkManager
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
 * "Work on songs now" and mobile data (SPEC-work-offline 4, 6; SPEC-status F6): the run starts
 * without a network, and only the run for the lookups after it waits for one, for any when a switch
 * allows it.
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
        manager = heldWorkManager(context)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun alignment() =
        AfterRun(BatteryCheck({ 0 }, { true }, quiet), { false }, { true }, {})

    private fun waiting(work: String) =
        manager.getWorkInfosForUniqueWork(work).get().single { !it.state.isFinished }.constraints

    /** The run for the lookups as a run asks for it at its end, one of the owner's or not. */
    private fun afterARun(manual: Boolean): Constraints {
        manager.cancelUniqueWork(LibraryScheduler.LOOKUPS_WORK).result.get()
        LibraryScheduler(manager)
            .enqueueForLookups(manual, anyNetwork = lookupsMayUseAnyNetwork(context, manual))
        return waiting(LibraryScheduler.LOOKUPS_WORK)
    }

    @Test
    fun theOwnersRunStartsWithoutAnyNetworkWhateverTheSwitchesSay() {
        val store = settingsStore(context)
        for (on in listOf(false, true)) {
            store.manualMetered = on
            manager.cancelUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).result.get()
            ManualSync.of(context, PipelineMemory(db)).start()
            val constraints = waiting(LibraryScheduler.FOLLOW_UP_WORK)
            for (net in Net.entries) assertTrue("$on $net", meets(constraints, net))
        }
    }

    @Test
    fun theOwnersRunQueuesBehindAFollowUpThatIsAtWork() {
        val scheduler = LibraryScheduler(manager)
        scheduler.enqueueFollowUp(ExistingWorkPolicy.KEEP)
        ManualSync(scheduler, alignment()).start()
        val runs = manager.getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).get()
        val owners = runs.single { LibraryScheduler.MANUAL_TAG in it.tags }
        assertEquals(2, runs.size)
        assertEquals(WorkInfo.State.BLOCKED, owners.state)
    }

    @Test
    fun withBothSwitchesOffEveryRunForTheLookupsWaitsForAnUnmeteredNetwork() {
        for (manual in listOf(false, true)) {
            val constraints = afterARun(manual)
            assertTrue(meets(constraints, Net.UNMETERED))
            assertFalse(meets(constraints, Net.METERED))
            assertFalse(meets(constraints, Net.NONE))
        }
    }

    @Test
    fun theFirstSwitchLetsOnlyTheOwnersRunsUseAnyNetwork() {
        settingsStore(context).manualMetered = true
        assertTrue(meets(afterARun(manual = true), Net.METERED))
        assertFalse(meets(afterARun(manual = true), Net.NONE))
        assertFalse(meets(afterARun(manual = false), Net.METERED))
    }

    @Test
    fun theSecondSwitchLetsEveryRunUseAnyNetwork() {
        settingsStore(context).lookupsMetered = true
        for (manual in listOf(false, true)) {
            assertTrue(meets(afterARun(manual), Net.METERED))
            assertFalse(meets(afterARun(manual), Net.NONE))
        }
    }

    @Test
    fun aSwitchThatIsTurnedChangesTheRunThatWaitsAndStartsNone() {
        val store = settingsStore(context)
        afterARun(manual = false)
        store.lookupsMetered = true
        followNetworkRule(context)
        assertTrue(meets(waiting(LibraryScheduler.LOOKUPS_WORK), Net.METERED))
        store.lookupsMetered = false
        followNetworkRule(context)
        assertFalse(meets(waiting(LibraryScheduler.LOOKUPS_WORK), Net.METERED))
        assertEquals(
            emptyList<Any>(),
            listOf(
                    LibraryScheduler.TRIGGER_WORK,
                    LibraryScheduler.PERIODIC_WORK,
                    LibraryScheduler.FOLLOW_UP_WORK,
                    LibraryScheduler.CHARGING_WORK,
                )
                .flatMap { manager.getWorkInfosForUniqueWork(it).get() },
        )
    }

    @Test
    fun aRunTurnsNoSwitch() {
        val store = settingsStore(context)
        ManualSync.of(context, PipelineMemory(db)).start()
        afterARun(manual = true)
        assertFalse(store.manualMetered)
        assertFalse(store.lookupsMetered)
    }
}
