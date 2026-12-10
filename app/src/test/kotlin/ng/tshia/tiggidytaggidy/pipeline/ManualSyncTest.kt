package ng.tshia.tiggidytaggidy.pipeline

import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ManualSyncTest {
    private val context = RuntimeEnvironment.getApplication()
    private val name = "manual-sync-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var manager: WorkManager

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

    private val quiet =
        object : BatteryNotice {
            override fun show(waiting: Int, forGenre: Int) = Unit

            override fun clear() = Unit
        }

    @Test
    fun startQueuesTheJobsManualRunAndStartsTheAlignmentAtOnce() {
        val manuals = mutableListOf<Boolean>()
        val alignment =
            AfterRun(BatteryCheck({ 2 }, { true }, quiet), { false }, { true }, { manuals += it })
        ManualSync(LibraryScheduler(manager), alignment).start()
        val info = manager.getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).get().single()
        assertTrue(LibraryScheduler.MANUAL_TAG in info.tags)
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
        assertEquals(listOf(true), manuals)
    }

    @Test
    fun withNoSongWaitingOnlyTheJobsRunIsQueued() {
        val manuals = mutableListOf<Boolean>()
        val alignment =
            AfterRun(BatteryCheck({ 0 }, { true }, quiet), { false }, { true }, { manuals += it })
        ManualSync(LibraryScheduler(manager), alignment).start()
        assertEquals(
            1,
            manager.getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).get().size,
        )
        assertEquals(emptyList<Boolean>(), manuals)
    }

    @Test
    fun theRealWiringQueuesTheRunAndStartsNoServiceWhileNothingWaits() {
        ManualSync.of(context, PipelineMemory(db)).start()
        assertEquals(
            1,
            manager.getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).get().size,
        )
        assertNull(shadowOf(context).nextStartedService)
    }

    @Test
    fun theRealWiringCountsSongsToCheckAsWorkLikeWaitingSongs() {
        // Without the battery exemption the notice names the songs that need alignment.
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val song =
            Song(
                android.net.Uri.parse("content://media/external/audio/media/1"),
                "Music/",
                "t1.mp3",
                "audio/mpeg",
                1_000L,
                1L,
            )
        SongQueue(db).enqueue("v", listOf(song), 1L)
        val memory = PipelineMemory(db)
        val step = alignmentStep(context, memory)
        step.run(manual = true)
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        assertEquals(0, shadowOf(manager).allNotifications.size)

        memory.rememberCheck(song.uri, FileStamp(1, 2, 3), listOf(TimedLine(1_000u, "la")))
        step.run(manual = true)
        assertEquals(1, shadowOf(manager).allNotifications.size)
    }
}
