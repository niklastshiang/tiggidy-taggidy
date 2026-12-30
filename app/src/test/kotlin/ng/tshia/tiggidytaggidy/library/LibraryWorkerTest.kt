package ng.tshia.tiggidytaggidy.library

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.heldWorkManager
import ng.tshia.tiggidytaggidy.loudness.LoudnessMemory
import ng.tshia.tiggidytaggidy.loudness.Measured
import ng.tshia.tiggidytaggidy.pipeline.LyricsLater
import ng.tshia.tiggidytaggidy.pipeline.Pipeline
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.Service
import ng.tshia.tiggidytaggidy.pipeline.ServiceBreaker
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.tempo.Heard
import ng.tshia.tiggidytaggidy.tempo.TempoMemory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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

    override fun exists(uri: android.net.Uri) = true
}

private object NoProgress : Progress {
    override fun update(done: Int, total: Int) = Unit

    override fun clear() = Unit
}

private class RecordingNotice : PermissionNotice {
    val shown = mutableListOf<List<Requirement>>()
    var cleared = 0

    override fun show(missing: List<Requirement>) {
        shown += missing
    }

    override fun clear() {
        cleared++
    }
}

private class FiveSongs : MediaSource {
    override fun volumes() = setOf("v")

    override fun generation(volume: String) = 1L

    override fun rowsModifiedAbove(volume: String, generation: Long?) =
        (1..5).map {
            MediaRow(
                android.net.Uri.parse("content://media/external/audio/media/$it"),
                "Music/",
                "t$it.mp3",
                "audio/mpeg",
                1_000L * it,
                it.toLong(),
                false,
            )
        }

    override fun exists(uri: android.net.Uri) = true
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
    private var clock = 0L
    private var source: MediaSource? = null
    private var sink = SongSink { SinkResult.DONE }
    private val notice = RecordingNotice()
    private var lastParams: WorkerParameters? = null
    private var afterRuns = 0
    private val manualFlags = mutableListOf<Boolean>()
    private var workLeft = false
    private val events = mutableListOf<String>()
    private var restoreFails = false
    private val rows = mutableListOf<JournalRow>()
    private var journalWrite: (JournalRow) -> Unit = { rows += it }
    private var counts: () -> JournalCounts = { JournalCounts(queued = 3) }
    private var doors: () -> List<String> = { emptyList() }
    private var failedDue = false
    private var wall = 1_000L

    @Before
    fun setUp() {
        db = QueueDatabase(context, name)
        queue = SongQueue(db)
        manager = heldWorkManager(context)
    }

    @After
    fun cleanUp() {
        // The doors and the note of waiting lyrics are the process's (library-35).
        ng.tshia.tiggidytaggidy.pipeline.ServiceDoors.shared.lyricsLater.clear()
        ng.tshia.tiggidytaggidy.pipeline.ServiceDoors.shared.breaker.reset()
        db.close()
        context.deleteDatabase(name)
    }

