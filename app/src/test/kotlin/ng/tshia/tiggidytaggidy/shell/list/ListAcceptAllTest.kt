package ng.tshia.tiggidytaggidy.shell.list

import android.content.Context
import android.net.Uri
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllEnd
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllNumbers
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllPlan
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllState
import ng.tshia.tiggidytaggidy.shell.owner.PlannedSong
import ng.tshia.tiggidytaggidy.shell.owner.SongEnd
import ng.tshia.tiggidytaggidy.shell.owner.Started
import ng.tshia.tiggidytaggidy.shell.settings.FoldStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The list's part of "Accept all" (SPEC-suggestions 10, app-shell-75): the question with the true
 * numbers, the start of the plan that was shown, every answer of the start, Cancel, the run's
 * progress and end, and the dismissal. The desk is a fake; the real one over built files is
 * `AcceptAllTest`. The io work runs on a thread of its own, never the test's (the main thread's),
 * and each test joins what it started by waiting for the state it expects.
 */
@RunWith(RobolectricTestRunner::class)
class ListAcceptAllTest {
    private val prefs =
        RuntimeEnvironment.getApplication()
            .getSharedPreferences("accept-test", Context.MODE_PRIVATE)
    // Two threads, as the real io dispatcher has several: a read of the files can overtake or lag.
    private val executor = Executors.newFixedThreadPool(2) { Thread(it, "list-io") }
    private val io = executor.asCoroutineDispatcher()
    private val live = MutableStateFlow<AcceptAllState?>(null)
    private val calls = java.util.Collections.synchronizedList(mutableListOf<String>())
    private val threads = java.util.Collections.synchronizedList(mutableListOf<String>())
    private var stored: AcceptAllState? = null
    private var plan = planOf(3, onlyDiffers = 2)
    private var asking: () -> AcceptAllPlan = { plan }
    private var starting: (AcceptAllPlan) -> Started = { Started.Run(7) }
    private val started = AtomicReference<AcceptAllPlan?>(null)
    private val cancelled = java.util.concurrent.CountDownLatch(1)
    private val dismissed = java.util.concurrent.CountDownLatch(1)

    /** A read of the files that has begun waits here until it is let go (null: none is held). */
    @Volatile private var hold: java.util.concurrent.CountDownLatch? = null
    private val readHeld = java.util.concurrent.CountDownLatch(1)
    private val readReturned = java.util.concurrent.CountDownLatch(1)

    /** The undo store's last run: its number and how many songs it would take back. */
    @Volatile private var lastId = 0L
    @Volatile private var lastSongs = 0

    /** What taking back run n gives; the default takes every song of the last run back. */
    @Volatile
    private var takingBack: (Long) -> LastRunResult? = { run ->
        LastRunResult(lastSongs, 0).takeIf { run == lastId }
    }

    /** What "Undo the last run" of the top bar gives. */
    @Volatile private var takingBackLast: () -> LastRunResult = { LastRunResult(lastSongs, 0) }

    /** The controller's scope, ended and joined before the io pool is closed. */
    private val job = kotlinx.coroutines.SupervisorJob()

    @After
    fun tearDown() {
        // A build or a dismissal that is still under way finishes (or is cancelled) here, never
        // against a closed pool.
        runBlocking { job.cancelAndJoin() }
        io.close()
        executor.shutdown()
    }

    private fun planOf(songs: Int, onlyDiffers: Int) =
        AcceptAllPlan(
            (1..songs).map {
                PlannedSong(
                    TestRows.uri(it),
                    FileStamp(1, 2, 3),
                    mapOf(SuggestionItem.ALBUM to "h$it"),
                )
            },
            onlyDiffers,
        )

    private fun state(
        total: Int = 5,
        written: Int = 0,
        not: Map<SongEnd, Int> = emptyMap(),
        inHand: Uri? = null,
        title: String? = null,
        end: AcceptAllEnd? = null,
    ) = AcceptAllState(7, total, written, not, inHand, title, end)

