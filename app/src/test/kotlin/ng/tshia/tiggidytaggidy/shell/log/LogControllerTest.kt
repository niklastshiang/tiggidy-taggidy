package ng.tshia.tiggidytaggidy.shell.log

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.parts.CardBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** When the log is read and what a failed read does (SPEC-settings-tiles 18). */
@RunWith(RobolectricTestRunner::class)
class LogControllerTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val job = Job()
    private val scope = CoroutineScope(Dispatchers.Unconfined + job)
    private val runs = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val clock = Clock.fixed(Instant.ofEpochMilli(NOON), ZoneOffset.UTC)
    private var reads = 0
    private var steps = listOf(step(1))
    private var failure: Exception? = null

    private val controller =
        LogController(
            scope,
            Dispatchers.Unconfined,
            LogSources(
                steps = { _ ->
                    reads++
                    failure?.let { throw it }
                    steps
                },
                songs = { listOf(TestRows.complete(1)) },
                names = { emptyMap() },
            ),
            runs,
            { clock },
        )

    @After fun stop() = job.cancel()

    private fun step(id: Long) = LogStep(id, TestRows.uri(1), NOON - 1, CardBody.Items(emptyList()))

    private fun shown() =
        controller.state.value!!.days.flatMap { day -> day.entries.map { it.step.id } }

    @Test
    fun nothingIsReadUntilItIsAskedFor() {
        assertNull(controller.state.value)
        assertEquals(0, reads)
        controller.reload()
        assertEquals(1, reads)
        assertEquals(listOf(1L), shown())
    }

    @Test
    fun theEndOfARunReadsAgainOnlyWhileItIsFollowed() {
        controller.reload()
        assertTrue(runs.tryEmit(Unit))
        assertEquals(1, reads)
        val following = scope.launch { controller.follow() }
        steps = listOf(step(2), step(1))
        assertTrue(runs.tryEmit(Unit))
        assertEquals(2, reads)
        assertEquals(listOf(2L, 1L), shown())
        following.cancel()
        assertTrue(runs.tryEmit(Unit))
        assertEquals(2, reads)
    }

    @Test
    fun aFailedReadKeepsWhatWasShownAndTheNextOneClearsTheSentence() {
        controller.reload()
        failure = IllegalStateException("the database is closed")
        controller.reload()
        assertTrue(controller.state.value!!.unreadable)
        assertEquals(listOf(1L), shown())
        failure = null
        controller.reload()
        assertFalse(controller.state.value!!.unreadable)
    }

    @Test
    fun aFirstReadThatFailsIsNoEmptyLog() {
        failure = IllegalStateException("the database is closed")
        controller.reload()
        assertEquals(LogState(unreadable = true), controller.state.value)
    }

    @Test
    fun theRealSourcesReadTheStepsAndTheSongsAndChangeNothing() {
        val app = RuntimeEnvironment.getApplication()
        val db = QueueDatabase.shared(app)
        val undo = UndoSteps(db)
        val id = undo.add(TestRows.uri(1), "part", null)
        undo.add(TestRows.uri(2), "part2", null)
        SongIndex(db).put(TestRows.complete(1))
        val before = undo.all()
        val state = readLog(logSources(app), Clock.systemDefaultZone())
        val entries = state.days.flatMap { it.entries }
        assertEquals(2, entries.size)
        assertEquals(TestRows.complete(1).title, entries.single { it.step.id == id }.title)
        assertTrue(entries.single { it.step.id != id }.gone)
        assertEquals(before, undo.all())
    }

    private companion object {
        const val NOON = 1_798_459_200_000L
    }
}
