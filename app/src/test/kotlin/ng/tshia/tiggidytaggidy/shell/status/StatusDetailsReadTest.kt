package ng.tshia.tiggidytaggidy.shell.status

import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.File
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.library.JournalCounts
import ng.tshia.tiggidytaggidy.library.JournalKind
import ng.tshia.tiggidytaggidy.library.JournalRow
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.RunJournal
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.pipeline.Service
import ng.tshia.tiggidytaggidy.pipeline.ServiceDoors
import ng.tshia.tiggidytaggidy.shell.status.Known.Value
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
 * The section reads the real journal, doors and jobs (SPEC-status 14, 6): every answer the journal
 * can give, and showing it writes nothing and starts nothing.
 */
@RunWith(RobolectricTestRunner::class)
class StatusDetailsReadTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var manager: WorkManager
    @get:Rule val shared = SharedDatabaseRule()

    private val database = QueueDatabase.shared(context)
    private val journal = RunJournal(database)

    @Before
    fun start() {
        val config = Configuration.Builder().setExecutor(SynchronousExecutor()).build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        manager = WorkManager.getInstance(context)
    }

    @After
    fun clean() {
        ServiceDoors.shared.breaker.reset()
    }

    private val works =
        listOf(
            LibraryScheduler.TRIGGER_WORK,
            LibraryScheduler.FOLLOW_UP_WORK,
            LibraryScheduler.CHARGING_WORK,
            LibraryScheduler.PERIODIC_WORK,
        )

    private fun enqueued() = works.flatMap { manager.getWorkInfosForUniqueWork(it).get() }

    private fun filesOf(folder: File): List<Pair<String, Long>> =
        folder.walkTopDown().filter { it.isFile }.map { it.path to it.length() }.toList()

    private fun read() = StatusDetailsReader(realStatusDetailsSources(context)).read()

    @Test
    fun readingTheSectionStartsNothingAndWritesNothing() {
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
        journal.append(JournalRow(JournalKind.JOB, 1, 2, false, "HandedOver"))
        val rows = journal.last(100)
        val songs = queue.all()
        val before = filesOf(context.filesDir) + filesOf(context.cacheDir)

        val details = read()
        detailGroups(context.resources, details, 10) { "14:05" }

        assertEquals(emptyList<Any>(), enqueued())
        assertEquals(0, shadowOf(context.getSystemService(NotificationManager::class.java)).size())
        assertEquals(rows, journal.last(100))
        assertEquals(songs, queue.all())
        assertEquals(before, filesOf(context.filesDir) + filesOf(context.cacheDir))
        assertEquals(Value(1), details.workLeft)
        assertEquals(4, details.jobs.size)
    }

    @Test
    fun withoutAnyRowTheJournalIsKnownAndEmpty() {
        assertEquals(Value(emptyList<JournalRow>()), read().journal)
    }

    @Test
    fun aHundredAndTwentyRowsShowTheNewestFiveAndTheTableKeepsItsHundred() {
        repeat(120) { n ->
            journal.append(
                JournalRow(JournalKind.JOB, n * 10L, n * 10L + 5, false, "HandedOver", done = n),
            )
        }
        val shown = (read().journal as Value).value
        assertEquals(listOf(119, 118, 117, 116, 115), shown.map { it.done })
        assertEquals(100, journal.last(1_000).size)
    }

    @Test
    fun everyKindOfRowIsReadAsItWasWritten() {
        val rows =
            listOf(
                JournalRow(
                    JournalKind.JOB,
                    1,
                    2,
                    true,
                    "HandedOver",
                    stop = "BUDGET",
                    done = 4,
                    left = JournalCounts(3, 2, 1, 0, 0, 0, 0, 0),
                ),
                JournalRow(JournalKind.SERVICE, 3, 4, false, "ended", stop = "EMPTY"),
                JournalRow(
                    JournalKind.SERVICE,
                    5,
                    6,
                    false,
                    "refused",
                    left = JournalCounts(queued = 2),
                ),
                JournalRow(JournalKind.SERVICE, 7, 8, false, "cancelled"),
                JournalRow(JournalKind.JOB, 9, 10, false, "failed", left = JournalCounts()),
            )
        rows.forEach { journal.append(it) }
        assertEquals(Value(rows.reversed()), read().journal)
        // Every one of them has words.
        val lines = detailGroups(context.resources, read(), 10) { "14:05" }[2].lines
        assertEquals(rows.size, lines.size)
        assertTrue(lines.all { it.value.isNotBlank() })
    }

    @Test
    fun aClosedDoorIsClosedWithItsSafeReasonAndTheOthersAreOpen() {
        ServiceDoors.shared.breaker.guard<String?>(Service.LRCLIB, { it }, { it }) {
            "HTTP 503 for https://lrclib.net/api/get?track_name=Secret+Title"
        }
        val doors = (read().doors as Value).value
        assertEquals(Service.entries.map { it.label }, doors.map { it.service })
        val lrclib = doors.single { it.service == Service.LRCLIB.label }
        assertEquals(DoorShown.CLOSED, lrclib.shown)
        assertEquals("HTTP 503", lrclib.reason)
        assertTrue(
            doors.filter { it.service != Service.LRCLIB.label }.all { it.shown == DoorShown.OPEN },
        )
    }

    @Test
    fun noDoorIsClosedInAFreshProcess() {
        assertTrue((read().doors as Value).value.all { it.shown == DoorShown.OPEN })
    }

    @Test
    fun theNetworkAndTheBatterySettingAreReadFromTheSystem() {
        // The sandbox has no battery status and cannot open a socket: those two are unknown here.
        val phone = read().phone
        assertTrue("$phone", phone.network is Value)
        assertTrue("$phone", phone.unrestricted is Value)
    }
}