    private val desk =
        AcceptAllDesk(
            ask = {
                threads += Thread.currentThread().name.substringBefore(" @")
                calls += "ask"
                asking()
            },
            start = {
                threads += Thread.currentThread().name.substringBefore(" @")
                calls += "start"
                started.set(it)
                starting(it)
            },
            cancel = {
                threads += Thread.currentThread().name.substringBefore(" @")
                calls += "cancel"
                cancelled.countDown()
            },
            dismiss = {
                threads += Thread.currentThread().name.substringBefore(" @")
                calls += "dismiss"
                live.value = null
                stored = null
                dismissed.countDown()
            },
            live = live,
            stored = {
                val read = stored
                hold?.let {
                    readHeld.countDown()
                    it.await()
                    readReturned.countDown()
                }
                read
            },
        )

    private val controller by lazy {
        ListController(
            scope = CoroutineScope(Dispatchers.Unconfined + job),
            io = io,
            sources =
                ListSources(
                    songs = { listOf(TestRows.complete(1), TestRows.bare(2)) },
                    queued = { emptySet() },
                    settings = { ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot() },
                    steps = { emptyList() },
                    lastRunSongs = { lastSongs },
                    lastRunId = { lastId },
                ),
            builder = ListStateBuilder({ _, _ -> Memory.New }),
            fold = FoldStore(prefs),
            aligning = MutableStateFlow(null),
            scan = { ng.tshia.tiggidytaggidy.shell.index.ScanResult.DONE },
            cancelAlignment = {},
            synchroniseNow = {},
            recordRefusal = {},
            runs = kotlinx.coroutines.flow.MutableSharedFlow(),
            ownersWrites = MutableStateFlow(null),
            acceptAll = desk,
            songsOfRun = { run -> lastSongs.takeIf { run == lastId } },
            takeBackRun = { run ->
                calls += "takeBack$run"
                takingBack(run)
            },
            takeBackLastRun = {
                calls += "takeBackLast"
                takingBackLast()
            },
        )
    }

    /** Waits until the list's state is one that [wanted] accepts; fails after ten seconds. */
    private fun await(wanted: (ListState) -> Boolean): ListState = runBlocking {
        withTimeout(10_000) { controller.state.first { it != null && wanted(it) }!! }
    }

    private fun part() = controller.state.value!!.accept

    @Test
    fun theQuestionShowsTheTrueNumbersOffTheMainThreadAndStartsNothing() {
        await { it.songs.isNotEmpty() }
        controller.askAcceptAll()
        val shown = await { it.accept.question != null }
        assertEquals(AcceptAllNumbers(3, 2), shown.accept.question)
        assertEquals(listOf("ask"), calls)
        assertEquals(listOf("list-io"), threads)
        assertNull(started.get())
    }

    @Test
    fun confirmingStartsThePlanThatWasShownOffTheMainThread() {
        await { it.songs.isNotEmpty() }
        controller.askAcceptAll()
        await { it.accept.question != null }
        // The run is there from its start on, not before: a read still under way would show it.
        starting = {
            stored = state(total = 3)
            Started.Run(7)
        }
        controller.confirmAcceptAll()
        val shown = await { it.accept.run != null }
        assertSame(plan, started.get())
        assertNull(shown.accept.question)
        assertNull(shown.accept.note)
        assertEquals(listOf("ask", "start"), calls)
        assertEquals(listOf("list-io", "list-io"), threads)
        assertTrue(shown.accept.working)
        assertEquals(3, shown.accept.run!!.total)
    }

    @Test
    fun everyAnswerOfTheStartIsShown() {
        val answers =
            mapOf(
                Started.AlreadyRunning to AcceptAllNote.ALREADY_RUNNING,
                Started.NothingToWrite to AcceptAllNote.NOTHING_TO_WRITE,
                Started.Failed to AcceptAllNote.COULD_NOT_START,
            )
        await { it.songs.isNotEmpty() }
        for ((answer, note) in answers) {
            starting = { answer }
            controller.askAcceptAll()
            await { it.accept.question != null }
            controller.confirmAcceptAll()
            val shown = await { it.accept.note == note }
            assertNull(shown.accept.question)
            assertNull(shown.accept.run)
        }
        // A run that began says so by its card, and clears what was said before.
        starting = { Started.Run(8) }
        stored = state()
        controller.askAcceptAll()
        await { it.accept.question != null }
        controller.confirmAcceptAll()
        val shown = await { it.accept.run != null }
        assertNull(shown.accept.note)
    }

