package ng.tshia.tiggidytaggidy.shell.log

import android.content.Context
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import ng.tshia.tiggidytaggidy.duplicates.TrashedFile
import ng.tshia.tiggidytaggidy.duplicates.TrashedFiles
import ng.tshia.tiggidytaggidy.duplicates.Whereabouts
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.duplicates.FakeTrash
import ng.tshia.tiggidytaggidy.shell.list.GroupLabel
import ng.tshia.tiggidytaggidy.shell.parts.CardBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The files of the trash among the changes of the log (SPEC-duplicates 19). */
@RunWith(RobolectricTestRunner::class)
class LogTrashTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val files = TrashedFiles(db)
    private val system = FakeTrash(context)
    private val noon = Instant.parse("2026-12-28T12:00:00Z").toEpochMilli()

    @After fun close() = db.close()

    private fun trash(id: Int, at: Long) {
        files.ask(listOf(TrashedFile(TestRows.uri(id), "Song $id", null, "Music/$id.mp3")), at)
        files.done(files.all().first { it.file.uri == TestRows.uri(id) }.id)
    }

    @Test
    fun aFileIsNamedWithWhereItIsUnlessItIsBack() {
        assertEquals(emptyList<LogTrashed>(), logTrashed(files, system))
        for (id in 1..4) trash(id, id.toLong())
        system.where[TestRows.uri(1)] = Whereabouts.IN_TRASH
        system.where[TestRows.uri(2)] = Whereabouts.GONE
        system.where[TestRows.uri(3)] = Whereabouts.UNKNOWN
        // The fourth is at its place; a fifth was asked for and not answered yet.
        files.ask(listOf(TrashedFile(TestRows.uri(5), "Song 5", null, "Music/5.mp3")), 5)
        assertEquals(
            listOf(3 to Whereabouts.UNKNOWN, 2 to Whereabouts.GONE, 1 to Whereabouts.IN_TRASH),
            logTrashed(files, system).map { it.at.toInt() to it.where },
        )
    }

    @Test
    fun theDaysHoldChangesAndFilesTogetherTheNewestFirst() {
        val hour = 3_600_000L
        fun step(id: Long, at: Long) = LogStep(id, TestRows.uri(9), at, CardBody.Items(emptyList()))
        fun file(id: Int, at: Long) =
            LogTrashed(TestRows.uri(id), at, "Song $id", null, "", Whereabouts.IN_TRASH)
        val state =
            readLog(
                LogSources(
                    { listOf(step(2, noon), step(1, noon - 2 * hour)) },
                    { emptyList() },
                    { emptyMap() },
                    trashed = { listOf(file(1, noon - hour), file(2, noon - 48 * hour)) },
                ),
                Clock.fixed(Instant.ofEpochMilli(noon), ZoneOffset.UTC),
            )
        assertEquals(2, state.days.size)
        assertEquals(GroupLabel.Today, state.days.first().label)
        assertEquals(
            listOf(noon, noon - hour, noon - 2 * hour),
            state.days.first().rows.map { it.at },
        )
        assertEquals(listOf(file(2, noon - 48 * hour)), state.days.last().trashed)
        assertEquals(emptyList<LogEntry>(), state.days.last().entries)
    }

    @Test
    fun aLogOfFilesAloneIsNotEmpty() {
        val file = LogTrashed(TestRows.uri(1), noon, "Song", null, "", Whereabouts.GONE)
        val sources =
            LogSources(
                { emptyList() },
                { emptyList() },
                { emptyMap() },
                trashed = { listOf(file) },
            )
        val clock = Clock.fixed(Instant.ofEpochMilli(noon), ZoneOffset.UTC)
        assertEquals(listOf(file), readLog(sources, clock).days.single().trashed)
    }
}
