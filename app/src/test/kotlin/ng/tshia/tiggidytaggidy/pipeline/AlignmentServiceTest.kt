package ng.tshia.tiggidytaggidy.pipeline

import android.app.Notification
import android.content.Intent
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.lyrics.CancelHandle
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

/** No song is ever opened: the test loops find nothing waiting or stop before. */
private object NoFiles : Library {
    override fun openForReading(song: Song): OpenedSong = error("not expected")

    override suspend fun write(batch: List<SongResult>): WriteOutcome = error("not expected")
}

/** The service with a loop whose plug check waits for [release], then says "unplugged". */
open class GatedAlignmentService : AlignmentService() {
    val release = CountDownLatch(1)
    var loops = 0
    val events = java.util.Collections.synchronizedList(mutableListOf<String>())
    var restoreFails = false

    override suspend fun restoreWrites() {
        events += "restore"
        if (restoreFails) error("no grant")
    }

    var manual = false

    override fun newLoop(
        handle: CancelHandle,
        notice: AlignmentNotice,
        manual: Boolean,
    ): AlignmentLoop {
        loops++
        events += "loop"
        this.manual = manual
        val memory = PipelineMemory(QueueDatabase(this, null))
        return AlignmentLoop(
            gated(NoFiles),
            memory,
            { _, _, _, _, _ -> error("not expected") },
            {
                events += "run"
                release.await(5, TimeUnit.SECONDS)
                false
            },
            notice,
            handle,
        )
    }
}

/** A service whose system refuses the foreground start, as without the battery exemption. */
class RefusedAlignmentService : GatedAlignmentService() {
    override fun enterForeground(notification: Notification) {
        throw IllegalStateException("ForegroundServiceStartNotAllowedException")
    }
}

/** A service whose loop fails outside any song: the plug check throws. */
open class FailingAlignmentService : GatedAlignmentService() {
    override fun newLoop(
        handle: CancelHandle,
        notice: AlignmentNotice,
        manual: Boolean,
    ): AlignmentLoop =
        AlignmentLoop(
            gated(NoFiles),
            PipelineMemory(QueueDatabase(this, null)),
            { _, _, _, _, _ -> error("not expected") },
            { error("the battery service is gone") },
            notice,
            handle,
        )
}

@RunWith(RobolectricTestRunner::class)
class AlignmentServiceTest {
    private val app = RuntimeEnvironment.getApplication()
    private val started = mutableListOf<GatedAlignmentService>()

    /**
     * Every loop a test started is released and waited for: a loop that ended after its test (it
     * goes on by itself after five seconds) called stopForeground in the next test's Robolectric
     * environment, and its exception failed whichever Compose test ran next
     * (UncaughtExceptionsBeforeTest, seen in CoverFlightTest).
     */
    @After
    fun releaseTheLoops() {
        started.forEach {
            it.release.countDown()
            awaitEnd(it)
        }
    }

    private fun start(): GatedAlignmentService {
        val controller =
            Robolectric.buildService(GatedAlignmentService::class.java).create().startCommand(0, 1)
        return controller.get().also { started += it }
    }

    private fun awaitEnd(service: GatedAlignmentService) = runBlocking {
        withTimeout(5_000) { service.running?.join() }
    }

    @Test
    fun aStartGoesToTheForegroundRunsTheLoopAndStopsWhenItEnds() {
        val service = start()
        val foreground = shadowOf(service).lastForegroundNotification
        assertEquals(
            "Aligning lyrics",
            foreground.extras.getCharSequence(Notification.EXTRA_TITLE).toString(),
        )
        assertEquals(1, service.loops)
        service.release.countDown()
        awaitEnd(service)
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertNull(service.onBind(null))
    }

    @Test
    fun theUnfinishedWritesAreUndoneBeforeTheLoopStarts() {
        val service = start()
        service.release.countDown()
        awaitEnd(service)
        assertEquals(listOf("restore", "run"), service.events.filter { it != "loop" })
    }

    @Test
    fun aRestoreThatFailsDoesNotCostTheLoop() {
        val service = Robolectric.buildService(GatedAlignmentService::class.java).create().get()
        started += service
        service.restoreFails = true
        service.onStartCommand(null, 0, 1)
        service.release.countDown()
        awaitEnd(service)
        assertEquals(1, service.loops)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun aLoopThatFailsOutsideAnySongEndsTheServiceInsteadOfCrashingIt() {
        val service =
            Robolectric.buildService(FailingAlignmentService::class.java)
                .create()
                .startCommand(0, 1)
                .get()
        started += service
        awaitEnd(service)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun aPlainStartIsNotManualAndTheOwnersStartIs() {
        assertEquals(false, start().manual)
        val manual =
            Robolectric.buildService(
                    GatedAlignmentService::class.java,
                    Intent(app, AlignmentService::class.java)
                        .putExtra(AlignmentService.EXTRA_MANUAL, true),
                )
                .create()
                .startCommand(0, 1)
                .get()
        started += manual
        assertEquals(true, manual.manual)
    }

    @Test
    fun aSecondStartWhileTheLoopRunsIsIgnored() {
        val service = start()
        service.onStartCommand(Intent(app, AlignmentService::class.java), 0, 2)
        assertEquals(1, service.loops)
    }

    @Test
    fun cancelReachesTheLoop() {
        val service = start()
        service.onStartCommand(Intent(AlignmentService.ACTION_CANCEL), 0, 2)
        assertTrue(service.handle.isCancelled)
    }

    @Test
    fun theNotificationsCancelButtonSendsTheCancelActionToTheService() {
        val intent = shadowOf(AlignmentService.cancelIntent(app)).savedIntent
        assertEquals(AlignmentService.ACTION_CANCEL, intent.action)
        assertEquals(AlignmentService::class.java.name, intent.component?.className)
    }

    @Test
    fun aRefusedForegroundStartStopsWithoutALoop() {
        val service =
            Robolectric.buildService(RefusedAlignmentService::class.java)
                .create()
                .startCommand(0, 1)
                .get()
        assertEquals(0, service.loops)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun theTimeLimitCancelsAndStops() {
        val service = start()
        service.onTimeout(1, 2)
        assertTrue(service.handle.isCancelled)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun destroyingTheServiceCancelsTheLoop() {
        val controller =
            Robolectric.buildService(GatedAlignmentService::class.java).create().startCommand(0, 1)
        started += controller.get()
        controller.destroy()
        assertTrue(controller.get().handle.isCancelled)
    }

    @Test
    fun startAsksTheSystemForAForegroundService() {
        AlignmentService.start(app)
        val intent = shadowOf(app).nextStartedService
        assertEquals(AlignmentService::class.java.name, intent.component?.className)
        assertEquals(false, intent.getBooleanExtra(AlignmentService.EXTRA_MANUAL, true))
    }

    @Test
    fun theOwnersStartSaysSoInTheIntentAndNothingIsStored() {
        AlignmentService.start(app, manual = true)
        val intent = shadowOf(app).nextStartedService
        assertEquals(true, intent.getBooleanExtra(AlignmentService.EXTRA_MANUAL, false))
        assertEquals(emptyMap<String, Any?>(), app.getSharedPreferences("alignment", 0).all)
    }
}