    @Test
    fun withNothingToWriteThereIsNoQuestionAndTheOwnerIsTold() {
        plan = planOf(0, onlyDiffers = 4)
        await { it.songs.isNotEmpty() }
        controller.askAcceptAll()
        val shown = await { it.accept.note != null }
        assertEquals(AcceptAllNote.NOTHING_TO_WRITE, shown.accept.note)
        assertNull(shown.accept.question)
        assertEquals(listOf("ask"), calls)
    }

    @Test
    fun aQuestionThatCannotBeAskedAndAStartThatThrowsAreToldAndNothingIsLeftHalfDone() {
        await { it.songs.isNotEmpty() }
        asking = { throw java.io.IOException("the disk") }
        controller.askAcceptAll()
        assertEquals(AcceptAllNote.COULD_NOT_ASK, await { it.accept.note != null }.accept.note)
        asking = { plan }
        starting = { throw IllegalStateException("work manager") }
        controller.askAcceptAll()
        await { it.accept.question != null }
        controller.confirmAcceptAll()
        assertEquals(
            AcceptAllNote.COULD_NOT_START,
            await { it.accept.note == AcceptAllNote.COULD_NOT_START }.accept.note,
        )
        assertNull(part().question)
    }

    @Test
    fun cancellingTheQuestionStartsNothingAndAConfirmAfterItDoesNothing() {
        await { it.songs.isNotEmpty() }
        controller.askAcceptAll()
        await { it.accept.question != null }
        controller.dismissQuestion()
        // The state is rebuilt by the collector, which may still be running on the thread that
        // set the question; the test waits for it instead of reading at once.
        await { it.accept.question == null }
        controller.confirmAcceptAll()
        assertNull(started.get())
        assertEquals(listOf("ask"), calls)
    }

    @Test
    fun theProgressIsTheRunsLiveStateAndTheEndStaysUntilItIsDismissed() {
        await { it.songs.isNotEmpty() }
        live.value = state(total = 5, written = 2, inHand = TestRows.uri(3), title = "Blaue Stunde")
        val working = await { it.accept.run != null }
        assertTrue(working.accept.working)
        assertEquals("Blaue Stunde", working.accept.run!!.title)
        live.value =
            state(total = 5, written = 4, not = mapOf(SongEnd.GONE to 1), end = AcceptAllEnd.DONE)
        val ended = await { it.accept.ended }
        assertFalse(ended.accept.working)
        controller.dismissAcceptAll()
        val gone = await { it.accept.run == null }
        assertEquals(listOf("dismiss"), calls)
        assertEquals(listOf("list-io"), threads)
        assertNull(gone.accept.run)
    }

    @Test
    fun aRunThatEndedWhileTheAppWasClosedIsSeenAgainAtTheNextStart() {
        stored =
            state(total = 5, written = 3, not = mapOf(SongEnd.BUSY to 2), end = AcceptAllEnd.DONE)
        val shown = await { it.accept.ended }
        assertEquals(3, shown.accept.run!!.written)
        // Coming to the front reads the files again.
        stored = state(total = 9, written = 9, end = AcceptAllEnd.DONE)
        controller.cameToFront()
        await { it.accept.run?.total == 9 }
    }

    @Test
    fun theLiveStateBeatsWhatTheFilesSaidAtTheStart() {
        stored = state(total = 5, written = 1)
        await { it.accept.run?.written == 1 }
        live.value = state(total = 5, written = 3)
        assertEquals(3, await { it.accept.run?.written == 3 }.accept.run!!.written)
    }

