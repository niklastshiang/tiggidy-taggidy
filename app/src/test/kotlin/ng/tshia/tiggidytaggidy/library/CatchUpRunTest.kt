package ng.tshia.tiggidytaggidy.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

private class FakeCatchUpMemory(var time: Long = 0L, var failing: Boolean = false) : CatchUpMemory {
    val events = mutableListOf<String>()
    override val lastAsked: Long
        get() = time

    override var answeredExit = 0L

    override fun store(time: Long, answeredExit: Long): Boolean {
        if (failing) return false
        events += "store"
        this.time = time
        this.answeredExit = answeredExit
        return true
    }
}

/**
 * The catch-up run at the start of the process (SPEC-library, library-43): the limit, the clock set
 * back, the order of storing and asking, and what a failing store or a failing enqueue does. The
 * class starts nothing of its own, so no test here has work to wait for.
 */
@RunWith(RobolectricTestRunner::class)
class CatchUpRunTest {
    private val memory = FakeCatchUpMemory()
    private var now = 10 * CATCH_UP_INTERVAL_MS
    private var asked = 0
    private var failing = false
    private var newestExit: ExitRecord? = null
    private var unreadable = false

    private val run =
        CatchUpRun(memory, { now }, { if (unreadable) null else newestExit }) {
            memory.events += "ask"
            asked++
            if (failing) error("enqueue failed")
        }

    @Test
    fun aStartWithNoStoredTimeAsksForOneRunAndStoresTheTime() {
        assertTrue(run.atStart())
        assertEquals(1, asked)
        assertEquals(now, memory.time)
    }

    @Test
    fun aSecondStartWithinTheLimitAsksForNone() {
        run.atStart()
        now += CATCH_UP_INTERVAL_MS - 1
        assertFalse(run.atStart())
        assertEquals(1, asked)
    }

    @Test
    fun aStartAfterTheLimitAsksAgainAndMovesTheTime() {
        run.atStart()
        now += CATCH_UP_INTERVAL_MS
        assertTrue(run.atStart())
        assertEquals(2, asked)
        assertEquals(now, memory.time)
    }

    @Test
    fun aStoredTimeInTheFutureAsksAndIsRepaired() {
        memory.time = now + 3 * 24 * 60 * 60 * 1000L
        assertTrue(run.atStart())
        assertEquals(1, asked)
        assertEquals(now, memory.time)
        // And the repaired time limits the next start as usual.
        assertFalse(run.atStart())
    }

    @Test
    fun theTimeIsStoredBeforeTheRunIsAskedFor() {
        run.atStart()
        assertEquals(listOf("store", "ask"), memory.events)
    }

    @Test
    fun anEnqueueThatThrowsLeavesTheTimeStoredSoACrashLoopAsksOnlyOnce() {
        failing = true
        run.atStart()
        assertEquals(now, memory.time)
        assertEquals(1, asked)
        now += 1000
        run.atStart()
        assertEquals(1, asked)
    }

    @Test
    fun aTimeThatCannotBeStoredAsksForNothing() {
        memory.failing = true
        assertFalse(run.atStart())
        assertEquals(0, asked)
    }

    @Test
    fun theLogLineSaysItWithoutNamesOrPaths() {
        run.atStart()
        assertTrue(
            ShadowLog.getLogsForTag("TiggidyLibrary").any {
                it.msg == "catch-up run asked for at the start of the process"
            },
        )
    }

    private fun userExit(at: Long) = ExitRecord(true, at)

    @Test
    fun aUserRequestedExitNewerThanTheAnsweredOneAsksAlthoughTheLimitHasNotPassed() {
        run.atStart()
        now += 2 * 60 * 1000
        newestExit = userExit(now - 1000)
        assertTrue(run.atStart())
        assertEquals(2, asked)
        assertEquals(now - 1000, memory.answeredExit)
        assertEquals(now, memory.time)
    }

    @Test
    fun theSameExitSeenAtASecondStartDoesNotAskAgainByTheExitAndTheLimitDecides() {
        newestExit = userExit(now - 1000)
        assertTrue(run.atStart())
        now += 1000
        assertFalse(run.atStart())
        assertEquals(1, asked)
        now += CATCH_UP_INTERVAL_MS
        assertTrue(run.atStart())
        assertEquals(2, asked)
    }

    @Test
    fun aNewerUserRequestedExitAsksAgain() {
        newestExit = userExit(now - 1000)
        run.atStart()
        now += 1000
        newestExit = userExit(now - 10)
        assertTrue(run.atStart())
        assertEquals(2, asked)
    }

    @Test
    fun anotherKindOfExitWithinTheLimitAsksForNone() {
        run.atStart()
        now += 1000
        newestExit = ExitRecord(false, now - 10)
        assertFalse(run.atStart())
        assertEquals(1, asked)
        assertEquals(0L, memory.answeredExit)
    }

    @Test
    fun anotherKindOfExitDoesNotUseUpTheAnsweredExit() {
        newestExit = ExitRecord(false, now - 10)
        run.atStart()
        assertEquals(0L, memory.answeredExit)
    }

    @Test
    fun exitRecordsThatCannotBeReadFallBackToTheLimit() {
        unreadable = true
        assertTrue(run.atStart())
        now += 1000
        assertFalse(run.atStart())
        assertEquals(1, asked)
    }

    @Test
    fun noExitRecordFallsBackToTheLimit() {
        assertTrue(run.atStart())
        now += 1000
        assertFalse(run.atStart())
    }

    @Test
    fun theAnsweredExitIsStoredBeforeTheRunIsAskedFor() {
        newestExit = userExit(now - 5)
        failing = true
        run.atStart()
        assertEquals(listOf("store", "ask"), memory.events)
        assertEquals(now - 5, memory.answeredExit)
        now += 1000
        run.atStart()
        assertEquals(1, asked)
    }

