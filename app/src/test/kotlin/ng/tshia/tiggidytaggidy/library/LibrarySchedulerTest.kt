package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.provider.MediaStore
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LibrarySchedulerTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var manager: WorkManager
    private lateinit var scheduler: LibraryScheduler

    @Before
    fun initWorkManager() {
        val config = Configuration.Builder().setExecutor(SynchronousExecutor()).build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        manager = WorkManager.getInstance(context)
        scheduler = LibraryScheduler(manager)
    }

    private fun infos(name: String) = manager.getWorkInfosForUniqueWork(name).get()

    private fun ids() =
        listOf(LibraryScheduler.TRIGGER_WORK, LibraryScheduler.PERIODIC_WORK).map {
            infos(it).single().id
        }

    private fun repeatMillis() =
        infos(LibraryScheduler.PERIODIC_WORK).single().periodicityInfo!!.repeatIntervalMillis

    @Test
    fun startCreatesBothUniqueWorks() {
        scheduler.start(CheckInterval.HOUR_1)
        assertEquals(1, infos(LibraryScheduler.TRIGGER_WORK).size)
        assertEquals(1, infos(LibraryScheduler.PERIODIC_WORK).size)
    }

    @Test
    fun triggerWatchesAudioWithDescendantsOnUnmeteredWithoutCharging() {
        scheduler.start(CheckInterval.DEFAULT)
        val info = infos(LibraryScheduler.TRIGGER_WORK).single()
        assertTrue(LibraryScheduler.TRIGGER_TAG in info.tags)
        assertEquals(NetworkType.UNMETERED, info.constraints.requiredNetworkType)
        assertFalse(info.constraints.requiresCharging())
        val trigger = info.constraints.contentUriTriggers.single()
        assertEquals(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, trigger.uri)
        assertTrue(trigger.isTriggeredForDescendants)
    }

    @Test
    fun periodicRunsAtTheIntervalOnUnmeteredWithoutCharging() {
        scheduler.start(CheckInterval.HOUR_12)
        val info = infos(LibraryScheduler.PERIODIC_WORK).single()
        assertEquals(TimeUnit.HOURS.toMillis(12), repeatMillis())
        assertEquals(NetworkType.UNMETERED, info.constraints.requiredNetworkType)
        assertFalse(info.constraints.requiresCharging())
        assertTrue(info.constraints.contentUriTriggers.isEmpty())
        assertFalse(LibraryScheduler.TRIGGER_TAG in info.tags)
    }

    @Test
    fun everyIntervalReachesWorkManagerExactlyWithoutAFlex() {
        CheckInterval.entries.forEach { interval ->
            scheduler.schedulePeriodic(interval, ExistingPeriodicWorkPolicy.UPDATE)
            val info = infos(LibraryScheduler.PERIODIC_WORK).single().periodicityInfo!!
            assertEquals(TimeUnit.MINUTES.toMillis(interval.minutes), info.repeatIntervalMillis)
            assertEquals(info.repeatIntervalMillis, info.flexIntervalMillis)
        }
        assertEquals(TimeUnit.DAYS.toMillis(7), repeatMillis())
    }

    @Test
    fun startTwiceKeepsOneOfEach() {
        scheduler.start(CheckInterval.MIN_15)
        val before = ids()
        scheduler.start(CheckInterval.HOUR_4)
        assertEquals(before, ids())
        assertEquals(TimeUnit.MINUTES.toMillis(15), repeatMillis())
    }

    @Test
    fun changeIntervalStoresItAndUpdatesTheSameWork() {
        val store =
            CheckIntervalStore(context.getSharedPreferences("scheduler-test", Context.MODE_PRIVATE))
        scheduler.start(CheckInterval.MIN_15)
        val before = ids()
        scheduler.changeInterval(store, CheckInterval.HOUR_1)
        assertEquals(CheckInterval.HOUR_1, store.interval)
        assertEquals(before, ids())
        assertEquals(TimeUnit.HOURS.toMillis(1), repeatMillis())
    }

    @Test
    fun appendOrReplaceQueuesBehindTheExistingTrigger() {
        scheduler.enqueueTrigger()
        scheduler.enqueueTrigger(ExistingWorkPolicy.APPEND_OR_REPLACE)
        val states = infos(LibraryScheduler.TRIGGER_WORK).map { it.state }
        assertEquals(2, states.size)
        assertTrue(states.all { it == WorkInfo.State.ENQUEUED || it == WorkInfo.State.BLOCKED })
    }

    @Test
    fun followUpIsUniqueUnmeteredAndNeedsNoCharging() {
        scheduler.enqueueFollowUp(ExistingWorkPolicy.KEEP)
        scheduler.enqueueFollowUp(ExistingWorkPolicy.KEEP)
        val info = infos(LibraryScheduler.FOLLOW_UP_WORK).single()
        assertTrue(LibraryScheduler.FOLLOW_UP_TAG in info.tags)
        assertFalse(LibraryScheduler.TRIGGER_TAG in info.tags)
        assertEquals(NetworkType.UNMETERED, info.constraints.requiredNetworkType)
        assertFalse(info.constraints.requiresCharging())
        assertTrue(info.constraints.contentUriTriggers.isEmpty())
    }

    @Test
    fun aManualFollowUpCarriesItsTagAndKeepsTheJobsNetworkRules() {
        scheduler.enqueueFollowUp(ExistingWorkPolicy.APPEND_OR_REPLACE, manual = true)
        val info = infos(LibraryScheduler.FOLLOW_UP_WORK).single()
        assertTrue(LibraryScheduler.MANUAL_TAG in info.tags)
        assertTrue(LibraryScheduler.FOLLOW_UP_TAG in info.tags)
        assertEquals(NetworkType.UNMETERED, info.constraints.requiredNetworkType)
        assertFalse(info.constraints.requiresCharging())
    }

    @Test
    fun theChargingRunIsUniqueRequiresChargingAndKeepsTheJobsNetworkRule() {
        scheduler.enqueueWhenCharging()
        val first = infos(LibraryScheduler.CHARGING_WORK).single()
        scheduler.enqueueWhenCharging()
        val info = infos(LibraryScheduler.CHARGING_WORK).single()
        assertEquals(first.id, info.id)
        assertTrue(LibraryScheduler.CHARGING_TAG in info.tags)
        assertFalse(LibraryScheduler.MANUAL_TAG in info.tags)
        assertTrue(info.constraints.requiresCharging())
        assertEquals(NetworkType.UNMETERED, info.constraints.requiredNetworkType)
        assertTrue(info.constraints.contentUriTriggers.isEmpty())
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
    }

    @Test
    fun aDelayedChargingRunWaitsFifteenMinutesWithoutBeingASuccessorAndIsKeptOnce() {
        scheduler.enqueueWhenCharging(delayed = true)
        val info = infos(LibraryScheduler.CHARGING_WORK).single()
        assertEquals(15 * 60_000L, info.initialDelayMillis)
        assertTrue(info.constraints.requiresCharging())
        assertEquals(NetworkType.UNMETERED, info.constraints.requiredNetworkType)
        // Not a successor: a waiting one is kept and none is queued behind it.
        scheduler.enqueueWhenCharging(delayed = true)
        assertEquals(info.id, infos(LibraryScheduler.CHARGING_WORK).single().id)
    }

    @Test
    fun aChargingRunStaysUndelayedUnlessAskedAndASuccessorIsAlwaysDelayed() {
        scheduler.enqueueWhenCharging()
        assertEquals(0L, infos(LibraryScheduler.CHARGING_WORK).single().initialDelayMillis)
        scheduler.enqueueWhenCharging(successor = true)
        assertEquals(
            15 * 60_000L,
            infos(LibraryScheduler.CHARGING_WORK).maxOf { it.initialDelayMillis },
        )
    }

    @Test
    fun aChargingRunQueuesBehindTheOneThatIsRunning() {
        scheduler.enqueueWhenCharging()
        scheduler.enqueueWhenCharging(successor = true)
        assertEquals(2, infos(LibraryScheduler.CHARGING_WORK).size)
    }

    @Test
    fun aPlainFollowUpIsNotManual() {
        scheduler.enqueueFollowUp(ExistingWorkPolicy.KEEP)
        assertFalse(
            LibraryScheduler.MANUAL_TAG in infos(LibraryScheduler.FOLLOW_UP_WORK).single().tags,
        )
    }

    @Test
    fun aManualFollowUpQueuesBehindARunningOrWaitingOne() {
        scheduler.enqueueFollowUp(ExistingWorkPolicy.KEEP)
        scheduler.enqueueFollowUp(ExistingWorkPolicy.APPEND_OR_REPLACE, manual = true)
        val infos = infos(LibraryScheduler.FOLLOW_UP_WORK)
        assertEquals(2, infos.size)
        assertEquals(1, infos.count { LibraryScheduler.MANUAL_TAG in it.tags })
    }

    @Test
    fun aContinuationFollowUpSaysSoAndOnlyThatOne() {
        scheduler.enqueueFollowUp(ExistingWorkPolicy.KEEP, continuation = true)
        val tags = infos(LibraryScheduler.FOLLOW_UP_WORK).single().tags
        assertTrue(LibraryScheduler.CONTINUATION_TAG in tags)
        assertTrue(LibraryScheduler.FOLLOW_UP_TAG in tags)
        assertFalse(LibraryScheduler.MANUAL_TAG in tags)
    }

    @Test
    fun aPlainOrManualFollowUpIsNoContinuation() {
        scheduler.enqueueFollowUp(ExistingWorkPolicy.KEEP)
        scheduler.enqueueFollowUp(ExistingWorkPolicy.APPEND_OR_REPLACE, manual = true)
        for (info in infos(LibraryScheduler.FOLLOW_UP_WORK)) {
            assertFalse(LibraryScheduler.CONTINUATION_TAG in info.tags)
        }
    }

    @Test
    fun aManualContinuationKeepsBothTags() {
        scheduler.enqueueFollowUp(ExistingWorkPolicy.KEEP, manual = true, continuation = true)
        val tags = infos(LibraryScheduler.FOLLOW_UP_WORK).single().tags
        assertTrue(LibraryScheduler.MANUAL_TAG in tags)
        assertTrue(LibraryScheduler.CONTINUATION_TAG in tags)
    }
}