    @Test
    fun cancelStopsTheRunBetweenTwoSongsAndSaysItIsUnderWayUntilTheEnd() {
        await { it.songs.isNotEmpty() }
        live.value = state(total = 5, written = 1, inHand = TestRows.uri(2), title = "Song")
        await { it.accept.working }
        assertFalse(part().cancelling)
        controller.cancelAcceptAll()
        val cancelling = await { it.accept.cancelling }
        assertTrue(cancelling.accept.working)
        // The cancel itself runs on the io thread: joined by its latch, not waited for by time.
        assertTrue(cancelled.await(10, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals(listOf("cancel"), calls)
        assertEquals(listOf("list-io"), threads)
        // The run ended: nothing is under way any more.
        live.value = state(total = 5, written = 1, end = AcceptAllEnd.CANCELLED)
        val ended = await { it.accept.ended }
        assertFalse(ended.accept.cancelling)
        assertNotEquals(null, ended.accept.run)
    }

    /**
     * Both threads of the io dispatcher are idle: whatever they ran, including what followed it.
     */
    private fun joinIo() {
        val both = java.util.concurrent.CyclicBarrier(2)
        val tasks =
            List(2) { executor.submit { both.await(10, java.util.concurrent.TimeUnit.SECONDS) } }
        tasks.forEach { it.get(10, java.util.concurrent.TimeUnit.SECONDS) }
    }

    /** The dismissal's own work has ended, while the held read still holds its thread. */
    private fun joinIo2() {
        await { it.accept.run == null }
    }

    @Test
    fun aReadOfTheFilesThatBeganBeforeTheDismissalDoesNotBringTheCardBack() {
        stored = state(total = 5, written = 3, end = AcceptAllEnd.DONE)
        await { it.accept.ended }
        // Coming to the front begins a read that still sees the run; the card is dismissed
        // meanwhile.
        hold = java.util.concurrent.CountDownLatch(1)
        controller.cameToFront()
        assertTrue(readHeld.await(10, java.util.concurrent.TimeUnit.SECONDS))
        controller.dismissAcceptAll()
        assertTrue(dismissed.await(10, java.util.concurrent.TimeUnit.SECONDS))
        joinIo2()
        hold!!.countDown()
        assertTrue(readReturned.await(10, java.util.concurrent.TimeUnit.SECONDS))
        joinIo()
        assertNull(part().run)
    }

    @Test
    fun cancelWithoutARunAtWorkSetsNothingAndAsksForNothing() {
        await { it.songs.isNotEmpty() }
        controller.cancelAcceptAll()
        joinIo()
        assertFalse(part().cancelling)
        assertEquals(emptyList<String>(), calls)
        // An ended run is no run at work either.
        live.value = state(total = 5, written = 5, end = AcceptAllEnd.DONE)
        await { it.accept.ended }
        controller.cancelAcceptAll()
        joinIo()
        assertFalse(part().cancelling)
        assertEquals(emptyList<String>(), calls)
    }

    private fun endedRun(written: Int = 3) =
        state(total = 3, written = written, end = AcceptAllEnd.DONE)

    private fun showEnd(written: Int = 3, last: Long, songs: Int) {
        lastId = last
        lastSongs = songs
        live.value = endedRun(written)
        controller.reload()
        await { it.accept.ended && it.lastRunId == last }
    }

    @Test
    fun theEndCardOffersTakeBackWhenThisRunWroteAndIsTheLastRun() {
        showEnd(last = 7, songs = 3)
        assertTrue(controller.state.value!!.acceptRunTakeBack)
        controller.askTakeBackRun()
        val asked = await { it.accept.takeBack != null }
        assertEquals(TakeBackAsk(7, 3), asked.accept.takeBack)
        controller.confirmTakeBackRun()
        // The result and the question reach the state by two flows, in either order.
        val done = await { it.lastRunResult != null && it.accept.takeBack == null }
        assertEquals(LastRunResult(3, 0), done.lastRunResult)
        assertNull(done.accept.takeBack)
        // The run is taken back: its card goes, and so does its record (SPEC-suggestions 10).
        await { it.accept.run == null }
        assertEquals(listOf("takeBack7", "dismiss"), calls)
    }

    @Test
    fun aRunTakenBackFromTheEndCardLeavesNoCardInMemoryNorInTheRecord() {
        stored = endedRun()
        showEnd(last = 7, songs = 3)
        controller.askTakeBackRun()
        await { it.accept.takeBack != null }
        controller.confirmTakeBackRun()
        val gone = await { it.lastRunResult != null && it.accept.run == null }
        assertEquals(LastRunResult(3, 0), gone.lastRunResult)
        assertNull(stored)
        assertEquals(listOf("takeBack7", "dismiss"), calls)
        // A start of the app or a return to the list reads the record again: no card.
        controller.cameToFront()
        joinIo()
        assertNull(part().run)
    }

    @Test
    fun aRunTakenBackFromTheTopBarLeavesNoCard() {
        stored = endedRun()
        showEnd(last = 7, songs = 3)
        controller.takeBackLastRun()
        val gone = await { it.lastRunResult != null && it.accept.run == null }
        assertEquals(LastRunResult(3, 0), gone.lastRunResult)
        assertNull(stored)
        assertEquals(listOf("takeBackLast", "dismiss"), calls)
    }

    @Test
    fun aTopBarTakeBackOfAnotherRunLeavesThisRunsCard() {
        showEnd(last = 9, songs = 2)
        controller.takeBackLastRun()
        await { it.lastRunResult != null }
        joinIo()
        assertEquals(listOf("takeBackLast"), calls)
        assertEquals(3, part().run!!.written)
    }

    @Test
    fun aPartTakeBackTellsTheTruthAndTheCardGoesBecauseItWouldBeUntrue() {
        showEnd(last = 7, songs = 3)
        takingBack = { LastRunResult(2, 1) }
        controller.askTakeBackRun()
        await { it.accept.takeBack != null }
        controller.confirmTakeBackRun()
        val done = await { it.lastRunResult != null && it.accept.run == null }
        assertEquals(LastRunResult(2, 1), done.lastRunResult)
        assertEquals(listOf("takeBack7", "dismiss"), calls)
    }

    @Test
    fun aTakeBackThatTookNothingLeavesTheCardAsItWas() {
        showEnd(last = 7, songs = 3)
        takingBack = { LastRunResult(0, 3) }
        controller.askTakeBackRun()
        await { it.accept.takeBack != null }
        controller.confirmTakeBackRun()
        val done = await { it.lastRunResult != null }
        assertEquals(LastRunResult(0, 3), done.lastRunResult)
        joinIo()
        assertEquals(listOf("takeBack7"), calls)
        assertEquals(3, part().run!!.written)
    }

    @Test
    fun aRunThatWroteNothingDoesNotOfferTheTakeBackOfAnOlderRun() {
        showEnd(written = 0, last = 5, songs = 2)
        assertFalse(controller.state.value!!.acceptRunTakeBack)
        // Not even when the last run happens to carry this run's number.
        showEnd(written = 0, last = 7, songs = 2)
        assertFalse(controller.state.value!!.acceptRunTakeBack)
    }

    @Test
    fun aLaterRunOfTheJobTakesTheOfferAway() {
        showEnd(last = 9, songs = 1)
        assertFalse(controller.state.value!!.acceptRunTakeBack)
        controller.askTakeBackRun()
        val said = await { it.accept.note == AcceptAllNote.RUN_NOT_LAST }
        assertNull(said.accept.takeBack)
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun aLaterRunBetweenTheDialogAndTheConfirmationTakesNothingBack() {
        showEnd(last = 7, songs = 3)
        controller.askTakeBackRun()
        await { it.accept.takeBack != null }
        // The job writes a later run while the dialog is open.
        lastId = 9
        lastSongs = 1
        controller.confirmTakeBackRun()
        val said = await { it.accept.note == AcceptAllNote.RUN_NOT_LAST }
        assertNull(said.accept.takeBack)
        assertNull(said.lastRunResult)
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun theTakeBackQuestionCanBeDismissed() {
        showEnd(last = 7, songs = 3)
        controller.askTakeBackRun()
        await { it.accept.takeBack != null }
        controller.dismissTakeBackRun()
        assertNull(await { it.accept.takeBack == null }.accept.takeBack)
        assertEquals(emptyList<String>(), calls)
    }
}
