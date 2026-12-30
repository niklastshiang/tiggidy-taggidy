package ng.tshia.tiggidytaggidy.pipeline

import android.content.Intent
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import ng.tshia.tiggidytaggidy.library.JournalFollowUp
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.RetryChain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * What the service asks for when its loop is over and work is left (SPEC-pipeline, "When the
 * service ends with work left"; SPEC-status F2, pipeline-30): the table of the ways it can end.
 */
@RunWith(RobolectricTestRunner::class)
class ServiceRetryTest {
    private val services = mutableListOf<JournalingService>()

    @After
    fun releaseTheLoops() {
        services.forEach {
            it.release.countDown()
            it.gate.cancel()
            end(it)
        }
    }

    private fun end(service: JournalingService) = runBlocking {
        withTimeout(5_000) { service.running?.join() }
    }

    private fun serviceFor(setUp: (JournalingService) -> Unit): JournalingService {
        val controller = Robolectric.buildService(JournalingService::class.java).create()
        val service = controller.get()
        services += service
        setUp(service)
        controller.startCommand(0, 1)
        return service
    }

    @Test
    fun everyWayTheLoopEndsAsksForOneRunExceptWhenNothingWaitsAnyMore() {
        for (loopEnd in LoopEnd.entries) {
            // Every end is a case of its own: the count of the retries starts again.
            RetryChain.of(RuntimeEnvironment.getApplication()).reset()
            val service = serviceFor {
                it.workLeft = true
                it.gate.complete(loopEnd)
            }
            end(service)
            val queued = if (loopEnd == LoopEnd.EMPTY) 0 else 1
            assertEquals(loopEnd.name, queued, service.retries.size)
            assertEquals(
                loopEnd.name,
                if (queued == 1) JournalFollowUp.CHARGING else JournalFollowUp.NONE,
                service.rows.single().followUp,
            )
        }
    }

    @Test
    fun anEmptyEndAsksForARunWhenATextOfTheOwnersCameAsTheLoopWasEnding() {
        val service = serviceFor {
            it.workLeft = true
            it.ownTextWaits = true
            it.gate.complete(LoopEnd.EMPTY)
        }
        end(service)
        assertEquals(1, service.retries.size)
        assertEquals(JournalFollowUp.CHARGING, service.rows.single().followUp)
    }

    @Test
    fun noRunWhileNoWorkIsLeft() {
        for (loopEnd in LoopEnd.entries) {
            val service = serviceFor { it.gate.complete(loopEnd) }
            end(service)
            assertTrue(loopEnd.name, service.retries.isEmpty())
            assertEquals(JournalFollowUp.NONE, service.rows.single().followUp)
        }
    }

    @Test
    fun theOwnersCancelAsksForNoRunAndTheRowSaysCancelled() {
        val service = serviceFor { it.workLeft = true }
        service.onStartCommand(Intent(AlignmentService.ACTION_CANCEL), 0, 2)
        service.gate.complete(LoopEnd.CANCELLED)
        end(service)
        assertTrue(service.retries.isEmpty())
        assertEquals("CANCELLED", service.rows.single().stop)
        assertEquals(JournalFollowUp.NONE, service.rows.single().followUp)
    }

    @Test
    fun theTimeLimitAsksForARunAndNamesItInTheRow() {
        val service = serviceFor { it.workLeft = true }
        service.onTimeout(1, 2)
        service.gate.complete(LoopEnd.CANCELLED)
        end(service)
        assertEquals(1, service.retries.size)
        assertEquals("TIME_LIMIT", service.rows.single().stop)
    }

    @Test
    fun aLoopThatThrewAndAServiceThatWasDestroyedAskForARunToo() {
        val failed = serviceFor {
            it.workLeft = true
            it.gate.completeExceptionally(IllegalStateException("x"))
        }
        end(failed)
        assertEquals(1, failed.retries.size)
        val controller =
            Robolectric.buildService(JournalingService::class.java).create().startCommand(0, 1)
        val destroyed = controller.get()
        services += destroyed
        destroyed.workLeft = true
        controller.destroy()
        end(destroyed)
        assertEquals("cancelled", destroyed.rows.single().outcome)
        assertEquals(1, destroyed.retries.size)
    }

    @Test
    fun workThatCannotBeCountedIsTakenAsWorkLeft() {
        val service = serviceFor {
            it.workLeftFails = true
            it.gate.complete(LoopEnd.NOT_READY)
        }
        end(service)
        assertEquals(1, service.retries.size)
    }

    @Test
    fun aRunThatCannotBeQueuedIsLoggedAndTheServiceStopsAsBefore() {
        val service = serviceFor {
            it.workLeft = true
            it.queueFails = true
            it.gate.complete(LoopEnd.MODEL)
        }
        end(service)
        assertEquals(JournalFollowUp.NONE, service.rows.single().followUp)
        assertEquals("MODEL", service.rows.single().stop)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    private fun endedWithWorkLeft(loopEnd: LoopEnd, setUp: (JournalingService) -> Unit = {}) =
        serviceFor {
            it.workLeft = true
            it.left = counts(queued = 2, toAlign = 1)
            setUp(it)
            it.gate.complete(loopEnd)
        }
        .also { end(it) }

    @Test
    fun aLoopThatEndsFailedAtOnceAsksWithGrowingWaitsAndThenNoMoreUntilSomethingResetsTheCount() {
        val waits = mutableListOf<Long>()
        repeat(5) {
            val service = endedWithWorkLeft(LoopEnd.MODEL)
            waits += service.delays
            val expected =
                if (service.retries.isEmpty()) JournalFollowUp.NONE else JournalFollowUp.CHARGING
            assertEquals(expected, service.rows.single().followUp)
        }
        assertEquals(listOf(15L, 60L, 240L), waits)
    }

    @Test
    fun progressTheEmptyEndTheOwnersCancelAndAFreshRunStartTheCountAgain() {
        fun asked() = endedWithWorkLeft(LoopEnd.MODEL).delays
        repeat(3) { asked() }
        assertEquals(emptyList<Long>(), asked())
        // Fewer songs left than at the last retry (2 against 3): progress. The same count again
        // is none.
        val fewer = { s: JournalingService -> s.left = counts(queued = 1, toAlign = 1) }
        assertEquals(listOf(15L), endedWithWorkLeft(LoopEnd.MODEL, fewer).delays)
        assertEquals(listOf(60L), endedWithWorkLeft(LoopEnd.MODEL, fewer).delays)
        // The loop ends empty: nothing is left to ask for, the chain is over.
        endedWithWorkLeft(LoopEnd.EMPTY)
        assertEquals(listOf(15L), asked())
        // The owner's Cancel.
        val cancelled = serviceFor { it.workLeft = true }
        cancelled.onStartCommand(Intent(AlignmentService.ACTION_CANCEL), 0, 2)
        cancelled.gate.complete(LoopEnd.CANCELLED)
        end(cancelled)
        assertEquals(listOf(15L), asked())
    }

    @Test
    fun aLeftThatCannotBeCountedIsNoProgressAndAKnownSmallerOneIs() {
        assertEquals(listOf(15L), endedWithWorkLeft(LoopEnd.MODEL).delays)
        val unknown = { s: JournalingService ->
            s.left = ng.tshia.tiggidytaggidy.library.JournalCounts(queued = null)
        }
        assertEquals(listOf(60L), endedWithWorkLeft(LoopEnd.MODEL, unknown).delays)
        val fewer = { s: JournalingService -> s.left = counts(queued = 1) }
        assertEquals(listOf(15L), endedWithWorkLeft(LoopEnd.MODEL, fewer).delays)
    }

    @Test
    fun theRealRunWaitsForTheChargerFifteenMinutesAndIsKeptOnce() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            RuntimeEnvironment.getApplication(),
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        val service = Robolectric.buildService(GatedAlignmentService::class.java).create().get()
        service.queueRetry(15)
        service.queueRetry(15)
        val runs =
            WorkManager.getInstance(RuntimeEnvironment.getApplication())
                .getWorkInfosForUniqueWork(LibraryScheduler.CHARGING_WORK)
                .get()
        val run = runs.single()
        assertTrue(run.constraints.requiresCharging())
        assertEquals(15 * 60_000L, run.initialDelayMillis)
        assertNull(shadowOf(RuntimeEnvironment.getApplication()).nextStartedService)
    }
}
