package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.provider.MediaStore
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import ng.tshia.tiggidytaggidy.heldWorkManager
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
        manager = heldWorkManager(context)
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
    fun triggerWatchesAudioWithDescendantsWithoutANetworkOrCharging() {
        scheduler.start(CheckInterval.DEFAULT)
        val info = infos(LibraryScheduler.TRIGGER_WORK).single()
        assertTrue(LibraryScheduler.TRIGGER_TAG in info.tags)
        assertEquals(NetworkType.NOT_REQUIRED, info.constraints.requiredNetworkType)
        assertFalse(info.constraints.requiresCharging())
        val trigger = info.constraints.contentUriTriggers.single()
        assertEquals(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, trigger.uri)
        assertTrue(trigger.isTriggeredForDescendants)
    }

    @Test
    fun periodicRunsAtTheIntervalWithoutANetworkOrCharging() {
        scheduler.start(CheckInterval.HOUR_12)
        val info = infos(LibraryScheduler.PERIODIC_WORK).single()
        assertEquals(TimeUnit.HOURS.toMillis(12), repeatMillis())
        assertEquals(NetworkType.NOT_REQUIRED, info.constraints.requiredNetworkType)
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
    fun followUpIsUniqueAndNeedsNoNetworkAndNoCharging() {
        scheduler.enqueueFollowUp(ExistingWorkPolicy.KEEP)
        scheduler.enqueueFollowUp(ExistingWorkPolicy.KEEP)
        val info = infos(LibraryScheduler.FOLLOW_UP_WORK).single()
        assertTrue(LibraryScheduler.FOLLOW_UP_TAG in info.tags)
        assertFalse(LibraryScheduler.TRIGGER_TAG in info.tags)
        assertEquals(NetworkType.NOT_REQUIRED, info.constraints.requiredNetworkType)
        assertFalse(info.constraints.requiresCharging())
        assertTrue(info.constraints.contentUriTriggers.isEmpty())
    }

    @Test
    fun aManualFollowUpCarriesItsTagAndNeedsNoNetwork() {
        scheduler.enqueueFollowUp(ExistingWorkPolicy.APPEND_OR_REPLACE, manual = true)
        val info = infos(LibraryScheduler.FOLLOW_UP_WORK).single()
        assertTrue(LibraryScheduler.MANUAL_TAG in info.tags)
        assertTrue(LibraryScheduler.FOLLOW_UP_TAG in info.tags)
        assertEquals(NetworkType.NOT_REQUIRED, info.constraints.requiredNetworkType)
        assertFalse(info.constraints.requiresCharging())
    }

    @Test
    fun theChargingRunIsUniqueAndRequiresChargingAndNoNetwork() {
        scheduler.enqueueWhenCharging()
        val first = infos(LibraryScheduler.CHARGING_WORK).single()
        scheduler.enqueueWhenCharging()
        val info = infos(LibraryScheduler.CHARGING_WORK).single()
        assertEquals(first.id, info.id)
        assertTrue(LibraryScheduler.CHARGING_TAG in info.tags)
        assertFalse(LibraryScheduler.MANUAL_TAG in info.tags)
        assertTrue(info.constraints.requiresCharging())
        assertEquals(NetworkType.NOT_REQUIRED, info.constraints.requiredNetworkType)
        assertTrue(info.constraints.contentUriTriggers.isEmpty())
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
    }

    @Test
    fun aDelayedChargingRunWaitsFifteenMinutesWithoutBeingASuccessorAndIsKeptOnce() {
        scheduler.enqueueWhenCharging(delayed = true)
        val info = infos(LibraryScheduler.CHARGING_WORK).single()
        assertEquals(15 * 60_000L, info.initialDelayMillis)
        assertTrue(info.constraints.requiresCharging())
        assertEquals(NetworkType.NOT_REQUIRED, info.constraints.requiredNetworkType)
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

    private fun lookups() = infos(LibraryScheduler.LOOKUPS_WORK)

    @Test
    fun theRunForTheLookupsWaitsForAnUnmeteredNetworkAndTheChargerAndIsKeptOnce() {
        scheduler.enqueueForLookups()
        val first = lookups().single()
        scheduler.enqueueForLookups()
        val info = lookups().single()
        assertEquals(first.id, info.id)
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
        assertTrue(LibraryScheduler.LOOKUPS_TAG in info.tags)
        assertFalse(LibraryScheduler.MANUAL_TAG in info.tags)
        assertEquals(NetworkType.UNMETERED, info.constraints.requiredNetworkType)
        assertTrue(info.constraints.requiresCharging())
        assertEquals(0L, info.initialDelayMillis)
    }

    @Test
    fun aManualRunForTheLookupsWaitsForTheNetworkOnlyAndTakesThePlaceOfAWaitingOne() {
        scheduler.enqueueForLookups()
        scheduler.enqueueForLookups(manual = true, anyNetwork = true)
        val info = lookups().single { !it.state.isFinished }
        assertTrue(LibraryScheduler.MANUAL_TAG in info.tags)
        assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
        assertFalse(info.constraints.requiresCharging())
        // The run after an automatic one does not take the manual one's place.
        scheduler.enqueueForLookups()
        assertEquals(info.id, lookups().single { !it.state.isFinished }.id)
    }

    @Test
    fun theSuccessorOfARunForTheLookupsQueuesBehindItFifteenMinutesLater() {
        scheduler.enqueueForLookups()
        scheduler.enqueueForLookups(successor = true)
        assertEquals(2, lookups().size)
        assertEquals(15 * 60_000L, lookups().maxOf { it.initialDelayMillis })
    }

    /** What release 12 queued: every job on a network without a data limit. */
    private fun enqueueAsRelease12() {
        val unmetered = { Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED) }
        fun run() = OneTimeWorkRequestBuilder<LibraryWorker>()
        manager.enqueueUniqueWork(
            LibraryScheduler.TRIGGER_WORK,
            ExistingWorkPolicy.KEEP,
            run()
                .setConstraints(
                    unmetered()
                        .addContentUriTrigger(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true)
                        .build(),
                )
                .addTag(LibraryScheduler.TRIGGER_TAG)
                .build(),
        )
        manager.enqueueUniquePeriodicWork(
            LibraryScheduler.PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<LibraryWorker>(4, TimeUnit.HOURS)
                .setConstraints(unmetered().build())
                .build(),
        )
        manager.enqueueUniqueWork(
            LibraryScheduler.FOLLOW_UP_WORK,
            ExistingWorkPolicy.KEEP,
            run()
                .setConstraints(unmetered().build())
                .addTag(LibraryScheduler.FOLLOW_UP_TAG)
                .addTag(LibraryScheduler.MANUAL_TAG)
                .build(),
        )
        manager.enqueueUniqueWork(
            LibraryScheduler.CHARGING_WORK,
            ExistingWorkPolicy.KEEP,
            run()
                .setConstraints(unmetered().setRequiresCharging(true).build())
                .setInitialDelay(15, TimeUnit.MINUTES)
                .addTag(LibraryScheduler.CHARGING_TAG)
                .build(),
        )
    }

    private val olderWorks =
        listOf(
            LibraryScheduler.TRIGGER_WORK,
            LibraryScheduler.PERIODIC_WORK,
            LibraryScheduler.FOLLOW_UP_WORK,
            LibraryScheduler.CHARGING_WORK,
        )

    @Test
    fun theJobsOfAnOlderVersionLoseTheirNetworkAndStayTheSameJobsOtherwise() {
        enqueueAsRelease12()
        val before = olderWorks.associateWith { infos(it).single() }
        assertTrue(
            before.values.all { it.constraints.requiredNetworkType == NetworkType.UNMETERED },
        )
        scheduler.followNetworkRule { false }
        for (work in olderWorks) {
            val old = before.getValue(work)
            val new = infos(work).single()
            assertEquals(work, old.id, new.id)
            assertEquals(work, NetworkType.NOT_REQUIRED, new.constraints.requiredNetworkType)
            assertEquals(work, old.tags, new.tags)
            assertEquals(work, old.initialDelayMillis, new.initialDelayMillis)
            assertEquals(work, old.periodicityInfo, new.periodicityInfo)
            assertEquals(
                work,
                old.constraints.requiresCharging(),
                new.constraints.requiresCharging(),
            )
            assertEquals(
                work,
                old.constraints.contentUriTriggers,
                new.constraints.contentUriTriggers,
            )
        }
    }

    @Test
    fun aRunForTheLookupsThatWaitsFollowsTheRuleOfItsKind() {
        scheduler.enqueueForLookups()
        val id = lookups().single().id
        fun networkAfter(rule: (Boolean) -> Boolean): NetworkType {
            scheduler.followNetworkRule(rule)
            val info = lookups().single()
            assertEquals(id, info.id)
            assertTrue(info.constraints.requiresCharging())
            return info.constraints.requiredNetworkType
        }
        assertEquals(NetworkType.CONNECTED, networkAfter { true })
        // Allowed for the owner's runs only: this one is none.
        assertEquals(NetworkType.UNMETERED, networkAfter { manual -> manual })
        scheduler.enqueueForLookups(manual = true)
        scheduler.followNetworkRule { manual -> manual }
        assertEquals(
            NetworkType.CONNECTED,
            lookups().single { !it.state.isFinished }.constraints.requiredNetworkType,
        )
    }

    @Test
    fun followingTheRuleStartsAndAddsNothing() {
        scheduler.followNetworkRule { true }
        assertEquals(
            emptyList<WorkInfo>(),
            (olderWorks + LibraryScheduler.LOOKUPS_WORK).flatMap { infos(it) },
        )
    }
}
