package ng.tshia.tiggidytaggidy.shell.list

import android.content.Context
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.ScanResult
import ng.tshia.tiggidytaggidy.shell.parts.CardBody
import ng.tshia.tiggidytaggidy.shell.settings.FoldStore
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The dialog of "Undo the last run" from the top bar (SPEC-changes-shown 15 to 17): it asks about
 * the run as it stands, lists that run's songs, and is confirmed for that run's number only. The io
 * work runs on threads of its own, and each test waits for the state it expects.
 */
@RunWith(RobolectricTestRunner::class)
class ListLastRunAskTest {
    private val prefs =
        RuntimeEnvironment.getApplication()
            .getSharedPreferences("last-run-ask", Context.MODE_PRIVATE)
    private val executor = Executors.newFixedThreadPool(2) { Thread(it, "list-io") }
    private val io = executor.asCoroutineDispatcher()
    private val job = SupervisorJob()
    private val calls = java.util.Collections.synchronizedList(mutableListOf<String>())

    /** The undo store's last run and its songs; a later run begins by changing these. */
    @Volatile private var lastId = 7L
    @Volatile private var lastSongs = 3

    @Volatile private var listing: (Long) -> List<RunRow>? = { rows(3) }

    /** The read of the list waits here while it is set. */
    @Volatile private var hold: CountDownLatch? = null
    private val readStarted = CountDownLatch(1)

    private fun rows(n: Int) =
        (1..n).map { RunRow(TestRows.uri(it), "Song $it", "Artist", CardBody.NoDetails, false) }

    @After
    fun tearDown() {
        hold?.countDown()
        runBlocking { job.cancelAndJoin() }
        io.close()
        executor.shutdown()
    }

    private val controller by lazy {
        ListController(
            scope = CoroutineScope(Dispatchers.Unconfined + job),
            io = io,
            sources =
                ListSources(
                    songs = { listOf(TestRows.complete(1)) },
                    queued = { emptySet() },
                    settings = { SettingsSnapshot() },
                    steps = { emptyList() },
                    lastRunSongs = { lastSongs },
                    lastRunId = { lastId },
                    lastRunList = { run ->
                        calls += "list$run"
                        readStarted.countDown()
                        hold?.await()
                        listing(run)
                    },
                ),
            builder = ListStateBuilder({ _, _ -> Memory.New }),
            fold = FoldStore(prefs),
            aligning = MutableStateFlow(null),
            scan = { ScanResult.DONE },
            cancelAlignment = {},
            synchroniseNow = {},
            recordRefusal = {},
            runs = MutableSharedFlow(),
            ownersWrites = MutableStateFlow(null),
            songsOfRun = { run -> lastSongs.takeIf { run == lastId } },
            takeBackRun = { run ->
                calls += "takeBack$run"
                LastRunResult(lastSongs, 0).takeIf { run == lastId }
            },
            takeBackLastRun = {
                calls += "takeBackLast"
                LastRunResult(lastSongs, 0)
            },
        )
    }

    private fun await(wanted: (AcceptAllPart) -> Boolean): ListState = runBlocking {
        withTimeout(3_000) { controller.state.first { it != null && wanted(it.accept) }!! }
    }

    private fun joinIo() {
        // Everything the io threads were given before this call has ended when these return.
        val done = CountDownLatch(2)
        repeat(2) { executor.execute { done.countDown() } }
        assertTrue(done.await(3, TimeUnit.SECONDS))
    }

    @Test
    fun theTopBarAsksAboutTheLastRunAsItStandsAndListsItsSongs() {
        controller.askTakeBackLastRun()
        val shown = await { it.takeBackList != null }
        assertEquals(TakeBackAsk(7, 3), shown.accept.takeBack)
        assertEquals(rows(3), shown.accept.takeBackList)
        assertEquals(listOf("list7"), calls)
    }

    @Test
    fun whileTheSongsAreReadTheQuestionIsThereWithoutAList() {
        hold = CountDownLatch(1)
        controller.askTakeBackLastRun()
        val asked = await { it.takeBack != null }
        assertNull(asked.accept.takeBackList)
        assertTrue(readStarted.await(3, TimeUnit.SECONDS))
        hold!!.countDown()
        await { it.takeBackList != null }
    }

