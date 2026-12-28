package ng.tshia.tiggidytaggidy.shell.setup

import android.content.Context
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.testing.WorkManagerTestInitHelper
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.index.ScanProgress
import ng.tshia.tiggidytaggidy.shell.index.ScanResult
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private class StillScan : FirstScan {
    override val progress = MutableStateFlow<ScanProgress?>(null)

    override suspend fun run(): ScanResult = ScanResult.DONE
}

/**
 * The bar step's flow (SPEC-setup-bar 1 to 5, 8; app-shell-126) as the mode step's: a tap stores
 * nothing, Continue stores every switch in one write and the answer, a store that fails keeps the
 * step, a second press does nothing, there is no Skip, and an update with a finished setup never
 * sees the step and keeps its bar.
 */
@RunWith(RobolectricTestRunner::class)
class SetupFlowBarTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val stored = mutableListOf<BarChoice>()
    private var storeWorks = true
    private val storeThreads = mutableListOf<Thread>()
    private var shownBar = BarChoice.DEFAULT
    private var mode: WriteMode? = null
    private var consents = 0

    private fun facts(store: SetupStore) =
        SetupFacts(
            PermissionState(Requirement.entries.associateWith { false }, false),
            false,
            false,
            false,
            441_314_679L,
            genreMoodBytes = 112_922_657L,
            modeChosen = mode != null,
            bar = shownBar.items + (if (shownBar.improve) setOf(BarItem.COVER) else emptySet()),
            barChosen = store.barChosen,
        )

    private fun flow(
        store: SetupStore = setupStore(context),
        initial: BarChoice = BarChoice.DEFAULT,
    ): SetupFlow {
        shownBar = initial
        return SetupFlow(
            { facts(store) },
            store,
            StillScan(),
            giveConsent = { consents++ },
            storedMode = { mode },
            storeMode = {
                mode = it
                true
            },
            storedBar = { shownBar },
            storeBar = {
                storeThreads += Thread.currentThread()
                stored += it
                if (storeWorks) shownBar = it
                storeWorks
            },
        )
    }

    private fun SetupFlow.step(): SetupState.AtStep = current.value as SetupState.AtStep

    private fun SetupFlow.advanceTo(target: SetupStep) {
        while (step().current.step != target) {
            val moved = runBlocking {
                when (step().current.step) {
                    SetupStep.WRITE_MODE -> confirmMode()
                    SetupStep.BAR -> confirmBar()
                    else -> advance()
                }
            }
            assertNull(moved)
        }
    }

    @Test
    fun theStepComesRightAfterTheModeStepAndOpensAllOn() {
        val flow = flow()
        flow.advanceTo(SetupStep.WRITE_MODE)
        runBlocking { flow.confirmMode() }
        assertEquals(SetupStep.BAR, flow.step().current.step)
        assertEquals(3, flow.step().index)
        assertFalse(flow.step().current.met)
        assertEquals(BarChoice.DEFAULT, flow.chosenBar.value)
        assertEquals(12, flow.chosenBar.value.items.size + 1)
    }

    @Test
    fun theStepOpensWithWhatTheSettingsHold() {
        val owners = BarChoice(BarItem.entries.toSet() - BarItem.ALBUM - BarItem.COVER, false)
        val flow = flow(initial = owners)
        assertEquals(owners, flow.chosenBar.value)
    }

    @Test
    fun aTapStoresNothingAndTheFlowKeepsIt() {
        val flow = flow()
        flow.advanceTo(SetupStep.BAR)
        flow.selectBar(BarItem.ALBUM, false)
        flow.selectBar(BarItem.COVER, false)
        flow.selectCoverImprove(false)
        assertFalse(flow.chosenBar.value.isOn(BarItem.ALBUM))
        assertFalse(flow.chosenBar.value.isOn(BarItem.COVER))
        assertFalse(flow.chosenBar.value.improve)
        assertTrue(flow.chosenBar.value.isOn(BarItem.TITLE))
        flow.reread()
        assertFalse(flow.chosenBar.value.isOn(BarItem.ALBUM))
        flow.selectBar(BarItem.ALBUM, true)
        assertTrue(flow.chosenBar.value.isOn(BarItem.ALBUM))
        assertEquals(emptyList<BarChoice>(), stored)
        assertFalse(flow.step().current.met)
        assertFalse(setupStore(context).barChosen)
    }

    @Test
    fun continueStoresTheWholeChoiceOnceAndTheAnswerAndMovesOn() {
        val flow = flow()
        flow.advanceTo(SetupStep.BAR)
        flow.selectBar(BarItem.MOOD, false)
        flow.selectCoverImprove(false)
        assertNull(runBlocking { flow.confirmBar() })
        assertEquals(
            listOf(BarChoice(BarChoice.DEFAULT.items - BarItem.MOOD, improve = false)),
            stored,
        )
        assertTrue(setupStore(context).barChosen)
        assertEquals(SetupStep.MANAGE_MEDIA, flow.step().current.step)
        assertTrue(flow.step().statuses.first { it.step == SetupStep.BAR }.met)
    }

    @Test
    fun continueWithNothingChangedStoresAllOn() {
        val flow = flow()
        flow.advanceTo(SetupStep.BAR)
        runBlocking { flow.confirmBar() }
        assertEquals(listOf(BarChoice.DEFAULT), stored)
    }

    @Test
    fun theChoiceIsStoredOffTheThreadThatConfirms() {
        val flow = flow()
        flow.advanceTo(SetupStep.BAR)
        runBlocking { flow.confirmBar() }
        assertEquals(1, storeThreads.size)
        assertTrue(storeThreads.single() !== Thread.currentThread())
    }

    @Test
    fun theBarStepCannotBeSkipped() {
        val flow = flow()
        flow.advanceTo(SetupStep.BAR)
        assertNull(runBlocking { flow.advance() })
        assertEquals(SetupStep.BAR, flow.step().current.step)
        assertEquals(emptyList<BarChoice>(), stored)
        assertFalse(setupStore(context).barChosen)
    }

    @Test
    fun continueOnAnotherStepStoresNothing() {
        val flow = flow()
        assertNull(runBlocking { flow.confirmBar() })
        assertEquals(SetupStep.READ_MEDIA_AUDIO, flow.step().current.step)
        assertEquals(emptyList<BarChoice>(), stored)
    }

    @Test
    fun aChoiceThatCannotBeStoredKeepsTheStepSaysSoAndIsAnsweredOnlyOnceStored() {
        val flow = flow()
        flow.advanceTo(SetupStep.BAR)
        flow.selectBar(BarItem.BPM, false)
        storeWorks = false
        assertNull(runBlocking { flow.confirmBar() })
        assertEquals(SetupStep.BAR, flow.step().current.step)
        assertTrue(flow.barNotSaved.value)
        assertFalse(setupStore(context).barChosen)
        assertFalse(flow.step().current.met)
        assertNull(runBlocking { flow.advance() })
        assertEquals(SetupStep.BAR, flow.step().current.step)
        assertFalse(setupStore(context).finished)
        storeWorks = true
        assertNull(runBlocking { flow.confirmBar() })
        assertFalse(flow.barNotSaved.value)
        assertTrue(setupStore(context).barChosen)
        assertFalse(stored.last().isOn(BarItem.BPM))
        assertEquals(SetupStep.MANAGE_MEDIA, flow.step().current.step)
    }

    @Test
    fun aNewTapTakesTheNoteOfAFailedStoreAway() {
        val flow = flow()
        flow.advanceTo(SetupStep.BAR)
        storeWorks = false
        runBlocking { flow.confirmBar() }
        assertTrue(flow.barNotSaved.value)
        flow.selectBar(BarItem.YEAR, false)
        assertFalse(flow.barNotSaved.value)
    }

    @Test
    fun aSecondPressWhileTheFirstIsStoringStoresNothingMore() {
        val inStore = CountDownLatch(1)
        val release = CountDownLatch(1)
        val calls = AtomicInteger()
        val store = setupStore(context)
        val flow =
            SetupFlow(
                { facts(store) },
                store,
                StillScan(),
                giveConsent = {},
                storedMode = { mode },
                storeMode = {
                    mode = it
                    true
                },
                storedBar = { BarChoice.DEFAULT },
                storeBar = {
                    calls.incrementAndGet()
                    inStore.countDown()
                    release.await(2, TimeUnit.SECONDS)
                    true
                },
            )
        flow.advanceTo(SetupStep.BAR)
        runBlocking {
            val first = async(Dispatchers.Default) { flow.confirmBar() }
            assertTrue(inStore.await(5, TimeUnit.SECONDS))
            assertNull(flow.confirmBar())
            assertEquals(1, calls.get())
            release.countDown()
            assertNull(first.await())
        }
        assertEquals(1, calls.get())
        assertEquals(SetupStep.MANAGE_MEDIA, flow.step().current.step)
    }

    @Test
    fun anAppClosedBeforeContinueStoresNothingAndAsksAgainAllOn() {
        val first = flow()
        first.advanceTo(SetupStep.BAR)
        first.selectBar(BarItem.TITLE, false)
        val second = flow()
        assertEquals(BarChoice.DEFAULT, second.chosenBar.value)
        assertEquals(emptyList<BarChoice>(), stored)
        assertFalse(setupStore(context).barChosen)
    }

    @Test
    fun withEverythingOffContinueIsAllowedAndStoresIt() {
        val flow = flow()
        flow.advanceTo(SetupStep.BAR)
        BarItem.entries.forEach { flow.selectBar(it, false) }
        assertFalse(flow.chosenBar.value.nothing)
        flow.selectCoverImprove(false)
        assertTrue(flow.chosenBar.value.nothing)
        assertNull(runBlocking { flow.confirmBar() })
        assertEquals(BarChoice(emptySet(), false), stored.single())
        assertTrue(setupStore(context).barChosen)
    }

    @Test
    fun fillOffWithImproveOnIsNotEverythingOff() {
        val flow = flow()
        BarItem.entries.forEach { flow.selectBar(it, false) }
        flow.selectCoverImprove(true)
        assertFalse(flow.chosenBar.value.nothing)
    }

    @Test
    fun theModelStepsFollowTheStoredChoice() {
        val flow = flow()
        flow.advanceTo(SetupStep.BAR)
        flow.selectBar(BarItem.SYNCED_LYRICS, false)
        flow.selectBar(BarItem.SUBGENRE, false)
        flow.selectBar(BarItem.MOOD, false)
        runBlocking { flow.confirmBar() }
        val steps = flow.step().statuses.map { it.step }
        assertFalse(SetupStep.MODELS in steps)
        assertFalse(SetupStep.GENRE_MOOD_MODELS in steps)
        assertEquals(SetupStep.entries - SetupStep.MODELS - SetupStep.GENRE_MOOD_MODELS, steps)
    }

    @Test
    fun writingTheBarStartsNoJobAndNoConsent() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val work = {
            WorkManager.getInstance(context)
                .getWorkInfos(WorkQuery.Builder.fromStates(WorkInfo.State.entries).build())
                .get()
        }
        val before = work().size
        val settings = settingsStore(context)
        val store = setupStore(context)
        val flow =
            SetupFlow(
                { facts(store) },
                store,
                StillScan(),
                giveConsent = { consents++ },
                storedMode = { mode },
                storeMode = {
                    mode = it
                    true
                },
                storedBar = { BarChoice.DEFAULT },
                storeBar = { settings.storeBar(it.items, it.improve) },
            )
        flow.advanceTo(SetupStep.BAR)
        runBlocking { flow.confirmBar() }
        assertEquals(before, work().size)
        assertEquals(0, consents)
        assertFalse(store.finished)
    }

    @Test
    fun theStepsWriteAndTheSettingsReadBackTheSameBar() {
        val settings = settingsStore(context)
        val store = setupStore(context)
        val flow =
            SetupFlow(
                { facts(store) },
                store,
                StillScan(),
                giveConsent = {},
                storedMode = { mode },
                storeMode = {
                    mode = it
                    true
                },
                storedBar = { BarChoice.DEFAULT },
                storeBar = { settings.storeBar(it.items, it.improve) },
            )
        flow.advanceTo(SetupStep.BAR)
        flow.selectBar(BarItem.ALBUM, false)
        flow.selectBar(BarItem.COVER, false)
        flow.selectBar(BarItem.SYNCED_LYRICS, false)
        runBlocking { flow.confirmBar() }
        val read = settingsStore(context)
        assertFalse(read.isOnBar(BarItem.ALBUM))
        assertFalse(read.coverFill)
        assertTrue(read.coverImprove)
        // The cover item is on the bar while either switch is.
        assertTrue(read.isOnBar(BarItem.COVER))
        assertEquals(
            BarChoice.DEFAULT.items - BarItem.ALBUM - BarItem.SYNCED_LYRICS,
            read.barItems.toSet(),
        )
        assertFalse(read.lyricsWanted)
    }

    @Test
    fun anUpdateWithAFinishedSetupNeverSeesTheStepAndKeepsItsBar() {
        // The stored state of release 7: finished, no bar_chosen, the owner's own switches.
        val settings = settingsStore(context)
        settings.setOnBar(BarItem.ALBUM, false)
        settings.setOnBar(BarItem.COVER, false)
        settings.setOnBar(BarItem.MOOD, false)
        val before = settings.barItems
        val store = setupStore(context)
        store.finished = true
        val flow = flow(store, initial = BarChoice(before.toSet(), false))
        assertEquals(SetupState.Done, flow.current.value)
        flow.reread()
        assertEquals(SetupState.Done, flow.current.value)
        assertEquals(emptyList<BarChoice>(), stored)
        assertFalse(store.barChosen)
        val read = settingsStore(context)
        assertEquals(before, read.barItems)
        assertEquals(false, read.coverFill)
        assertEquals(false, read.coverImprove)
        // The list's notices never ask for it.
        assertTrue(missingSteps(flow.statuses()).none { it.step == SetupStep.BAR })
        assertFalse(readSetupFacts(context, { PermissionState(emptyMap(), false) }).barChosen)
    }

    @Test
    fun aSetupUnfinishedAtTheUpdateContinuesAndShowsTheStepWithTheOwnersSwitches() {
        val settings = settingsStore(context)
        settings.setOnBar(BarItem.YEAR, false)
        val owners =
            BarChoice(
                BarItem.entries.filter { it != BarItem.COVER && settings.isOnBar(it) }.toSet() +
                    BarItem.COVER,
                improve = true,
            )
        val flow = flow(initial = owners)
        flow.advanceTo(SetupStep.BAR)
        assertFalse(flow.chosenBar.value.isOn(BarItem.YEAR))
        assertFalse(flow.step().current.met)
    }

    @Test
    fun theChoiceOfTheModeStepIsKeptWhileTheBarIsAnswered() {
        val flow = flow()
        flow.advanceTo(SetupStep.WRITE_MODE)
        flow.selectMode(WriteMode.MANUAL)
        runBlocking { flow.confirmMode() }
        runBlocking { flow.confirmBar() }
        assertEquals(WriteMode.MANUAL, mode)
    }
}