    private var meteredAllowed: (Boolean) -> Boolean = { false }
    private var networkWaits: () -> Boolean = { false }
    private var networkAllows = false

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
                                    MediaIndex(source ?: NoSource { failing }, queue),
                                    queue,
                                    sink,
                                    { true },
                                    { permissions },
                                    { plugged },
                                    { WorkBudget({ clock }, 1_000L) },
                                    NoProgress,
                                )
                            },
                            LibraryScheduler(manager),
                            notice,
                            { plugged },
                            { workLeft },
                            {
                                events += "restore"
                                if (restoreFails) error("no grant")
                            },
                            journal = { journalWrite(it) },
                            leftNow = { counts() },
                            closedDoors = { doors() },
                            failedAndDue = { failedDue },
                            meteredAllowed = { meteredAllowed(it) },
                            wallClock = { wall.also { wall += 500 } },
                            keepModels = { events += "models" },
                            networkWaits = { networkWaits() },
                            networkAllows = { networkAllows },
                        ) { manual ->
                            afterRuns++
                            manualFlags += manual
                        }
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
    fun everyRunLooksAfterTheLyricsModels() = runBlocking {
        build().doWork()
        permissions = PermissionState(emptyMap(), false)
        build().doWork()
        failing = true
        build().doWork()
        assertEquals(3, events.count { it == "models" })
    }

    @Test
    fun theUnfinishedWritesAreUndoneBeforeAnyOtherWork() = runBlocking {
        source = FiveSongs()
        sink = SongSink {
            events += "song ${it.displayName}"
            SinkResult.DONE
        }
        build().doWork()
        assertEquals("restore", events.first())
        assertTrue(events.size > 1)
    }

    @Test
    fun aRestoreThatFailsIsLoggedAndTheRunGoesOn() = runBlocking {
        source = FiveSongs()
        restoreFails = true
        sink = SongSink {
            events += "song"
            SinkResult.DONE
        }
        assertEquals(ListenableWorker.Result.success(), build().doWork())
        assertEquals(listOf("restore", "models", "song"), events.take(3))
    }

    @Test
    fun everyRunThatEndsTellsTheOpenScreensOnce() = runBlocking {
        var ended = 0
        val job =
            launch(start = CoroutineStart.UNDISPATCHED) { RunSignal.ended.collect { ended++ } }
        build().doWork()
        assertEquals(1, ended)
        permissions = PermissionState(emptyMap(), false)
        build().doWork()
        assertEquals(2, ended)
        permissions = PermissionState(Requirement.entries.associateWith { true }, false)
        failing = true
        build().doWork()
        assertEquals(3, ended)
        job.cancel()
    }

    @Test
    fun pipelinesStepFollowsEveryRunThatGotPastThePermissions() = runBlocking {
        build().doWork()
        assertEquals(1, afterRuns)
        plugged = false
        build().doWork()
        assertEquals(2, afterRuns)
        permissions = PermissionState(emptyMap(), false)
        build().doWork()
        assertEquals(2, afterRuns)
        permissions = PermissionState(Requirement.entries.associateWith { true }, false)
        failing = true
        build().doWork()
        assertEquals(2, afterRuns)
    }

    @Test
    fun theStepAfterARunKnowsWhetherTheOwnerStartedIt() = runBlocking {
        build().doWork()
        build(LibraryScheduler.FOLLOW_UP_TAG).doWork()
        build(LibraryScheduler.FOLLOW_UP_TAG, LibraryScheduler.MANUAL_TAG).doWork()
        assertEquals(listOf(false, false, true), manualFlags)
    }

    @Test
    fun aManualRunHandsSongsOverUnpluggedAndAnAutomaticOneDoesNot() = runBlocking {
        source = FiveSongs()
        plugged = false
        var handed = 0
        sink = SongSink {
            handed++
            SinkResult.DONE
        }
        build().doWork()
        assertEquals(0, handed)
        build(LibraryScheduler.MANUAL_TAG).doWork()
        assertEquals(5, handed)
    }

    @Test
    fun theFollowUpOfAManualRunThatRanOutOfBudgetIsManualToo() = runBlocking {
        budgetRunsOut()
        build(LibraryScheduler.FOLLOW_UP_TAG, LibraryScheduler.MANUAL_TAG).doWork()
        assertTrue(LibraryScheduler.MANUAL_TAG in followUps().single().tags)
    }

    @Test
    fun theFollowUpAfterARunThatRanOutOfBudgetContinuesIt() = runBlocking {
        budgetRunsOut()
        build().doWork()
        val tags = followUps().single().tags
        assertTrue(LibraryScheduler.CONTINUATION_TAG in tags)
        assertFalse(LibraryScheduler.MANUAL_TAG in tags)
    }

    @Test
    fun theContinuationOfAManualRunStaysManual() = runBlocking {
        budgetRunsOut()
        build(LibraryScheduler.MANUAL_TAG).doWork()
        val tags = followUps().single().tags
        assertTrue(LibraryScheduler.CONTINUATION_TAG in tags)
        assertTrue(LibraryScheduler.MANUAL_TAG in tags)
    }

    @Test
    fun theContinuationOfAnyRunNeedsNoNetworkWhateverTheSwitchSays() = runBlocking {
        for (allowed in listOf(false, true)) {
            for (tags in listOf(emptyArray(), arrayOf(LibraryScheduler.MANUAL_TAG))) {
                meteredAllowed = { allowed }
                manager.cancelUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).result.get()
                budgetRunsOut()
                queue.requeueDone(queue.all().map { it.uri })
                build(*tags).doWork()
                assertEquals(
                    NetworkType.NOT_REQUIRED,
                    followUps().single { !it.state.isFinished }.constraints.requiredNetworkType,
                )
            }
        }
    }

    private fun lookupRuns() =
        manager.getWorkInfosForUniqueWork(LibraryScheduler.LOOKUPS_WORK).get()

    @Test
    fun aRunWithSongsThatWaitForANetworkQueuesOneRunForTheLookupsAtTheCharger() = runBlocking {
        networkWaits = { true }
        build().doWork()
        build().doWork()
        val run = lookupRuns().single()
        assertEquals(NetworkType.UNMETERED, run.constraints.requiredNetworkType)
        assertTrue(run.constraints.requiresCharging())
        assertFalse(LibraryScheduler.MANUAL_TAG in run.tags)
        assertEquals(JournalFollowUp.NETWORK, rows.last().followUp)
        assertNull(rows.last().whyNot)
    }

    @Test
    fun theLookupsAfterAnOwnersRunWaitForTheNetworkOnlyAndForAnyWhenItIsAllowed() = runBlocking {
        networkWaits = { true }
        meteredAllowed = { manual -> manual }
        build(LibraryScheduler.MANUAL_TAG).doWork()
        val run = lookupRuns().single()
        assertEquals(NetworkType.CONNECTED, run.constraints.requiredNetworkType)
        assertFalse(run.constraints.requiresCharging())
        assertTrue(LibraryScheduler.MANUAL_TAG in run.tags)
    }

    @Test
    fun aRunForTheLookupsWithSongsStillWaitingQueuesTheNextFifteenMinutesLater() = runBlocking {
        networkWaits = { true }
        build(LibraryScheduler.LOOKUPS_TAG).doWork()
        assertEquals(15 * 60_000L, lookupRuns().single().initialDelayMillis)
    }

    @Test
    fun anOwnersRunForTheLookupsThatHadANetworkIsFollowedByAnAutomaticOne() = runBlocking {
        networkWaits = { true }
        meteredAllowed = { manual -> manual }
        for ((allows, tag) in listOf(false to true, true to false)) {
            networkAllows = allows
            manager.cancelUniqueWork(LibraryScheduler.LOOKUPS_WORK).result.get()
            build(LibraryScheduler.LOOKUPS_TAG, LibraryScheduler.MANUAL_TAG).doWork()
            val run = lookupRuns().single { !it.state.isFinished }
            assertEquals(tag, LibraryScheduler.MANUAL_TAG in run.tags)
            assertEquals(!tag, run.constraints.requiresCharging())
            assertEquals(
                if (tag) NetworkType.CONNECTED else NetworkType.UNMETERED,
                run.constraints.requiredNetworkType,
            )
            assertEquals(15 * 60_000L, run.initialDelayMillis)
        }
        // The first run for the lookups after the owner's own one is theirs whatever the network.
        manager.cancelUniqueWork(LibraryScheduler.LOOKUPS_WORK).result.get()
        build(LibraryScheduler.MANUAL_TAG).doWork()
        val first = lookupRuns().single { !it.state.isFinished }
        assertTrue(LibraryScheduler.MANUAL_TAG in first.tags)
    }

    @Test
    fun withoutAWaitingSongAPermissionOrAReadableQueueNoRunForTheLookupsIsQueued() = runBlocking {
        build().doWork()
        networkWaits = { error("the table cannot be read") }
        assertEquals(ListenableWorker.Result.success(), build().doWork())
        networkWaits = { true }
        permissions = PermissionState(emptyMap(), false)
        build().doWork()
        assertEquals(0, lookupRuns().size)
    }

    @Test
    fun retryAndSynchroniseNowFollowUpsAreNoContinuationAndQueueSkippedSongsAgain() = runBlocking {
        source = FiveSongs()
        var handed = 0
        sink = SongSink {
            handed++
            SinkResult.SKIPPED
        }
        build().doWork()
        assertEquals(5, handed)
        build(LibraryScheduler.FOLLOW_UP_TAG).doWork()
        assertEquals(10, handed)
        build(LibraryScheduler.FOLLOW_UP_TAG, LibraryScheduler.MANUAL_TAG).doWork()
        assertEquals(15, handed)
    }

    @Test
    fun aContinuationDoesNotQueueSkippedSongsAgain() = runBlocking {
        source = FiveSongs()
        val handed = mutableListOf<String>()
        sink = SongSink {
            handed += it.displayName
            SinkResult.SKIPPED
        }
        build().doWork()
        handed.clear()
        build(LibraryScheduler.FOLLOW_UP_TAG, LibraryScheduler.CONTINUATION_TAG).doWork()
        assertEquals(emptyList<String>(), handed)
        build(
                LibraryScheduler.FOLLOW_UP_TAG,
                LibraryScheduler.CONTINUATION_TAG,
                LibraryScheduler.MANUAL_TAG,
            )
            .doWork()
        assertEquals(emptyList<String>(), handed)
        // The next run that is no continuation queues them again.
        build().doWork()
        assertEquals(5, handed.size)
    }

    @Test
    fun theFollowUpOfAnAutomaticRunIsNotManual() = runBlocking {
        budgetRunsOut()
        build().doWork()
        assertFalse(LibraryScheduler.MANUAL_TAG in followUps().single().tags)
    }

    @Test
    fun triggerRunRegistersTheTriggerAgain() = runBlocking {
        assertEquals(0, triggers().size)
        val result = build(LibraryScheduler.TRIGGER_TAG).doWork()
        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(1, triggers().size)
    }

    @Test
    fun theEndOfARunAndTheReEnqueueOfTheTriggerAskForNoCatchUpRun() = runBlocking {
        // library-43, "the app's own action does not trigger it": a trigger run, a periodic run
        // and a failing run each re-register the trigger and end, and none asks for the run
        // that is asked for at the start of the process or moves its time.
        build(LibraryScheduler.TRIGGER_TAG).doWork()
        build("something-else").doWork()
        failing = true
        build(LibraryScheduler.TRIGGER_TAG).doWork()
        assertEquals(
            0,
            manager.getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).get().size,
        )
        assertEquals(
            0L,
            context
                .getSharedPreferences("catch_up", Context.MODE_PRIVATE)
                .getLong("last_asked", 0L),
        )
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
    fun factoryUsesThePipelineWhileNoVariantSinkIsOn() {
        assertTrue(LibraryWorkerFactory(context).currentSink() is Pipeline)
    }

    @Test
    fun theFactorysWorkerRemovesTheOldLyricsModel() = runBlocking {
        val models = File(context.filesDir, "models").also { it.mkdirs() }
        File(models, "htdemucs.onnx").writeText("x")
        TestListenableWorkerBuilder<LibraryWorker>(context)
            .setWorkerFactory(LibraryWorkerFactory(context))
            .build()
            .doWork()
        assertEquals(0, models.list()!!.size)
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

    private fun chargingRuns() =
        manager.getWorkInfosForUniqueWork(LibraryScheduler.CHARGING_WORK).get()

    @Test
    fun aRunThatEndsUnpluggedWithWorkLeftQueuesOneRunForTheCharger() = runBlocking {
        plugged = false
        workLeft = true
        build().doWork()
        val first = chargingRuns().single()
        assertTrue(first.constraints.requiresCharging())
        assertTrue(LibraryScheduler.CHARGING_TAG in first.tags)
        build(LibraryScheduler.TRIGGER_TAG).doWork()
        assertEquals(first.id, chargingRuns().single().id)
    }

    @Test
    fun noRunForTheChargerWhenPluggedInOrWhenNothingIsLeft() = runBlocking {
        workLeft = true
        build().doWork()
        plugged = false
        workLeft = false
        build().doWork()
        assertEquals(0, chargingRuns().size)
    }

    @Test
    fun aRunThatWasPluggedInButEndedUnpluggedWithWorkLeftQueuesOne() = runBlocking {
        source = FiveSongs()
        workLeft = true
        sink = SongSink {
            plugged = false
            SinkResult.DONE
        }
        build().doWork()
        assertEquals(1, chargingRuns().size)
    }

    private val fifteenMinutes = 15 * 60_000L

    private fun aSong(id: Int, generation: Long) =
        Song(
            android.net.Uri.parse("content://media/external/audio/media/$id"),
            "Music/",
            "t$id.mp3",
            "audio/mpeg",
            1_000L,
            generation,
        )

    // library-36, F1: the ways a run can end, each with what it queues for a service that did not
    // answer (SPEC-library, "A retry also while plugged in").

    @Test
    fun aRunThatEndsPluggedInWhileAServiceDidNotAnswerQueuesTheDelayedRunForTheCharger() =
        runBlocking {
            failedDue = true
            build().doWork()
            val run = chargingRuns().single()
            assertTrue(run.constraints.requiresCharging())
            assertTrue(LibraryScheduler.CHARGING_TAG in run.tags)
            assertEquals(fifteenMinutes, run.initialDelayMillis)
            assertEquals(JournalFollowUp.CHARGING, last().followUp)
            assertNull(last().whyNot)
            // The same run again does not queue a second one.
            build(LibraryScheduler.TRIGGER_TAG).doWork()
            assertEquals(1, chargingRuns().size)
        }

    @Test
    fun noRetryWhileEveryDoorIsOpenAndNoLyricsWait() = runBlocking {
        failedDue = false
        build().doWork()
        assertEquals(0, chargingRuns().size)
        assertEquals(JournalFollowUp.NONE, last().followUp)
        assertEquals(JournalWhyNot.PLUGGED, last().whyNot)
    }

    @Test
    fun theRetryOfTheChargingRunQueuesBehindItselfAndWaitsToo() = runBlocking {
        failedDue = true
        build().doWork()
        build(LibraryScheduler.CHARGING_TAG).doWork()
        val runs = chargingRuns()
        assertEquals(2, runs.size)
        // The second retry of the chain waits longer than the first (review fix F2).
        assertEquals(
            listOf(fifteenMinutes, 60 * 60_000L),
            runs.map { it.initialDelayMillis }.sorted(),
        )
    }

    private val seenRuns = mutableSetOf<java.util.UUID>()

    private fun allKnown(queued: Int) = JournalCounts(queued, 0, 0, 0, 0, 0, 0, 0, 0)

    /** The waits, in minutes, of the runs queued since the last call. */
    private fun newWaits(): List<Long> =
        chargingRuns()
            .filter { seenRuns.add(it.id) }
            .sortedBy { it.id }
            .map { it.initialDelayMillis / 60_000L }

    @Test
    fun theRetriesOfAServiceThatStaysDownGrowInWaitAndEndAfterThree() = runBlocking {
        failedDue = true
        build().doWork()
        val waits = newWaits().toMutableList()
        repeat(5) {
            build(LibraryScheduler.CHARGING_TAG).doWork()
            waits += newWaits()
        }
        assertEquals(listOf(15L, 60L, 240L), waits)
        assertEquals(JournalFollowUp.NONE, last().followUp)
        assertEquals(JournalWhyNot.RETRIES_USED, last().whyNot)
    }

    @Test
    fun progressAManualRunAPeriodicRunAndARetryThatFindsNothingStartTheCountAgain() = runBlocking {
        failedDue = true
        counts = { allKnown(queued = 3) }
        build().doWork()
        assertEquals(listOf(15L), newWaits())
        build(LibraryScheduler.CHARGING_TAG).doWork()
        assertEquals(listOf(60L), newWaits())
        // Fewer songs left than at the last retry: the next wait is the first again.
        counts = { allKnown(queued = 1) }
        build(LibraryScheduler.CHARGING_TAG).doWork()
        assertEquals(listOf(15L), newWaits())
        counts = { allKnown(queued = 3) }
        // A manual run, a periodic run (no tag), a trigger run and a continuation each start the
        // count again, also when the retries were used up.
        val starts = listOf(LibraryScheduler.MANUAL_TAG, null, LibraryScheduler.TRIGGER_TAG)
        for (tag in starts) {
            repeat(4) { build(LibraryScheduler.CHARGING_TAG).doWork() }
            newWaits()
            assertEquals(JournalWhyNot.RETRIES_USED, last().whyNot)
            // The retry that waited has run by now (a waiting one would be kept).
            manager.cancelUniqueWork(LibraryScheduler.CHARGING_WORK).result.get()
            if (tag == null) build().doWork() else build(tag).doWork()
            assertEquals(listOf(15L), newWaits())
        }
        // A retry that finds every door open ends the chain.
        build(LibraryScheduler.CHARGING_TAG).doWork()
        newWaits()
        failedDue = false
        build(LibraryScheduler.CHARGING_TAG).doWork()
        failedDue = true
        build(LibraryScheduler.CHARGING_TAG).doWork()
        assertEquals(listOf(15L), newWaits())
    }

    @Test
    fun songsStayWorkLeftAndTheNextPeriodicRunHandsThemOverWhenTheRetriesAreUsedUp() = runBlocking {
        failedDue = true
        build().doWork()
        repeat(4) { build(LibraryScheduler.CHARGING_TAG).doWork() }
        assertEquals(JournalWhyNot.RETRIES_USED, last().whyNot)
        // A song arrives; the periodic run looks at it although no retry is queued any more.
        source = FiveSongs()
        var handed = 0
        sink = SongSink {
            handed++
            SinkResult.DONE
        }
        build().doWork()
        assertTrue(handed > 0)
    }

    @Test
    fun theJobAndTheServiceShareOneCountAndCannotKeepEachOtherAlive() = runBlocking {
        failedDue = true
        counts = { allKnown(queued = 3) }
        build().doWork()
        // The service asks twice more (a loop that fails at once), as a run of the job started it.
        val services = mutableListOf<ng.tshia.tiggidytaggidy.pipeline.JournalingService>()
        repeat(3) {
            val controller =
                org.robolectric.Robolectric.buildService(
                        ng.tshia.tiggidytaggidy.pipeline.JournalingService::class.java,
                    )
                    .create()
            val service = controller.get()
            service.workLeft = true
            service.left = ng.tshia.tiggidytaggidy.pipeline.counts(queued = 3)
            service.gate.complete(ng.tshia.tiggidytaggidy.pipeline.LoopEnd.MODEL)
            controller.startCommand(0, 1)
            kotlinx.coroutines.withTimeout(5_000) { service.running?.join() }
            services += service
        }
        assertEquals(listOf(listOf(60L), listOf(240L), emptyList()), services.map { it.delays })
        // The job's own retry finds the count used up too.
        newWaits()
        build(LibraryScheduler.CHARGING_TAG).doWork()
        assertEquals(emptyList<Long>(), newWaits())
        assertEquals(JournalWhyNot.RETRIES_USED, last().whyNot)
    }

    @Test
    fun aManualRunThatEndsPluggedInWhileAServiceDidNotAnswerAsksAgainToo() = runBlocking {
        failedDue = true
        build(LibraryScheduler.MANUAL_TAG).doWork()
        assertEquals(fifteenMinutes, chargingRuns().single().initialDelayMillis)
        assertEquals(JournalFollowUp.CHARGING, last().followUp)
    }

    @Test
    fun aRunThatRanOutOfBudgetQueuesItsContinuationAndTheRetry() = runBlocking {
        failedDue = true
        budgetRunsOut()
        build().doWork()
        assertEquals(1, followUps().size)
        assertEquals(1, chargingRuns().size)
        assertEquals(JournalFollowUp.FOLLOW_UP, last().followUp)
    }

    @Test
    fun noRetryWhileAPermissionIsMissingOrTheRunFailed() = runBlocking {
        failedDue = true
        permissions = PermissionState(emptyMap(), false)
        build().doWork()
        permissions = PermissionState(Requirement.entries.associateWith { true }, false)
        failing = true
        build().doWork()
        assertEquals(0, chargingRuns().size)
    }

    @Test
    fun aRunThatWasCancelledQueuesNoRetry() {
        source = FiveSongs()
        failedDue = true
        val entered = kotlinx.coroutines.CompletableDeferred<Unit>()
        sink = SongSink {
            entered.complete(Unit)
            kotlinx.coroutines.CompletableDeferred<Unit>().await()
            SinkResult.DONE
        }
        runBlocking {
            val job = launch { build().doWork() }
            entered.await()
            job.cancelAndJoin()
        }
        assertEquals(0, chargingRuns().size)
    }

    // library-36, F5: the songs set aside are work left, with the filter of the queue's next.

    @Test
    fun workLeftCountsASongSetAsideWithTheFilterOfNext() {
        queue.enqueue("v", listOf(aSong(1, 1)), 1L)
        queue.enqueue("v", listOf(aSong(2, 2)), 2L)
        queue.markDone(aSong(2, 2))
        queue.setAside(listOf(aSong(1, 1)))
        // Song 1 is backlog (the first fill), set aside, and the only one left.
        assertTrue(workLeft(queue, true) { 0 })
        assertFalse(workLeft(queue, false) { 0 })
        queue.enqueue("v", listOf(aSong(3, 3)), 3L)
        queue.setAside(listOf(aSong(3, 3)))
        assertTrue(workLeft(queue, false) { 0 })
        queue.returnSetAside()
        queue.markDone(aSong(1, 1))
        queue.markDone(aSong(3, 3))
        assertFalse(workLeft(queue, true) { 0 })
    }

    @Test
    fun aSongThatWaitsForTheAppsGrantIsNoWorkLeft() {
        queue.enqueue("v", listOf(aSong(1, 1)), 1L)
        queue.markWaiting(aSong(1, 1))
        assertFalse(workLeft(queue, true) { 0 })
    }

    @Test
    fun theFactorysWorkLeftCountsASongSetAsideAndNotOneThatWaitsForTheApp() {
        val factory = LibraryWorkerFactory(context)
        queue.enqueue("v", listOf(aSong(1, 1)), 1L)
        queue.markDone(aSong(1, 1))
        queue.enqueue("v", listOf(aSong(2, 2)), 2L)
        queue.setAside(listOf(aSong(2, 2)))
        assertTrue(factory.workLeft(db))
        existingSongsStore(context).workOnExisting = false
        // Song 2 is new, so the setting does not leave it out.
        assertTrue(factory.workLeft(db))
        queue.returnSetAside()
        queue.markWaiting(aSong(2, 2))
        assertFalse(factory.workLeft(db))
    }

    @Test
    fun anUnpluggedRunWithOnlySongsSetAsideQueuesTheRunForTheChargerAndThatRunTriesThemAgain() =
        runBlocking {
            queue.enqueue("v", listOf(aSong(1, 1)), 1L)
            queue.setAside(listOf(aSong(1, 1)))
            workLeft = workLeft(queue, true) { 0 }
            plugged = false
            build().doWork()
            assertTrue(chargingRuns().single().constraints.requiresCharging())
            assertEquals(JournalFollowUp.CHARGING, last().followUp)
            // The charger comes: the run finds nothing else queued and tries the song once more;
            // a song that arrives in this state is handed over first (the way back to work).
            plugged = true
            queue.enqueue("v", listOf(aSong(2, 2)), 2L)
            val seen = mutableListOf<String>()
            sink = SongSink {
                seen += it.displayName
                SinkResult.DONE
            }
            build(LibraryScheduler.CHARGING_TAG).doWork()
            assertEquals(listOf("t2.mp3", "t1.mp3"), seen)
            assertEquals(QueueState.DONE, queue.state(aSong(1, 1)))
            // Plugged in at its end, the charging run asks for nothing because of such songs.
            assertEquals(1, chargingRuns().size)
        }

    @Test
    fun aRunPluggedInWithSongsSetAsideAsksForNoRunBecauseOfThem() = runBlocking {
        queue.enqueue("v", listOf(aSong(1, 1)), 1L)
        queue.setAside(listOf(aSong(1, 1)))
        workLeft = workLeft(queue, true) { 0 }
        sink = SongSink { SinkResult.SKIPPED }
        build().doWork()
        assertEquals(0, chargingRuns().size)
    }

    @Test
    fun theFactorysRetryAsksForTheServicesAnswerAndTheNoteOfWaitingLyrics() {
        val factory = LibraryWorkerFactory(context)
        assertFalse(factory.failedNow())
        factory.lyricsLater.add(aSong(1, 1).uri)
        assertTrue(factory.failedNow())
    }

    @Test
    fun aManualRunQueuesNoRunForTheCharger() = runBlocking {
        plugged = false
        workLeft = true
        build(LibraryScheduler.MANUAL_TAG).doWork()
        build(LibraryScheduler.FOLLOW_UP_TAG, LibraryScheduler.MANUAL_TAG).doWork()
        assertEquals(0, chargingRuns().size)
    }

    @Test
    fun noRunForTheChargerWhileAPermissionIsMissingOrTheRunFailed() = runBlocking {
        plugged = false
        workLeft = true
        permissions = PermissionState(emptyMap(), false)
        build().doWork()
        permissions = PermissionState(Requirement.entries.associateWith { true }, false)
        failing = true
        build().doWork()
        assertEquals(0, chargingRuns().size)
    }

    @Test
    fun theChargingRunQueuesNothingWhenItEndsPluggedInAndOneMoreWhenUnplugged() = runBlocking {
        workLeft = true
        build(LibraryScheduler.CHARGING_TAG).doWork()
        assertEquals(0, chargingRuns().size)
        plugged = false
        build(LibraryScheduler.CHARGING_TAG).doWork()
        assertEquals(1, chargingRuns().size)
    }

    @Test
    fun onlyTheChargingRunsOwnSuccessorWaitsSoThatItDoesNotStartItselfForEver() = runBlocking {
        // WorkManager may take the phone for charging ("full") when the plug is already out.
        plugged = false
        workLeft = true
        build().doWork()
        assertEquals(0L, chargingRuns().single().initialDelayMillis)
        manager.cancelUniqueWork(LibraryScheduler.CHARGING_WORK).result.get()
        manager.pruneWork().result.get()
        build(LibraryScheduler.CHARGING_TAG).doWork()
        assertEquals(15 * 60_000L, chargingRuns().single().initialDelayMillis)
    }

    @Test
    fun workIsLeftWhenSongsAreQueuedOrWaitForAlignmentAndRespectsTheBacklogSetting() {
        val song = { id: Int ->
            Song(
                android.net.Uri.parse("content://media/external/audio/media/$id"),
                "Music/",
                "t$id.mp3",
                "audio/mpeg",
                1_000L,
                1L,
            )
        }
        assertFalse(workLeft(queue, true) { 0 })
        queue.enqueue("v", listOf(song(1)), 1L)
        assertTrue(workLeft(queue, true) { 0 })
        // The first fill is backlog: without existing songs nothing is left of it.
        assertFalse(workLeft(queue, false) { 0 })
        assertTrue(workLeft(queue, false) { 2 })
        queue.markDone(song(1))
        assertFalse(workLeft(queue, true) { 0 })
        assertTrue(workLeft(queue, true) { 1 })
    }

    @Test
    fun songsStillDueBecauseAServiceDidNotAnswerAreWorkLeftForTheNextCharge() {
        // Before the change such a song stayed queued, and the unplugged job queued a run for the
        // charger; now it is not queued, so the failure itself says there is work (SPEC-pipeline).
        assertFalse(workLeft(queue, true) { 0 })
        assertTrue(workLeft(queue, true, failedAndDue = { true }) { 0 })
        assertFalse(workLeft(queue, true, failedAndDue = { false }) { 0 })
    }

    @Test
    fun aClosedDoorWithSongsDueIsWorkLeftAndAnOpenOneOrNoSongIsNot() {
        val due = mutableListOf<android.net.Uri>()
        val breaker = ServiceBreaker { 0L }
        val factory = LibraryWorkerFactory(context)
        assertFalse(factory.failedAndDue(breaker) { due })
        breaker.guard<String?>(Service.COVER_ARCHIVE, { it }, { it }) { "HTTP 503" }
        // A closed door but nothing due: nothing to come back for.
        assertFalse(factory.failedAndDue(breaker) { due })
        due += android.net.Uri.parse("content://media/external/audio/media/1")
        assertTrue(factory.failedAndDue(breaker) { due })
        // Half open after a new run: the next run asks first, no follow-up for the charger needed.
        breaker.reset()
        assertFalse(factory.failedAndDue(breaker) { due })
    }

    @Test
    fun aSongWhoseLyricsWaitForAServiceThatDidNotAnswerIsWorkLeftWithoutAClosedDoor() {
        // LRCLIB failed once (no door closed yet); the song ends skipped, so only this says there
        // is work for the charger. Songs due for other reasons are not counted by it.
        val breaker = ServiceBreaker { 0L }
        val factory = LibraryWorkerFactory(context)
        val later = LyricsLater()
        assertFalse(factory.failedAndDue(breaker, later) { emptyList() })
        later.add(android.net.Uri.parse("content://media/external/audio/media/1"))
        assertTrue(factory.failedAndDue(breaker, later) { emptyList() })
        // A new run asks again and notes anew what still has no answer: it never goes on alone.
        later.clear()
        assertFalse(factory.failedAndDue(breaker, later) { emptyList() })
    }

    @Test
    fun theWorkersNoteAndThePipelinesNoteOfWaitingLyricsAreOneObject() {
        val factory = LibraryWorkerFactory(context)
        val pipeline = factory.currentSink() as ng.tshia.tiggidytaggidy.pipeline.Pipeline
        assertSame(factory.lyricsLater, pipeline.lyricsLater)
        assertFalse(factory.workLeft(db))
        // What the pipeline notes is work left for the follow-up run, as the worker counts it.
        pipeline.lyricsLater.add(android.net.Uri.parse("content://media/external/audio/media/1"))
        assertTrue(factory.workLeft(db))
    }

    @Test
    fun aNewRunStartsWithoutTheNoteOfTheLastOne() {
        val factory = LibraryWorkerFactory(context)
        factory.lyricsLater.add(android.net.Uri.parse("content://media/external/audio/media/1"))
        assertTrue(factory.workLeft(db))
        factory.startOfRun()
        assertFalse(factory.workLeft(db))
    }

    @Test
    fun theFactoryAsksTheQueueAndTheMemoryOfTheGivenDatabaseForWork() {
        val factory = LibraryWorkerFactory(context)
        assertFalse(factory.workLeft(db))
        queue.enqueue(
            "v",
            listOf(
                Song(
                    android.net.Uri.parse("content://media/external/audio/media/1"),
                    "Music/",
                    "t1.mp3",
                    "audio/mpeg",
                    1_000L,
                    1L,
                ),
            ),
            1L,
        )
        assertTrue(factory.workLeft(db))
    }

    @Test
    fun aSongToCheckIsWorkLeftForTheChargerWhileLyricsAreWanted() {
        val song =
            Song(
                android.net.Uri.parse("content://media/external/audio/media/1"),
                "Music/",
                "t1.mp3",
                "audio/mpeg",
                1_000L,
                1L,
            )
        queue.enqueue("v", listOf(song), 1L)
        queue.markDone(song)
        val factory = LibraryWorkerFactory(context)
        assertFalse(factory.workLeft(db))
        PipelineMemory(db)
            .rememberCheck(song.uri, FileStamp(1, 2, 3), listOf(TimedLine(1_000u, "la")))
        assertTrue(factory.workLeft(db))
        // The existing songs are left alone when the setting says so (the first fill is backlog).
        existingSongsStore(context).workOnExisting = false
        assertFalse(factory.workLeft(db))
        existingSongsStore(context).workOnExisting = true
        settingsStore(context).setOnBar(BarItem.SYNCED_LYRICS, false)
        assertFalse(factory.workLeft(db))
    }

    @Test
    fun aSongToCheckForDamageAndFakeQualityIsWorkLeftForTheCharger() {
        // SPEC-quality-check 1 and 6: due is "no verdict for the stamp", whatever the bar says.
        val row = TestRows.complete(1).copy(origin = Origin.BACKLOG)
        SongIndex(db).put(row)
        TempoMemory(db).remember(row.uri, row.stamp, Heard.NoTempo)
        val factory = LibraryWorkerFactory(context)
        assertTrue(factory.workLeft(db))
        // Existing songs only while the setting says so, as for the tempo.
        existingSongsStore(context).workOnExisting = false
        assertFalse(factory.workLeft(db))
        existingSongsStore(context).workOnExisting = true
        // Taken back: the job leaves the song alone, but its file is still to be checked, which
        // waits for the charger (SPEC-quality-check 8); once it is, nothing waits any more.
        PipelineMemory(db).rememberTakingBack(row.uri)
        assertTrue(factory.workLeft(db))
        QualityMemory(db).rememberUnsupported(row.uri, row.stamp)
        assertFalse(factory.workLeft(db))
        PipelineMemory(db).forget(row.uri)
        assertFalse(factory.workLeft(db))
        // An outside change (another stamp) makes it due again.
        SongIndex(db).put(row.copy(stamp = row.stamp.copy(generationModified = 99)))
        TempoMemory(db).remember(row.uri, row.stamp.copy(generationModified = 99), Heard.NoTempo)
        assertTrue(factory.workLeft(db))
    }

    @Test
    fun aSongToMeasureIsWorkLeftForTheChargerWhileBpmIsWanted() {
        val row = TestRows.complete(1).copy(origin = Origin.BACKLOG)
        SongIndex(db).put(row)
        QualityMemory(db).rememberUnsupported(row.uri, row.stamp)
        val factory = LibraryWorkerFactory(context)
        assertTrue(factory.workLeft(db))
        existingSongsStore(context).workOnExisting = false
        assertFalse(factory.workLeft(db))
        existingSongsStore(context).workOnExisting = true
        settingsStore(context).setOnBar(BarItem.BPM, false)
        assertFalse(factory.workLeft(db))
        settingsStore(context).setOnBar(BarItem.BPM, true)
        // Taken back: the job leaves the song alone, so nothing waits for a charger.
        PipelineMemory(db).rememberTakingBack(row.uri)
        assertFalse(factory.workLeft(db))
        PipelineMemory(db).forget(row.uri)
        assertTrue(factory.workLeft(db))
        TempoMemory(db).remember(row.uri, row.stamp, Heard.NoTempo)
        assertFalse(factory.workLeft(db))
    }

    @Test
    fun aSongToMeasureForItsLoudnessIsWorkLeftForTheChargerWhileItIsWanted() {
        val row = TestRows.complete(1).copy(origin = Origin.BACKLOG, trackGain = null)
        SongIndex(db).put(row)
        QualityMemory(db).rememberUnsupported(row.uri, row.stamp)
        TempoMemory(db).remember(row.uri, row.stamp, Heard.NoTempo)
        val factory = LibraryWorkerFactory(context)
        // Off the bar, as it is at first.
        assertFalse(factory.workLeft(db))
        assertEquals(0, songsLeftNow(context, db).loudness)
        settingsStore(context).setOnBar(BarItem.LOUDNESS, true)
        assertTrue(factory.workLeft(db))
        assertEquals(1, songsLeftNow(context, db).loudness)
        existingSongsStore(context).workOnExisting = false
        assertFalse(factory.workLeft(db))
        existingSongsStore(context).workOnExisting = true
        // Taken back: the job leaves the song alone, so nothing waits for a charger.
        PipelineMemory(db).rememberTakingBack(row.uri)
        assertFalse(factory.workLeft(db))
        PipelineMemory(db).forget(row.uri)
        assertTrue(factory.workLeft(db))
        LoudnessMemory(db).remember(row.uri, row.stamp, Measured.None)
        assertFalse(factory.workLeft(db))
        assertEquals(0, songsLeftNow(context, db).loudness)
    }

    private fun maest(present: Boolean) {
        val file =
            File(
                File(context.filesDir, "models").apply { mkdirs() },
                "discogs-maest-30s-pw-73e-ts-quantized.onnx",
            )
        if (present) file.writeBytes(byteArrayOf(1)) else file.delete()
    }

    private fun aSongOnlyTheServiceCanHear(): IndexedSong {
        // Bar items and tags are met but the genre; MusicBrainz had none (asked).
        val row = TestRows.complete(1).copy(genre = null)
        SongIndex(db).put(row)
        TempoMemory(db).remember(row.uri, row.stamp, Heard.NoTempo)
        QualityMemory(db).rememberUnsupported(row.uri, row.stamp)
        GenreMoodMemory(db).remember(row.uri, row.stamp, genre = Field.asked())
        return row
    }

    @Test
    fun aSongOnlyTheServiceCanHearForItsGenreIsWorkLeftForTheCharger() {
        maest(true)
        aSongOnlyTheServiceCanHear()
        assertTrue(
            "a song toHear() returns is work left for the charger",
            LibraryWorkerFactory(context).workLeft(db),
        )
    }

    @Test
    fun aSongTheServiceCannotHearYetBecauseTheGenreModelIsMissingIsNoWorkLeft() {
        maest(false)
        aSongOnlyTheServiceCanHear()
        assertFalse(
            "without the MAEST file the service cannot hear: nothing is left for the charger",
            LibraryWorkerFactory(context).workLeft(db),
        )
    }

    @Test
    fun theAppsOwnWriteOfAHeardGenreEndsTheWorkLeft() {
        maest(true)
        val row = aSongOnlyTheServiceCanHear()
        assertTrue(LibraryWorkerFactory(context).workLeft(db))
        // The service heard "Rock" and wrote it: the row has it, the memory says written.
        SongIndex(db).put(row.copy(genre = "Rock"))
        GenreMoodMemory(db).remember(row.uri, row.stamp, genre = Field.found(listOf("Rock")))
        GenreMoodMemory(db).markWritten(row.uri, row.stamp, genre = true)
        assertFalse(
            "the genre is written: the song is no work left",
            LibraryWorkerFactory(context).workLeft(db),
        )
    }

    private fun followUps() =
        manager.getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).get()

    private fun budgetRunsOut() {
        source = FiveSongs()
        sink = SongSink {
            clock += 600L
            SinkResult.DONE
        }
    }

    @Test
    fun aRunThatRanOutOfBudgetQueuesAFollowUp() = runBlocking {
        budgetRunsOut()
        build().doWork()
        assertEquals(1, followUps().size)
        assertTrue(LibraryScheduler.FOLLOW_UP_TAG in followUps().single().tags)
    }

    @Test
    fun otherOutcomesQueueNoFollowUp() = runBlocking {
        build().doWork()
        plugged = false
        build().doWork()
        permissions = PermissionState(emptyMap(), false)
        build().doWork()
        failing = true
        build().doWork()
        source = FiveSongs()
        failing = false
        plugged = true
        permissions = PermissionState(Requirement.entries.associateWith { true }, false)
        sink = SongSink { SinkResult.NOT_READY }
        build().doWork()
        assertEquals(0, followUps().size)
    }

    @Test
    fun aFollowUpRunThatRanOutOfBudgetAppendsAnotherOne() = runBlocking {
        budgetRunsOut()
        build().doWork()
        clock = 0L
        build(LibraryScheduler.FOLLOW_UP_TAG).doWork()
        assertEquals(2, followUps().size)
    }

    @Test
    fun aMissingPermissionShowsTheNoticeWithExactlyTheMissingList() = runBlocking {
        permissions =
            PermissionState(
                Requirement.entries.associateWith { it != Requirement.MANAGE_MEDIA },
                false,
            )
        build().doWork()
        assertEquals(listOf(listOf(Requirement.MANAGE_MEDIA)), notice.shown)
        assertEquals(0, notice.cleared)
    }

    @Test
    fun aCompleteRunClearsTheNotice() = runBlocking {
        build().doWork()
        assertEquals(1, notice.cleared)
        plugged = false
        build().doWork()
        assertEquals(2, notice.cleared)
        assertTrue(notice.shown.isEmpty())
    }

    @Test
    fun aRunThatHandedOverClearsTheNotice() = runBlocking {
        budgetRunsOut()
        build().doWork()
        assertEquals(1, notice.cleared)
        assertTrue(notice.shown.isEmpty())
    }

    @Test
    fun aFailedRunTouchesNoNotice() = runBlocking {
        failing = true
        build().doWork()
        assertEquals(0, notice.cleared)
        assertTrue(notice.shown.isEmpty())
    }

    private fun last() = rows.last()

    @Test
    fun aRowForTheRunThatFoundAPermissionMissing() = runBlocking {
        permissions = PermissionState(emptyMap(), false)
        build().doWork()
        val row = last()
        assertEquals(JournalKind.JOB, row.kind)
        assertEquals("PermissionMissing", row.outcome)
        assertNull(row.stop)
        assertEquals(JournalFollowUp.NONE, row.followUp)
        assertEquals(JournalWhyNot.PERMISSION_MISSING, row.whyNot)
        assertEquals(1_000L, row.started)
        assertTrue(row.ended > row.started)
    }

    @Test
    fun aRowForARunThatOnlyQueuedAndWaitsForTheCharger() = runBlocking {
        plugged = false
        workLeft = true
        build().doWork()
        assertEquals("QueuedOnly", last().outcome)
        assertEquals(JournalFollowUp.CHARGING, last().followUp)
        assertNull(last().whyNot)
        assertEquals(JournalCounts(queued = 3), last().left)
    }

    @Test
    fun aRowSaysWhyNoRunWasQueued() = runBlocking {
        plugged = false
        workLeft = false
        build().doWork()
        assertEquals(JournalWhyNot.NOTHING_LEFT, last().whyNot)
        plugged = true
        workLeft = true
        build().doWork()
        assertEquals(JournalWhyNot.PLUGGED, last().whyNot)
        build(LibraryScheduler.MANUAL_TAG).doWork()
        assertEquals(JournalWhyNot.MANUAL, last().whyNot)
        assertTrue(last().manual)
        assertFalse(rows.first().manual)
    }

    @Test
    fun aRowForARunThatEndedEmptyBudgetUnpluggedAndNotReady() = runBlocking {
        source = FiveSongs()
        build().doWork()
        assertEquals("HandedOver", last().outcome)
        assertEquals("EMPTY", last().stop)
        assertEquals(5, last().done)

        sink = SongSink {
            clock += 2_000L
            SinkResult.DONE
        }
        queue.requeueDone(queue.all().map { it.uri })
        build().doWork()
        assertEquals("BUDGET", last().stop)
        assertEquals(1, last().done)
        assertEquals(JournalFollowUp.FOLLOW_UP, last().followUp)

        clock = 0
        sink = SongSink {
            plugged = false
            SinkResult.DONE
        }
        workLeft = true
        build().doWork()
        assertEquals("UNPLUGGED", last().stop)
        assertEquals(JournalFollowUp.CHARGING, last().followUp)

        plugged = true
        sink = SongSink { SinkResult.NOT_READY }
        build().doWork()
        assertEquals("SINK_NOT_READY", last().stop)
        assertEquals(0, last().done)
    }

    @Test
    fun aRowForARunThatThrewSaysFailed() = runBlocking {
        failing = true
        assertEquals(ListenableWorker.Result.success(), build().doWork())
        assertEquals("failed", last().outcome)
        assertNull(last().stop)
        assertEquals(JournalWhyNot.RUN_FAILED, last().whyNot)
        assertEquals(0, last().done)
    }

    @Test
    fun aRunThatWasCancelledLeavesARowSayingSo() {
        // Claude's choice: a cancelled coroutine can still write, a killed process cannot.
        source = FiveSongs()
        val entered = kotlinx.coroutines.CompletableDeferred<Unit>()
        sink = SongSink {
            entered.complete(Unit)
            kotlinx.coroutines.CompletableDeferred<Unit>().await()
            SinkResult.DONE
        }
        runBlocking {
            val job = launch { build().doWork() }
            entered.await()
            job.cancelAndJoin()
        }
        assertEquals("cancelled", last().outcome)
    }

    @Test
    fun aRunKilledBeforeItsEndLeavesNoRow() = runBlocking {
        source = FiveSongs()
        val journal = RunJournal(db)
        val during = mutableListOf<Int>()
        sink = SongSink {
            during += journal.last(10).size
            SinkResult.DONE
        }
        build().doWork()
        assertEquals(listOf(0, 0, 0, 0, 0), during)
    }

    @Test
    fun aJournalThatCannotBeWrittenLeavesTheRunsResultAsItWas() = runBlocking {
        source = FiveSongs()
        journalWrite = { error("disk full") }
        assertEquals(ListenableWorker.Result.success(), build().doWork())
        assertEquals(1, afterRuns)
        assertEquals(5, queue.all().count { queue.state(it) == QueueState.DONE })
        assertTrue(triggers().isNotEmpty())
    }

    @Test
    fun aCountThatCannotBeReadIsUnknownAndTheDoorsAreNamed() = runBlocking {
        counts = { error("db down") }
        doors = { listOf("LRCLIB", "AcoustID") }
        build().doWork()
        assertEquals(JournalCounts(), last().left)
        assertEquals(listOf("LRCLIB", "AcoustID"), last().closed)
        doors = { error("breaker") }
        build().doWork()
        assertEquals(emptyList<String>(), last().closed)
    }

    @Test
    fun noRowHoldsATitleOrAUri() = runBlocking {
        source = FiveSongs()
        val real = RunJournal(db)
        journalWrite = { real.append(it) }
        doors = { listOf("LRCLIB") }
        build().doWork()
        permissions = PermissionState(emptyMap(), false)
        build().doWork()
        val texts = mutableListOf<String>()
        db.readableDatabase.rawQuery("SELECT * FROM run_journal", null).use { c ->
            while (c.moveToNext()) {
                for (i in 0 until c.columnCount) {
                    if (c.getType(i) == android.database.Cursor.FIELD_TYPE_STRING) {
                        texts += c.getString(i)
                    }
                }
            }
        }
        assertTrue(texts.isNotEmpty())
        assertTrue(texts.joinToString("|"), texts.all { it.matches(Regex("[A-Za-z_,]*")) })
        assertEquals(2, real.last(10).size)
    }
}