    @Test
    fun askingTakesNothingBackAndWritesNothing() {
        controller.askTakeBackLastRun()
        await { it.takeBackList != null }
        joinIo()
        assertEquals(listOf("list7"), calls)
    }

    @Test
    fun noRunAtAllAsksNothingAndSaysSo() {
        lastId = 0
        lastSongs = 0
        controller.askTakeBackLastRun()
        val none = await { it.note == AcceptAllNote.RUN_NOT_LAST }
        joinIo()
        assertNull(none.accept.takeBack)
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun aRunWithNoStepLeftAsksNothingAndSaysSo() {
        lastSongs = 0
        controller.askTakeBackLastRun()
        val none = await { it.note == AcceptAllNote.RUN_NOT_LAST }
        joinIo()
        assertNull(none.accept.takeBack)
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun aListReadThatThrowsLeavesTheQuestionWithAnEmptyList() {
        listing = { error("the database is closed") }
        controller.askTakeBackLastRun()
        val shown = await { it.takeBackList != null }
        assertEquals(TakeBackAsk(7, 3), shown.accept.takeBack)
        assertEquals(emptyList<RunRow>(), shown.accept.takeBackList)
    }

    @Test
    fun aRunThatIsNotTheLastAnyMoreByTheTimeItsListIsReadClosesTheQuestion() {
        listing = { null }
        controller.askTakeBackLastRun()
        val closed = await { it.note == AcceptAllNote.RUN_NOT_LAST }
        assertNull(closed.accept.takeBack)
        assertNull(closed.accept.takeBackList)
    }

    @Test
    fun theConfirmationIsForTheRunThatWasListed() {
        controller.askTakeBackLastRun()
        await { it.takeBackList != null }
        controller.confirmTakeBackRun()
        val done = runBlocking {
            withTimeout(3_000) { controller.state.first { it?.lastRunResult != null }!! }
        }
        assertEquals(LastRunResult(3, 0), done.lastRunResult)
        assertEquals(listOf("list7", "takeBack7"), calls)
        assertNull(done.accept.takeBack)
        assertNull(done.accept.takeBackList)
    }

    @Test
    fun aRunThatBeginsWhileTheDialogIsOpenIsNotTakenBackAndTheOwnerIsTold() {
        controller.askTakeBackLastRun()
        await { it.takeBackList != null }
        // A run of the job begins: it has more songs, and another number.
        lastId = 8
        lastSongs = 5
        controller.confirmTakeBackRun()
        val told = await { it.note == AcceptAllNote.RUN_NOT_LAST }
        joinIo()
        assertNull(told.accept.takeBack)
        assertNull(told.lastRunResult)
        assertEquals(listOf("list7"), calls)
    }

    @Test
    fun theSameNumberOfSongsInAnotherRunIsNotTheRunThatWasListed() {
        controller.askTakeBackLastRun()
        await { it.takeBackList != null }
        lastId = 8
        controller.confirmTakeBackRun()
        await { it.note == AcceptAllNote.RUN_NOT_LAST }
        joinIo()
        assertEquals(listOf("list7"), calls)
    }

    @Test
    fun aListThatArrivesAfterTheDialogWasDismissedIsNotShown() {
        hold = CountDownLatch(1)
        controller.askTakeBackLastRun()
        await { it.takeBack != null }
        assertTrue(readStarted.await(3, TimeUnit.SECONDS))
        controller.dismissTakeBackRun()
        hold!!.countDown()
        joinIo()
        // The dismissal reaches the state on its own; the list has been read by now.
        val after = await { it.takeBack == null }.accept
        assertNull(after.takeBack)
        assertNull(after.takeBackList)
    }

    @Test
    fun severalHundredSongsReachTheDialogWhole() {
        lastSongs = 800
        listing = { rows(800) }
        controller.askTakeBackLastRun()
        val shown = await { it.takeBackList != null }
        assertEquals(800, shown.accept.takeBackList!!.size)
        assertEquals(TakeBackAsk(7, 800), shown.accept.takeBack)
    }
}