    @Test
    fun aUserRequestedExitThatCannotBeKeptAsksForNothing() {
        memory.failing = true
        newestExit = userExit(now - 5)
        assertFalse(run.atStart())
        assertEquals(0, asked)
    }

    @Test
    fun theRealReadTakesTheNewestRecordsReasonAndTimestampOnly() {
        val context =
            androidx.test.core.app.ApplicationProvider.getApplicationContext<
                android.content.Context,
            >()
        assertEquals(null, newestExit(context))
        val shadow =
            org.robolectric.Shadows.shadowOf(
                context.getSystemService(android.app.ActivityManager::class.java),
            )
        shadow.addApplicationExitInfo(
            org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder.newBuilder()
                .setPid(1)
                .setProcessName(context.packageName)
                .setReason(android.app.ApplicationExitInfo.REASON_USER_REQUESTED)
                .setTimestamp(777L)
                .build(),
        )
        assertEquals(ExitRecord(true, 777L), newestExit(context))
    }

    @Test
    fun theLimitIsTwentyFourHours() {
        assertEquals(24L * 60 * 60 * 1000, CATCH_UP_INTERVAL_MS)
    }

    @Test
    fun anAnsweredExitInTheFutureCountsAsNoneSoALaterUserRequestedExitIsAnswered() {
        run.atStart()
        memory.answeredExit = now + 3 * 24 * 60 * 60 * 1000L
        now += 1000
        newestExit = userExit(now - 10)
        assertTrue(run.atStart())
        assertEquals(now - 10, memory.answeredExit)
    }

    @Test
    fun anAnsweredExitInTheFutureIsReplacedEvenWhenAnotherKindOfExitAsks() {
        memory.answeredExit = now + 1_000_000L
        newestExit = ExitRecord(false, now - 10)
        run.atStart()
        assertEquals(0L, memory.answeredExit)
    }
}

private class FailingCommitPrefs(private val real: android.content.SharedPreferences) :
    android.content.SharedPreferences by real {
    override fun edit(): android.content.SharedPreferences.Editor {
        val editor = real.edit()
        return object : android.content.SharedPreferences.Editor by editor {
            override fun putLong(key: String, value: Long) = apply { editor.putLong(key, value) }

            // The map is updated before the disk write, as SharedPreferencesImpl does.
            override fun commit(): Boolean {
                editor.commit()
                return false
            }
        }
    }
}

/** The real parts: the preferences, the exit records of the system, the real call. */
@RunWith(RobolectricTestRunner::class)
class CatchUpRunRealPartsTest {
    private val context: android.content.Context =
        androidx.test.core.app.ApplicationProvider.getApplicationContext()
    private val prefs =
        context.getSharedPreferences("catch_up", android.content.Context.MODE_PRIVATE)
    private val activityManager =
        org.robolectric.Shadows.shadowOf(
            context.getSystemService(android.app.ActivityManager::class.java),
        )

    private fun exit(reason: Int, at: Long) {
        activityManager.addApplicationExitInfo(
            org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder.newBuilder()
                .setPid(1)
                .setProcessName(context.packageName)
                .setReason(reason)
                .setTimestamp(at)
                .build(),
        )
    }

    private fun scheduler(): LibraryScheduler {
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            androidx.work.Configuration.Builder()
                .setExecutor(androidx.work.testing.SynchronousExecutor())
                .build(),
        )
        return LibraryScheduler(androidx.work.WorkManager.getInstance(context))
    }

    private fun followUps() =
        androidx.work.WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK)
            .get()

    @Test
    fun aCommitThatFailsIsTheAnswerOfStore() {
        val memory = PreferencesCatchUpMemory(FailingCommitPrefs(prefs))
        assertFalse(memory.store(5L, 6L))
    }

    @Test
    fun bothValuesAreKeptInOneWriteAndReadBackByANewInstance() {
        assertTrue(PreferencesCatchUpMemory(prefs).store(5L, 6L))
        val again = PreferencesCatchUpMemory(prefs)
        assertEquals(5L, again.lastAsked)
        assertEquals(6L, again.answeredExit)
    }

    @Test
    fun aUserRequestedExitAsksAlthoughATimeWithinTheLimitIsStoredAndTheSameExitAsksNoMore() {
        val now = System.currentTimeMillis()
        prefs.edit().putLong("last_asked", now - 1000).commit()
        exit(android.app.ApplicationExitInfo.REASON_USER_REQUESTED, now - 500)
        val scheduler = scheduler()
        assertTrue(catchUpRunAtStart(context, scheduler))
        assertEquals(1, followUps().size)
        assertEquals(now - 500, prefs.getLong("answered_exit", 0L))
        // The same record again, the limit holds: nothing.
        assertFalse(catchUpRunAtStart(context, scheduler))
    }

    @Test
    fun theReadTakesTheRecordAddedLastWhenTheOlderOneWasUserRequested() {
        exit(android.app.ApplicationExitInfo.REASON_USER_REQUESTED, 100L)
        exit(android.app.ApplicationExitInfo.REASON_CRASH, 200L)
        assertEquals(ExitRecord(false, 200L), newestExit(context))
    }

    @Test
    fun theReadTakesTheRecordAddedLastWhenTheNewerOneWasUserRequested() {
        exit(android.app.ApplicationExitInfo.REASON_CRASH, 100L)
        exit(android.app.ApplicationExitInfo.REASON_USER_REQUESTED, 200L)
        assertEquals(ExitRecord(true, 200L), newestExit(context))
    }
}
