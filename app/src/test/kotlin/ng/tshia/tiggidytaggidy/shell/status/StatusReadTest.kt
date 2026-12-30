package ng.tshia.tiggidytaggidy.shell.status

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import androidx.work.WorkManager
import java.io.File
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.heldWorkManager
import ng.tshia.tiggidytaggidy.library.JournalKind
import ng.tshia.tiggidytaggidy.library.JournalRow
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.RunJournal
import ng.tshia.tiggidytaggidy.library.RunProgress
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.pipeline.ServiceDoors
import ng.tshia.tiggidytaggidy.shell.owner.GrantPassOutcome
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * The card only shows (SPEC-status 5 and 6): reading its facts on the real sources starts no job,
 * posts no notification and writes no row, and what the app itself does that changes the card (a
 * journal row, the run's numbers, the pass state) enqueues no job either.
 */
@RunWith(RobolectricTestRunner::class)
class StatusReadTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var manager: WorkManager
    @get:Rule val shared = SharedDatabaseRule()

    private val database = QueueDatabase.shared(context)

    @Before
    fun start() {
        manager = heldWorkManager(context)
    }

    @After
    fun clean() {
        GrantPassOutcome.reset()
        RunProgress.shared.clear()
    }

    private val works =
        listOf(
            LibraryScheduler.TRIGGER_WORK,
            LibraryScheduler.FOLLOW_UP_WORK,
            LibraryScheduler.CHARGING_WORK,
            LibraryScheduler.PERIODIC_WORK,
            LibraryScheduler.LOOKUPS_WORK,
        )

    private fun enqueued() = works.flatMap { manager.getWorkInfosForUniqueWork(it).get() }

    private fun filesOf(folder: File): List<Pair<String, Long>> =
        folder.walkTopDown().filter { it.isFile }.map { it.path to it.length() }.toList()

    @Test
    fun readingTheFactsOnTheRealSourcesStartsNothingAndWritesNothing() {
        val queue = SongQueue(database)
        queue.enqueue(
            "external_primary",
            listOf(
                Song(
                    Uri.parse("content://media/external/audio/media/1"),
                    "Music/",
                    "a.mp3",
                    "audio/mpeg",
                    1_000L,
                    1,
                ),
            ),
            1,
        )
        val rows = RunJournal(database).last(100).size
        val songs = queue.all()
        val before = filesOf(context.filesDir) + filesOf(context.cacheDir)
        val reader = StatusReader(realStatusSources(context))

        val facts = reader.read(blocked = false, timing = false)
        StatusResolver.resolve(facts, System.currentTimeMillis())

        assertEquals(emptyList<Any>(), enqueued())
        assertEquals(0, shadowOf(context.getSystemService(NotificationManager::class.java)).size())
        assertEquals(rows, RunJournal(database).last(100).size)
        assertEquals(songs, queue.all())
        assertEquals(before, filesOf(context.filesDir) + filesOf(context.cacheDir))
        // The queue's song is work left, and the lock is free.
        assertEquals(Known.Value(1), facts.workLeft)
        assertEquals(Known.Value(false), facts.runLock)
    }

    /** WorkManager's own answer for the retry, whose time the card says. */
    @Test
    fun theRetryThatWaitsAtTheChargerIsReadWithItsTime() {
        // sendStickyBroadcast is deprecated, and warnings are errors; Robolectric supports it.
        Context::class
            .java
            .getMethod("sendStickyBroadcast", Intent::class.java)
            .invoke(
                context,
                Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_PLUGGED, 1),
            )
        val scheduler = LibraryScheduler(manager)
        val before = System.currentTimeMillis()
        scheduler.enqueueWhenCharging(delayed = true, delayMinutes = 60)
        val after = System.currentTimeMillis()

        val facts = StatusReader(realStatusSources(context)).read(false, false)

        val hour = 60 * 60_000L
        assertTrue("${facts.nextAskAt}", facts.nextAskAt!! in before + hour..after + hour)
        assertEquals(null, facts.nextLookAt)
    }

    @Test
    fun theLastLookIsTheLastJobRowAndNotTheServices() {
        val journal = RunJournal(database)
        journal.append(JournalRow(JournalKind.JOB, 10, 20, false, "DONE"))
        journal.append(JournalRow(JournalKind.SERVICE, 30, 40, false, "DONE"))
        val facts = StatusReader(realStatusSources(context)).read(false, false)
        assertEquals(Known.Value(20L), facts.lastLooked)
    }

    @Test
    fun theLastServiceEndIsTheLastServiceRowsStop() {
        val journal = RunJournal(database)
        journal.append(
            JournalRow(JournalKind.SERVICE, 10, 20, false, "STOPPED", stop = "BATTERY_LOW"),
        )
        journal.append(JournalRow(JournalKind.JOB, 30, 40, false, "DONE", stop = "BUDGET"))
        val facts = StatusReader(realStatusSources(context)).read(false, false)
        assertEquals(Known.Value<String?>("BATTERY_LOW"), facts.lastServiceEnd)
        journal.append(JournalRow(JournalKind.SERVICE, 50, 60, false, "DONE", stop = "DONE"))
        assertEquals(
            Known.Value<String?>("DONE"),
            StatusReader(realStatusSources(context)).read(false, false).lastServiceEnd,
        )
    }

    @Test
    fun theDoorsAreThoseOfTheProcessWideHolder() {
        val none = StatusReader(realStatusSources(context)).read(false, false).doors
        assertEquals(Known.Value(Doors()), none)
        val song = Uri.parse("content://media/external/audio/media/9")
        ServiceDoors.shared.lyricsLater.add(song)
        try {
            val waiting = StatusReader(realStatusSources(context)).read(false, false).doors
            assertEquals(Known.Value(Doors(emptyList(), 1, 0)), waiting)
        } finally {
            ServiceDoors.shared.lyricsLater.remove(song)
        }
    }

    @Test
    fun aJournalWriteAProgressUpdateAndAPassStateChangeEnqueueNoJob() {
        RunJournal(database).append(JournalRow(JournalKind.JOB, 1, 2, true, "DONE"))
        RunProgress.shared.looking(0, handsOver = true)
        RunProgress.shared.update(1, 5)
        RunProgress.shared.clear()
        GrantPassOutcome.set(null)
        GrantPassOutcome.set(2)
        GrantPassOutcome.reset()
        assertTrue(enqueued().isEmpty())
        assertEquals(0, shadowOf(context.getSystemService(NotificationManager::class.java)).size())
    }
}
