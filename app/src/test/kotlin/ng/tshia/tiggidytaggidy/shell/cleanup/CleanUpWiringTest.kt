package ng.tshia.tiggidytaggidy.shell.cleanup

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The clean-up on the real index and memory. */
@RunWith(RobolectricTestRunner::class)
class CleanUpWiringTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    @get:Rule val compose = createComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val database = QueueDatabase.shared(app)

    private fun withCredit(id: Int, title: String): IndexedSong =
        TestRows.complete(id)
            .copy(
                title = title,
                syncedLines =
                    listOf("Written by Jane Doe", "one", "two", "three").mapIndexed { i, text ->
                        TimedLine(1000u * i.toUInt(), text)
                    },
            )

    private fun fill(vararg rows: IndexedSong) = rows.forEach { SongIndex(database).put(it) }

    /** The process's database is the same for every test. */
    @After fun tearDown() = SongIndex(database).all().forEach { SongIndex(database).delete(it.uri) }

    @Test
    fun theSongsWithSomethingToCleanComeByNameWithoutThoseTakenBack() {
        fill(withCredit(1, "beta"), withCredit(2, "Alpha"), withCredit(3, "Gamma"))
        fill(withCredit(4, "Delta"), TestRows.complete(5))
        val memory = PipelineMemory(database)
        memory.rememberTakenBack(TestRows.uri(3), TestRows.stamp)
        // Changed since by someone else: it is a new file and is offered again.
        memory.rememberTakenBack(TestRows.uri(4), FileStamp(1, 1, 1))
        assertEquals(listOf("Alpha", "beta", "Delta"), songsToClean(database).map { it.heading })
    }

    @Test
    fun theProcessHasOneCleanUp() {
        assertSame(cleanUpRun(app), cleanUpRun(app))
    }

    @Test
    fun aSongTheQueueDoesNotKnowIsGone() = runBlocking {
        // A song of its own: another test class may have left song 1 in the process's queue.
        fill(withCredit(77, "Alpha"))
        val song = songsToClean(database).single()
        assertEquals(WriteResult.GONE, newCleanUpRun(app).cleanOne(song))
    }

    @Test
    fun theRouteShowsWhatTheIndexHolds() {
        fill(withCredit(1, "Alpha"))
        val controller =
            cleanUpController(app, CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined)
        compose.setContent {
            TiggidyTheme(darkTheme = false) { CleanUpRoute(controller, {}, onTop = true) }
        }
        compose.onNodeWithText("Alpha").assertExists()
        compose.onNodeWithText("Clean up 1 song").assertExists()
    }

    @Test
    fun theViewModelKeepsItsController() {
        val model = CleanUpViewModel(app)
        assertSame(model.controller, model.controller)
    }
}
