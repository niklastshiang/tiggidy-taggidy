package ng.tshia.tiggidytaggidy.shell.wrapup

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** The one notification of the year and the job that shows it (SPEC-wrap-up 15, the table). */
@RunWith(RobolectricTestRunner::class)
class WrapUpWorkerTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences("wrap-up-test", Context.MODE_PRIVATE)
    private val store = WrapUpStore(prefs)
    private val manager = context.getSystemService(NotificationManager::class.java)
    private var finished = true
    private var facts = WrapFixtures.facts
    private val day = LocalDate.of(2027, 6, 21)

    @Before
    fun setUp() {
        prefs.edit().clear().commit()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun notice() =
        WrapUpNotice(store, { finished }, { facts }, WrapUpNotifier(context)::announce)

    private fun tell(on: LocalDate = day) = notice().tell(on, ZoneOffset.UTC)

    private fun posted() = shadowOf(manager).allNotifications

    @Test
    fun itIsShownOnceAYear() {
        assertTrue(tell())
        assertFalse(tell(day.plusDays(1)))
        assertEquals(1, posted().size)
        assertTrue(tell(day.plusYears(1)))
    }

    @Test
    fun aPhoneThatWasOffGetsItUpTo5July() {
        assertTrue(tell(LocalDate.of(2027, 7, 5)))
        store.told = 0
        assertFalse(tell(LocalDate.of(2027, 7, 6)))
        assertFalse(tell(LocalDate.of(2027, 6, 20)))
    }

    @Test
    fun notBeforeTheSetupIsFinishedNorWithTooLittleNorWhenItWasOpened() {
        finished = false
        assertFalse(tell())
        finished = true
        facts = WrapFacts(WrapFixtures.songs.take(4))
        assertFalse(tell())
        facts = WrapFixtures.facts
        store.seen = 2027
        assertFalse(tell())
        store.seen = 2026
        assertTrue(tell())
    }

    @Test
    fun withoutThePermissionNothingIsShownAndNothingRemembered() {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(tell())
        assertEquals(0, store.told)
        assertTrue(posted().isEmpty())
    }

    @Test
    fun itIsQuietInAChannelOfItsOwnAndATapOpensThePages() {
        tell()
        val n = posted().single()
        assertEquals(WrapUpNotifier.CHANNEL, n.channelId)
        assertEquals(
            NotificationManager.IMPORTANCE_LOW,
            manager.getNotificationChannel(WrapUpNotifier.CHANNEL).importance,
        )
        assertEquals(
            "Your Wrap-Up is here",
            n.extras.getCharSequence(Notification.EXTRA_TITLE).toString(),
        )
        val tap = shadowOf(n.contentIntent).savedIntent
        assertTrue(WrapUpNotifier.opens(tap))
        val replayed = Intent(tap).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertFalse(WrapUpNotifier.opens(replayed))
        WrapUpNotifier(context).cancel()
        assertTrue(posted().isEmpty())
    }

    @Test
    fun theJobIsForTheNext21JuneAt10OClockWhereThePhoneIs() {
        val zone = ZoneId.of("Europe/Berlin")
        fun next(text: String) =
            nextNotice(java.time.LocalDateTime.parse(text).atZone(zone))
                .toLocalDateTime()
                .toString()
        assertEquals("2027-06-21T10:00", next("2026-12-31T12:00"))
        assertEquals("2027-06-21T10:00", next("2027-06-21T09:59"))
        assertEquals("2028-06-21T10:00", next("2027-06-21T10:00"))
    }

    @Test
    fun aStartOfTheAppLeavesAWaitingJobAlone() {
        val config = Configuration.Builder().setExecutor(SynchronousExecutor()).build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        val work = WorkManager.getInstance(context)
        val scheduler = WrapUpScheduler(work)
        scheduler.enqueue()
        val first = work.getWorkInfosForUniqueWork(WrapUpScheduler.WORK).get().single()
        scheduler.enqueue()
        val second = work.getWorkInfosForUniqueWork(WrapUpScheduler.WORK).get().single()
        assertEquals(first.id, second.id)
        assertEquals(WorkInfo.State.ENQUEUED, second.state)
        assertTrue(posted().isEmpty())
    }

    @Test
    fun theJobEndsInSuccessAlsoWhenNothingCanBeRead() {
        fun run(notice: () -> WrapUpNotice) = runBlocking {
            TestListenableWorkerBuilder<WrapUpWorker>(context)
                .setWorkerFactory(
                    object : WorkerFactory() {
                        override fun createWorker(
                            appContext: Context,
                            workerClassName: String,
                            workerParameters: WorkerParameters,
                        ) =
                            WrapUpWorker(
                                appContext,
                                workerParameters,
                                notice,
                                { ZonedDateTime.of(day.atTime(10, 0), ZoneOffset.UTC) },
                            )
                    },
                )
                .build()
                .doWork()
        }
        val success = ListenableWorker.Result.success()
        assertEquals(success, run { throw IllegalStateException("closed") })
        assertTrue(posted().isEmpty())
        assertEquals(success, run(::notice))
        assertEquals(1, posted().size)
    }
}
