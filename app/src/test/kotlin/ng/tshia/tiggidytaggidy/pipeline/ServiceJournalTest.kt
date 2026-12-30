package ng.tshia.tiggidytaggidy.pipeline

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import ng.tshia.tiggidytaggidy.library.JournalCounts
import ng.tshia.tiggidytaggidy.library.JournalFollowUp
import ng.tshia.tiggidytaggidy.library.JournalKind
import ng.tshia.tiggidytaggidy.library.JournalRow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Counts that are all known: [total] needs every group (an unknown one is never progress). */
fun counts(queued: Int = 0, toAlign: Int = 0) = JournalCounts(queued, toAlign, 0, 0, 0, 0, 0, 0, 0)

/** A service whose loop ends as the test says and whose journal row is kept in memory. */
open class JournalingService : GatedAlignmentService() {
    val gate = CompletableDeferred<LoopEnd>()
    val rows = java.util.Collections.synchronizedList(mutableListOf<JournalRow>())
    private val clock = AtomicLong(1_000)
    var writeFails = false
    var workLeft = false
    var workLeftFails = false
    var queueFails = false
    val retries = java.util.Collections.synchronizedList(mutableListOf<String>())
    val delays = java.util.Collections.synchronizedList(mutableListOf<Long>())
    var left = JournalCounts(queued = 2, toAlign = 1)

    /** A text the owner pasted waits and could be timed. */
    var ownTextWaits = false

    override fun ownTextsLeft() = ownTextWaits

    override fun serviceWorkLeft(): Boolean {
        if (workLeftFails) error("the memory cannot be read")
        return workLeft
    }

    override fun queueRetry(delayMinutes: Long) {
        if (queueFails) error("work manager is gone")
        retries += "charging"
        delays += delayMinutes
    }

    override suspend fun runLoop(loop: AlignmentLoop): LoopEnd = gate.await()

    override fun writeJournal(row: JournalRow) {
        if (writeFails) error("disk full")
        rows += row
    }

    override fun songsLeft() = left

    override fun wallClock() = clock.getAndAdd(100)
}

/** A journaling service whose system refuses the foreground start. */
class RefusedJournalingService : JournalingService() {
    override fun enterForeground(notification: android.app.Notification) {
        throw IllegalStateException("ForegroundServiceStartNotAllowedException")
    }
}

/** The service's row in the run journal (SPEC-status 9, pipeline-29). */
@RunWith(RobolectricTestRunner::class)
class ServiceJournalTest {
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

    private fun serviceFor(manual: Boolean, setUp: (JournalingService) -> Unit): JournalingService {
        val controller =
            Robolectric.buildService(
                    JournalingService::class.java,
                    android.content.Intent().putExtra(AlignmentService.EXTRA_MANUAL, manual),
                )
                .create()
        val service = controller.get()
        services += service
        setUp(service)
        controller.startCommand(0, 1)
        return service
    }

    @Test
    fun aRowForEveryWayTheLoopCanEnd() {
        for (loopEnd in LoopEnd.entries) {
            val service = serviceFor(manual = false) { it.gate.complete(loopEnd) }
            end(service)
            assertEquals(
                loopEnd.name,
                listOf(
                    JournalRow(
                        kind = JournalKind.SERVICE,
                        started = 1_000,
                        ended = 1_100,
                        manual = false,
                        outcome = "ended",
                        stop = loopEnd.name,
                        left = JournalCounts(queued = 2, toAlign = 1),
                        followUp = JournalFollowUp.NONE,
                    ),
                ),
                service.rows,
            )
        }
    }

    @Test
    fun theOwnersStartIsMarkedManual() {
        val service = serviceFor(manual = true) { it.gate.complete(LoopEnd.EMPTY) }
        end(service)
        assertTrue(service.rows.single().manual)
    }

