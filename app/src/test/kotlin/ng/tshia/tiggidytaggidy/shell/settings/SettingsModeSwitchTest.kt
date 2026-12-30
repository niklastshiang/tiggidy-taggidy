package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.library.CheckIntervalStore
import ng.tshia.tiggidytaggidy.library.ExistingSongsStore
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllNumbers
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllPlan
import ng.tshia.tiggidytaggidy.shell.owner.PlannedSong
import ng.tshia.tiggidytaggidy.shell.owner.Started
import ng.tshia.tiggidytaggidy.shell.setup.FixTracker
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The switch of the mode in the settings (SPEC-suggestions 7, app-shell-76): to "Ask first" at
 * once, back to "Just do it" only after the question with the true numbers, the run through
 * `startAcceptAll` before the mode changes, and every answer, refusal and quick second tap.
 */
@RunWith(RobolectricTestRunner::class)
class SettingsModeSwitchTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences("mode-switch", Context.MODE_PRIVATE)
    private val libraryPrefs = context.getSharedPreferences("mode-switch-lib", Context.MODE_PRIVATE)
    private val flaky = FlakyPrefs(prefs)
    private val job = SupervisorJob()
    private val executor = Executors.newSingleThreadExecutor()
    // Counts what was handed to the pool and has not finished: a task that a running task hands on
    // (every withContext(io) after the first) is counted before the first one ends.
    private val pending = AtomicInteger()
    private val pool =
        object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                pending.incrementAndGet()
                executor.execute {
                    try {
                        block.run()
                    } finally {
                        pending.decrementAndGet()
                    }
                }
            }
        }

    private var asks = 0
    private var plan = planOf(0, 0)
    private var askFails = false
    private val starts = mutableListOf<AcceptAllPlan>()
    private var started: Started = Started.Run(7)
    private var startFails = false
    private var atWork = false
    private var modeDuringStart: WriteMode? = null
    private var modeOfAnotherStoreDuringStart: WriteMode? = null
    private var inAsk: () -> Unit = {}
    private var inStart: () -> Unit = {}
    private var inAtWork: () -> Unit = {}
    private var runRequests = 0

    @Before
    fun clean() {
        prefs.edit().clear().commit()
        libraryPrefs.edit().clear().commit()
    }

    @After
    fun end() {
        runBlocking { job.cancelAndJoin() }
        executor.shutdown()
        assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS))
    }

    private fun newStore() =
        SettingsStore(
            flaky,
            ExistingSongsStore(libraryPrefs),
            CheckIntervalStore(libraryPrefs),
            setupFinished = { true },
        )

    private val store = newStore()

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

    private fun controller(io: CoroutineDispatcher = Dispatchers.Unconfined) =
        SettingsController(
            scope = CoroutineScope(Dispatchers.Unconfined + job),
            io = io,
            store = store,
            read = {
                SettingsInput(
                    store.snapshot(),
                    store.interval,
                    emptyMap(),
                    false,
                    ng.tshia.tiggidytaggidy.models.Manifest.PINNED,
                    emptyList(),
                )
            },
            actions =
                SettingsActions(
                    changeInterval = {},
                    download = {},
                    deleteModels = {},
                    askAcceptAll = {
                        asks++
                        inAsk()
                        if (askFails) error("the index cannot be read")
                        plan
                    },
                    startAcceptAll = {
                        modeDuringStart = store.writeMode
                        modeOfAnotherStoreDuringStart = newStore().writeMode
                        inStart()
                        starts += it
                        if (startFails) error("WorkManager is not there")
                        started
                    },
                    acceptAllAtWork = {
                        inAtWork()
                        atWork
                    },
                    requestRun = { runRequests++ },
                ),
            fixes = FixTracker({ emptyList() }, {}),
        )

    /** Everything that was handed to [pool], and everything that handed on, has run. */
    private fun drain() {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (pending.get() != 0) {
            assertTrue("the pool did not go idle", System.nanoTime() < end)
            Thread.sleep(1)
        }
    }

    @Test
    fun toAskFirstStoresAtOnceSaysSoAndAsksOrStartsNothing() {
        val controller = controller()
        controller.reload()
        controller.setWriteMode(WriteMode.MANUAL)
        assertEquals(WriteMode.MANUAL, store.writeMode)
        assertTrue(store.writeModeChosen)
        assertEquals(WriteMode.MANUAL, controller.state.value!!.writeMode)
        assertEquals(ModeNote(ModeNoteKind.MANUAL), controller.modeSwitch.value.note)
        assertNull(controller.modeSwitch.value.question)
        assertEquals(0, asks)
        assertEquals(emptyList<AcceptAllPlan>(), starts)
    }

    @Test
    fun toAskFirstWhileARunOfAcceptAllIsAtWorkTheNoteSaysThatRunGoesOn() {
        atWork = true
        val controller = controller()
        controller.setWriteMode(WriteMode.MANUAL)
        assertEquals(WriteMode.MANUAL, store.writeMode)
        assertEquals(ModeNote(ModeNoteKind.MANUAL_RUN_GOES_ON), controller.modeSwitch.value.note)
        assertEquals(emptyList<AcceptAllPlan>(), starts)
    }

    @Test
    fun aTapOnTheModeThatIsSetChangesNothingAndSaysNothing() {
        store.writeMode = WriteMode.MANUAL
        val controller = controller()
        controller.setWriteMode(WriteMode.MANUAL)
        assertNull(controller.modeSwitch.value.note)
        assertEquals(0, asks)
        val auto = controller()
        store.writeMode = WriteMode.AUTOMATIC
        auto.setWriteMode(WriteMode.AUTOMATIC)
        assertNull(auto.modeSwitch.value.note)
        assertEquals(0, asks)
    }

    @Test
    fun aTapOnAskFirstWhileItOnlyHoldsForAnOpenFolderIsTheOwnersWord() {
        // SPEC-backup 11: the restored "Just do it" would come back with the last folder.
        store.writeMode = WriteMode.AUTOMATIC
        assertTrue(store.holdMode())
        val controller = controller()
        controller.setWriteMode(WriteMode.MANUAL)
        assertEquals(false, store.modeHeld)
        store.releaseMode()
        assertEquals(WriteMode.MANUAL, store.writeMode)
    }

    @Test
    fun theThemeFollowsColoursThatARestoredBackupBrought() {
        val controller = controller()
        store.colours = ColourSource.OWN
        assertEquals(ColourSource.ORIGINAL, controller.colours.value.source)
        controller.reload()
        assertEquals(ColourSource.OWN, controller.colours.value.source)
    }

    @Test
    fun backToAutomaticAsksWithTheTrueNumbersAndWritesNothingYet() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(9, 2)
        val controller = controller()
        controller.setWriteMode(WriteMode.AUTOMATIC)
        assertEquals(AcceptAllNumbers(9, 2), controller.modeSwitch.value.question)
        assertEquals(1, asks)
        assertEquals(WriteMode.MANUAL, store.writeMode)
        assertEquals(emptyList<AcceptAllPlan>(), starts)
    }

    @Test
    fun cancelLeavesTheModeManualAndStartsNothing() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(3, 0)
        val controller = controller()
        controller.setWriteMode(WriteMode.AUTOMATIC)
        controller.cancelModeSwitch()
        assertNull(controller.modeSwitch.value.question)
        assertNull(controller.modeSwitch.value.note)
        assertEquals(WriteMode.MANUAL, store.writeMode)
        assertEquals(emptyList<AcceptAllPlan>(), starts)
        controller.confirmModeSwitch()
        assertEquals(emptyList<AcceptAllPlan>(), starts)
        assertEquals(WriteMode.MANUAL, store.writeMode)
    }

    @Test
    fun theAnswerSwitchStartsTheRunOfThePlanThatWasShownAndOnlyThenChangesTheMode() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(9, 0)
        val controller = controller()
        controller.setWriteMode(WriteMode.AUTOMATIC)
        controller.confirmModeSwitch()
        assertEquals(listOf(plan), starts)
        assertTrue(starts.single() === plan)
        // While the run was being begun the stored mode still was manual, for every reader.
        assertEquals(WriteMode.MANUAL, modeDuringStart)
        assertEquals(WriteMode.MANUAL, modeOfAnotherStoreDuringStart)
        assertEquals(WriteMode.AUTOMATIC, store.writeMode)
        assertEquals(WriteMode.AUTOMATIC, controller.state.value!!.writeMode)
        assertNull(controller.modeSwitch.value.question)
        assertEquals(ModeNote(ModeNoteKind.STARTED, 9), controller.modeSwitch.value.note)
    }

    @Test
    fun oneSongIsTheSingularInTheQuestionAndTheNote() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(1, 0)
        val controller = controller()
        controller.setWriteMode(WriteMode.AUTOMATIC)
        assertEquals(AcceptAllNumbers(1, 0), controller.modeSwitch.value.question)
        controller.confirmModeSwitch()
        assertEquals(ModeNote(ModeNoteKind.STARTED, 1), controller.modeSwitch.value.note)
    }

    @Test
    fun withNothingToWriteThereIsNoQuestionAndNoRunAndTheModeChangesAtOnce() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(0, 4)
        val controller = controller()
        controller.setWriteMode(WriteMode.AUTOMATIC)
        assertNull(controller.modeSwitch.value.question)
        assertNull(controller.modeSwitch.value.note)
        assertEquals(WriteMode.AUTOMATIC, store.writeMode)
        assertEquals(1, asks)
        assertEquals(emptyList<AcceptAllPlan>(), starts)
    }

    @Test
    fun whenWhatWaitsCannotBeCountedTheModeStaysManualAndTheNoteSaysSo() {
        store.writeMode = WriteMode.MANUAL
        askFails = true
        val controller = controller()
        controller.setWriteMode(WriteMode.AUTOMATIC)
        assertEquals(WriteMode.MANUAL, store.writeMode)
        assertNull(controller.modeSwitch.value.question)
        assertEquals(ModeNote(ModeNoteKind.COULD_NOT_ASK), controller.modeSwitch.value.note)
    }

    @Test
    fun everyAnswerOfTheStartIsTold() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(2, 0)
        fun attempt(answer: Started, fails: Boolean = false): SettingsController {
            store.writeMode = WriteMode.MANUAL
            started = answer
            startFails = fails
            val controller = controller()
            controller.setWriteMode(WriteMode.AUTOMATIC)
            controller.confirmModeSwitch()
            return controller
        }
        val running = attempt(Started.AlreadyRunning)
        assertEquals(WriteMode.MANUAL, store.writeMode)
        assertEquals(ModeNote(ModeNoteKind.RUN_AT_WORK), running.modeSwitch.value.note)
        val failed = attempt(Started.Failed)
        assertEquals(WriteMode.MANUAL, store.writeMode)
        assertEquals(ModeNote(ModeNoteKind.COULD_NOT_START), failed.modeSwitch.value.note)
        val threw = attempt(Started.Run(1), fails = true)
        assertEquals(WriteMode.MANUAL, store.writeMode)
        assertEquals(ModeNote(ModeNoteKind.COULD_NOT_START), threw.modeSwitch.value.note)
        val nothing = attempt(Started.NothingToWrite)
        assertEquals(WriteMode.AUTOMATIC, store.writeMode)
        assertNull(nothing.modeSwitch.value.note)
    }

    @Test
    fun aSecondTapOnAutomaticWhileTheQuestionIsOpenAsksNothingAgain() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(2, 0)
        val controller = controller()
        controller.setWriteMode(WriteMode.AUTOMATIC)
        controller.setWriteMode(WriteMode.AUTOMATIC)
        assertEquals(1, asks)
        assertEquals(AcceptAllNumbers(2, 0), controller.modeSwitch.value.question)
    }

    @Test
    fun twoQuickTapsOnAutomaticWhileTheCountIsBeingReadAskOnce() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(2, 0)
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)
        inAsk = {
            inside.countDown()
            assertTrue(release.await(10, TimeUnit.SECONDS))
        }
        val controller = controller(pool)
        controller.setWriteMode(WriteMode.AUTOMATIC)
        assertTrue(inside.await(10, TimeUnit.SECONDS))
        controller.setWriteMode(WriteMode.AUTOMATIC)
        release.countDown()
        drain()
        assertEquals(1, asks)
        assertEquals(AcceptAllNumbers(2, 0), controller.modeSwitch.value.question)
        assertEquals(WriteMode.MANUAL, store.writeMode)
    }

    @Test
    fun aTapOnManualWhileTheCountIsBeingReadDropsTheAnswerOfTheCount() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(2, 0)
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)
        inAsk = {
            inside.countDown()
            assertTrue(release.await(10, TimeUnit.SECONDS))
        }
        val controller = controller(pool)
        controller.setWriteMode(WriteMode.AUTOMATIC)
        assertTrue(inside.await(10, TimeUnit.SECONDS))
        controller.setWriteMode(WriteMode.MANUAL)
        release.countDown()
        drain()
        assertNull(controller.modeSwitch.value.question)
        assertEquals(WriteMode.MANUAL, store.writeMode)
        assertEquals(emptyList<AcceptAllPlan>(), starts)
    }

    @Test
    fun aTapOnManualWhileTheRunIsBeingBegunKeepsTheOwnersNewerWishButTheRunWasConsented() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(2, 0)
        val controller = controller(pool)
        controller.setWriteMode(WriteMode.AUTOMATIC)
        drain()
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)
        inStart = {
            inside.countDown()
            assertTrue(release.await(10, TimeUnit.SECONDS))
        }
        controller.confirmModeSwitch()
        assertTrue(inside.await(10, TimeUnit.SECONDS))
        controller.setWriteMode(WriteMode.MANUAL)
        release.countDown()
        drain()
        assertEquals(WriteMode.MANUAL, store.writeMode)
        assertEquals(1, starts.size)
        assertNull(controller.modeSwitch.value.question)
    }

    @Test
    fun aSecondAnswerSwitchStartsNoSecondRun() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(2, 0)
        val controller = controller()
        controller.setWriteMode(WriteMode.AUTOMATIC)
        controller.confirmModeSwitch()
        controller.confirmModeSwitch()
        assertEquals(1, starts.size)
    }

    @Test
    fun theNoteGoesWhenItIsRead() {
        val controller = controller()
        controller.setWriteMode(WriteMode.MANUAL)
        controller.dismissModeNote()
        assertNull(controller.modeSwitch.value.note)
        assertFalse(controller.modeSwitch.value.question != null)
    }

    @Test
    fun theOwnersChoiceStartsNothingButTheRunHeConfirmed() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(2, 1)
        val controller = controller()
        controller.reload()
        controller.setWriteMode(WriteMode.AUTOMATIC)
        controller.cancelModeSwitch()
        controller.setWriteMode(WriteMode.MANUAL)
        controller.setWriteMode(WriteMode.AUTOMATIC)
        controller.cancelModeSwitch()
        assertEquals(emptyList<AcceptAllPlan>(), starts)
    }

    @Test
    fun toAskFirstThatCannotBeStoredSaysSoAndTheModeShownIsTheStoredOne() {
        store.writeMode = WriteMode.AUTOMATIC
        flaky.failCommit = true
        val controller = controller()
        controller.reload()
        controller.setWriteMode(WriteMode.MANUAL)
        assertEquals(ModeNote(ModeNoteKind.COULD_NOT_SAVE), controller.modeSwitch.value.note)
        assertEquals(WriteMode.AUTOMATIC, store.writeMode)
        assertEquals(WriteMode.AUTOMATIC, controller.state.value!!.writeMode)
    }

    @Test
    fun toJustDoItThatCannotBeStoredAfterTheRunBeganSaysThatTheRunGoesAndTheModeStayedAsk() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(3, 0)
        val controller = controller()
        controller.reload()
        controller.setWriteMode(WriteMode.AUTOMATIC)
        inStart = { flaky.failCommit = true }
        controller.confirmModeSwitch()
        assertEquals(1, starts.size)
        assertEquals(
            ModeNote(ModeNoteKind.STARTED_NOT_SAVED, 3),
            controller.modeSwitch.value.note,
        )
        flaky.failCommit = false
        assertEquals(WriteMode.MANUAL, store.writeMode)
        assertEquals(WriteMode.MANUAL, controller.state.value!!.writeMode)
        assertEquals(0, runRequests)
    }

    @Test
    fun toJustDoItWithNothingToWriteThatCannotBeStoredSaysSoAndStaysAsk() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(0, 0)
        flaky.failCommit = true
        val controller = controller()
        controller.reload()
        controller.setWriteMode(WriteMode.AUTOMATIC)
        assertEquals(ModeNote(ModeNoteKind.COULD_NOT_SAVE), controller.modeSwitch.value.note)
        assertEquals(WriteMode.MANUAL, store.writeMode)
        assertEquals(WriteMode.MANUAL, controller.state.value!!.writeMode)
        assertEquals(0, runRequests)
    }

    @Test
    fun leavingTheScreenBetweenTheStartOfTheRunAndTheStoringOfTheModeLosesNeitherStep() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(2, 0)
        val controller = controller(pool)
        controller.setWriteMode(WriteMode.AUTOMATIC)
        drain()
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)
        inStart = {
            inside.countDown()
            assertTrue(release.await(10, TimeUnit.SECONDS))
        }
        controller.confirmModeSwitch()
        assertTrue(inside.await(10, TimeUnit.SECONDS))
        // The owner leaves the settings: the screen's scope is cancelled while the run is begun.
        job.cancel()
        release.countDown()
        drain()
        assertEquals(1, starts.size)
        assertEquals(WriteMode.AUTOMATIC, store.writeMode)
    }

    @Test
    fun anOlderSlowTapOnManualNeverLandsAfterANewerTapOnAutomatic() {
        store.writeMode = WriteMode.AUTOMATIC
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)
        inAtWork = {
            inside.countDown()
            assertTrue(release.await(10, TimeUnit.SECONDS))
        }
        val controller = controller(pool)
        controller.setWriteMode(WriteMode.MANUAL)
        assertTrue(inside.await(10, TimeUnit.SECONDS))
        controller.setWriteMode(WriteMode.AUTOMATIC)
        release.countDown()
        drain()
        drain()
        assertEquals(WriteMode.AUTOMATIC, store.writeMode)
        assertNull(controller.modeSwitch.value.question)
        assertEquals(0, asks)
    }

    @Test
    fun anOlderSlowTapOnAutomaticNeverLandsAfterANewerTapOnManual() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(0, 0)
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)
        inAsk = {
            inside.countDown()
            assertTrue(release.await(10, TimeUnit.SECONDS))
        }
        val controller = controller(pool)
        controller.setWriteMode(WriteMode.AUTOMATIC)
        assertTrue(inside.await(10, TimeUnit.SECONDS))
        controller.setWriteMode(WriteMode.MANUAL)
        release.countDown()
        drain()
        drain()
        assertEquals(WriteMode.MANUAL, store.writeMode)
    }

    @Test
    fun theSwitchToJustDoItAsksForTheOrdinaryRunOfTheJobOnceAndOnlyWhenItIsStored() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(2, 0)
        val controller = controller()
        controller.setWriteMode(WriteMode.AUTOMATIC)
        assertEquals(0, runRequests)
        controller.cancelModeSwitch()
        assertEquals(0, runRequests)
        controller.setWriteMode(WriteMode.AUTOMATIC)
        controller.confirmModeSwitch()
        assertEquals(WriteMode.AUTOMATIC, store.writeMode)
        assertEquals(1, runRequests)
        // To manual, or a tap on the mode that is set, asks for nothing.
        controller.setWriteMode(WriteMode.AUTOMATIC)
        controller.setWriteMode(WriteMode.MANUAL)
        assertEquals(1, runRequests)
    }

    @Test
    fun withNothingToWriteTheSwitchAlsoAsksForTheRun() {
        store.writeMode = WriteMode.MANUAL
        plan = planOf(0, 0)
        val controller = controller()
        controller.setWriteMode(WriteMode.AUTOMATIC)
        assertEquals(WriteMode.AUTOMATIC, store.writeMode)
        assertEquals(1, runRequests)
    }
}