    @Test
    fun aLoopThatThrewLeavesARowSayingFailed() {
        val service =
            serviceFor(manual = false) { it.gate.completeExceptionally(IllegalStateException("x")) }
        end(service)
        val row = service.rows.single()
        assertEquals("failed", row.outcome)
        assertEquals(null, row.stop)
    }

    @Test
    fun theTimeLimitIsNamedAsTheStop() {
        val service = serviceFor(manual = false) {}
        service.onTimeout(1, 2)
        service.gate.complete(LoopEnd.CANCELLED)
        end(service)
        assertEquals("TIME_LIMIT", service.rows.single().stop)
    }

    @Test
    fun aServiceThatIsDestroyedLeavesARowSayingCancelled() {
        val controller =
            Robolectric.buildService(JournalingService::class.java).create().startCommand(0, 1)
        val service = controller.get()
        services += service
        controller.destroy()
        end(service)
        assertEquals("cancelled", service.rows.single().outcome)
    }

    @Test
    fun aServiceThatIsDestroyedBeforeItsLoopHasStartedStillLeavesARowSayingCancelled() {
        // The loop's coroutine waits for a thread of Dispatchers.Default; every thread is held, so
        // the destroy comes first. A coroutine that is cancelled before its body runs leaves no
        // row.
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val held = java.util.concurrent.CountDownLatch(cores)
        val free = java.util.concurrent.CountDownLatch(1)
        val blockers =
            List(cores) {
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
                    held.countDown()
                    free.await()
                }
            }
        try {
            assertTrue(held.await(5, java.util.concurrent.TimeUnit.SECONDS))
            val controller =
                Robolectric.buildService(JournalingService::class.java).create().startCommand(0, 1)
            val service = controller.get()
            services += service
            controller.destroy()
            free.countDown()
            end(service)
            assertEquals("cancelled", service.rows.single().outcome)
        } finally {
            free.countDown()
            runBlocking { withTimeout(5_000) { blockers.forEach { it.join() } } }
        }
    }

    @Test
    fun aJournalThatCannotBeWrittenDoesNotKeepTheServiceInTheForeground() {
        val service =
            serviceFor(manual = false) {
                it.writeFails = true
                it.gate.complete(LoopEnd.EMPTY)
            }
        end(service)
        assertTrue(service.rows.isEmpty())
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun aServiceThatIsRefusedTheForegroundStartsNoRunAndLeavesARowSayingRefused() {
        // SPEC-status F3 (pipeline-30): the refusal was only logged before.
        val service =
            Robolectric.buildService(RefusedJournalingService::class.java)
                .create()
                .startCommand(0, 1)
                .get()
        runBlocking { withTimeout(5_000) { service.refusal?.join() } }
        assertEquals(0, service.loops)
        assertEquals(
            listOf(
                JournalRow(
                    kind = JournalKind.SERVICE,
                    started = 1_000,
                    ended = 1_100,
                    manual = false,
                    outcome = AlignmentService.REFUSED,
                    left = JournalCounts(queued = 2, toAlign = 1),
                ),
            ),
            service.rows,
        )
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertTrue(service.retries.isEmpty())
    }

    @Test
    fun aRefusedStartOfTheOwnersRunIsMarkedManualAndAJournalThatFailsChangesNothing() {
        val manual =
            Robolectric.buildService(
                    RefusedJournalingService::class.java,
                    android.content.Intent().putExtra(AlignmentService.EXTRA_MANUAL, true),
                )
                .create()
                .startCommand(0, 1)
                .get()
        runBlocking { withTimeout(5_000) { manual.refusal?.join() } }
        assertTrue(manual.rows.single().manual)
        val failing = Robolectric.buildService(RefusedJournalingService::class.java).create()
        failing.get().writeFails = true
        failing.startCommand(0, 1)
        runBlocking { withTimeout(5_000) { failing.get().refusal?.join() } }
        assertTrue(failing.get().rows.isEmpty())
        assertTrue(shadowOf(failing.get()).isStoppedBySelf)
    }
}
