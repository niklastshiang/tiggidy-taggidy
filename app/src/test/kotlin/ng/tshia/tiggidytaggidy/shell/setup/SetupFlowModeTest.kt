package ng.tshia.tiggidytaggidy.shell.setup

import android.content.Context
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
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

private class IdleScan : FirstScan {
    override val progress = MutableStateFlow<ScanProgress?>(null)

    override suspend fun run(): ScanResult = ScanResult.DONE
}

/**
 * The setup's step "Shall I just do it, or ask first?" (SPEC-suggestions 18, app-shell-76): its
 * place, what is preselected, that a tap stores nothing and only Continue does, that it cannot be
 * skipped, and what a turn of the screen or a closed app leaves.
 */
@RunWith(RobolectricTestRunner::class)
class SetupFlowModeTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private var stored: WriteMode? = null
    private val storeCalls = mutableListOf<WriteMode>()
    private var storeWorks = true
    private val storeThreads = mutableListOf<Thread>()

    private fun facts() =
        SetupFacts(
            PermissionState(Requirement.entries.associateWith { false }, false),
            false,
            false,
            false,
            441_314_679L,
            genreMoodBytes = 112_922_657L,
            modeChosen = stored != null,
        )

    private fun flow(store: SetupStore = setupStore(context)) =
        SetupFlow(
            ::facts,
            store,
            IdleScan(),
            giveConsent = {},
            storedMode = { stored },
            storeMode = {
                storeCalls += it
                storeThreads += Thread.currentThread()
                if (storeWorks) stored = it
                storeWorks
            },
        )

    private fun SetupFlow.step(): SetupState.AtStep = current.value as SetupState.AtStep

    private fun SetupFlow.advanceTo(target: SetupStep) {
        while (step().current.step != target) assertNull(runBlocking { advance() })
    }

    @Test
    fun theModeStepIsThirdAfterTheMediaLocationAndBeforeTheMediaManagement() {
        val flow = flow()
        assertEquals(
            listOf(SetupStep.ACCESS_MEDIA_LOCATION, SetupStep.WRITE_MODE, SetupStep.MANAGE_MEDIA),
            flow.step().statuses.map { it.step }.subList(1, 4),
        )
        flow.advanceTo(SetupStep.WRITE_MODE)
        assertEquals(2, flow.step().index)
        assertEquals(Fix.ChooseMode, flow.step().current.fix)
        assertFalse(flow.step().current.met)
    }

    @Test
    fun theAutomaticModeIsPreselectedAndATapStoresNothing() {
        val flow = flow()
        flow.advanceTo(SetupStep.WRITE_MODE)
        assertEquals(WriteMode.AUTOMATIC, flow.chosenMode.value)
        flow.selectMode(WriteMode.MANUAL)
        assertEquals(WriteMode.MANUAL, flow.chosenMode.value)
        flow.selectMode(WriteMode.AUTOMATIC)
        flow.selectMode(WriteMode.MANUAL)
        assertEquals(emptyList<WriteMode>(), storeCalls)
        assertNull(stored)
        assertFalse(flow.step().current.met)
    }

    @Test
    fun continueStoresTheChoiceOnceAndMovesOnToTheMediaManagement() {
        val flow = flow()
        flow.advanceTo(SetupStep.WRITE_MODE)
        flow.selectMode(WriteMode.MANUAL)
        assertNull(runBlocking { flow.confirmMode() })
        assertEquals(listOf(WriteMode.MANUAL), storeCalls)
        assertEquals(SetupStep.MANAGE_MEDIA, flow.step().current.step)
        assertTrue(flow.step().statuses.first { it.step == SetupStep.WRITE_MODE }.met)
    }

    @Test
    fun continueWithThePreselectionStoresTheAutomaticMode() {
        val flow = flow()
        flow.advanceTo(SetupStep.WRITE_MODE)
        assertNull(runBlocking { flow.confirmMode() })
        assertEquals(listOf(WriteMode.AUTOMATIC), storeCalls)
        assertEquals(SetupStep.MANAGE_MEDIA, flow.step().current.step)
    }

    @Test
    fun theModeStepCannotBeSkippedAndSkippingStoresNothing() {
        val flow = flow()
        flow.advanceTo(SetupStep.WRITE_MODE)
        assertNull(runBlocking { flow.advance() })
        assertEquals(SetupStep.WRITE_MODE, flow.step().current.step)
        assertEquals(emptyList<WriteMode>(), storeCalls)
    }

    @Test
    fun continueOnAnotherStepStoresNothingAndStaysThere() {
        val flow = flow()
        assertNull(runBlocking { flow.confirmMode() })
        assertEquals(SetupStep.READ_MEDIA_AUDIO, flow.step().current.step)
        assertEquals(emptyList<WriteMode>(), storeCalls)
    }

    @Test
    fun aTurnOfTheScreenKeepsTheTapBecauseTheFlowHoldsIt() {
        val flow = flow()
        flow.advanceTo(SetupStep.WRITE_MODE)
        flow.selectMode(WriteMode.MANUAL)
        flow.reread()
        assertEquals(WriteMode.MANUAL, flow.chosenMode.value)
        runBlocking { flow.advance() }
        assertEquals(WriteMode.MANUAL, flow.chosenMode.value)
    }

    @Test
    fun anAppClosedBeforeContinueStoresNothingAndAsksAgainWithTheAutomaticModePreselected() {
        val first = flow()
        first.advanceTo(SetupStep.WRITE_MODE)
        first.selectMode(WriteMode.MANUAL)
        val second = flow()
        second.advanceTo(SetupStep.WRITE_MODE)
        assertEquals(WriteMode.AUTOMATIC, second.chosenMode.value)
        assertFalse(second.step().current.met)
        assertEquals(emptyList<WriteMode>(), storeCalls)
    }

    @Test
    fun anAppClosedAfterContinueShowsTheStoredChoiceWhenTheStepIsReached() {
        val first = flow()
        first.advanceTo(SetupStep.WRITE_MODE)
        first.selectMode(WriteMode.MANUAL)
        runBlocking { first.confirmMode() }
        val second = flow()
        assertEquals(WriteMode.MANUAL, second.chosenMode.value)
        second.advanceTo(SetupStep.WRITE_MODE)
        assertTrue(second.step().current.met)
        assertEquals(WriteMode.MANUAL, second.chosenMode.value)
    }

    @Test
    fun theListsNoticesNeverNameTheModeStep() {
        val flow = flow()
        assertTrue(flow.statuses().any { it.step == SetupStep.WRITE_MODE && !it.met })
        assertTrue(missingSteps(flow.statuses()).none { it.step == SetupStep.WRITE_MODE })
    }

    @Test
    fun noWriteIsPossibleBeforeTheChoiceIsStoredAndTheChoiceIsWhatTheGateReadsAfterIt() {
        // The real stores: the setup is not finished, nothing is chosen.
        val setup = setupStore(context)
        val settings = settingsStore(context)
        val flow =
            SetupFlow(
                { facts().copy(modeChosen = settings.writeModeChosen) },
                setup,
                IdleScan(),
                giveConsent = {},
                storedMode = { if (settings.writeModeChosen) settings.writeMode else null },
                storeMode = { settings.storeWriteMode(it) },
            )
        assertFalse(setup.finished)
        assertEquals(WriteMode.MANUAL, settings.writeMode)
        flow.advanceTo(SetupStep.WRITE_MODE)
        flow.selectMode(WriteMode.AUTOMATIC)
        assertEquals(WriteMode.MANUAL, settings.writeMode)
        runBlocking { flow.confirmMode() }
        assertEquals(WriteMode.AUTOMATIC, settings.writeMode)
        assertTrue(settings.writeModeChosen)
    }

    @Test
    fun theFactsSayTheModeIsChosenOnlyOnceTheSettingsStoreHoldsIt() {
        assertFalse(readSetupFacts(context, { facts().permissions }, { false }).modeChosen)
        settingsStore(context).writeMode = WriteMode.MANUAL
        assertTrue(readSetupFacts(context, { facts().permissions }, { false }).modeChosen)
    }

    @Test
    fun aChoiceThatCannotBeStoredKeepsTheStepSaysSoAndMovesOnOnlyOnceItIsStored() {
        val flow = flow()
        flow.advanceTo(SetupStep.WRITE_MODE)
        flow.selectMode(WriteMode.MANUAL)
        storeWorks = false
        assertNull(runBlocking { flow.confirmMode() })
        assertEquals(SetupStep.WRITE_MODE, flow.step().current.step)
        assertTrue(flow.modeNotSaved.value)
        assertNull(stored)
        assertFalse(flow.step().current.met)
        // The skip does not pass it either, and the setup is not finished.
        assertNull(runBlocking { flow.advance() })
        assertEquals(SetupStep.WRITE_MODE, flow.step().current.step)
        assertFalse(setupStore(context).finished)
        // The next try stores it, the note goes, and the choice that was tapped is the one stored.
        storeWorks = true
        assertNull(runBlocking { flow.confirmMode() })
        assertFalse(flow.modeNotSaved.value)
        assertEquals(WriteMode.MANUAL, stored)
        assertEquals(SetupStep.MANAGE_MEDIA, flow.step().current.step)
    }

    @Test
    fun aNewTapTakesTheNoteOfAFailedStoreAway() {
        val flow = flow()
        flow.advanceTo(SetupStep.WRITE_MODE)
        storeWorks = false
        runBlocking { flow.confirmMode() }
        assertTrue(flow.modeNotSaved.value)
        flow.selectMode(WriteMode.MANUAL)
        assertFalse(flow.modeNotSaved.value)
    }

    @Test
    fun theChoiceIsStoredOffTheThreadThatConfirms() {
        val flow = flow()
        flow.advanceTo(SetupStep.WRITE_MODE)
        val caller = Thread.currentThread()
        runBlocking { flow.confirmMode() }
        assertEquals(1, storeThreads.size)
        assertTrue(storeThreads.single() !== caller)
    }

    @Test
    fun aSecondPressWhileTheFirstIsStoringStoresNothingAndTheFirstStillMovesOn() {
        val inStore = CountDownLatch(1)
        val release = CountDownLatch(1)
        val calls = AtomicInteger()
        val flow =
            SetupFlow(
                ::facts,
                setupStore(context),
                IdleScan(),
                giveConsent = {},
                storedMode = { stored },
                storeMode = {
                    calls.incrementAndGet()
                    inStore.countDown()
                    release.await(2, TimeUnit.SECONDS)
                    stored = it
                    true
                },
            )
        flow.advanceTo(SetupStep.WRITE_MODE)
        runBlocking {
            val first = async(Dispatchers.Default) { flow.confirmMode() }
            assertTrue(inStore.await(5, TimeUnit.SECONDS))
            assertNull(flow.confirmMode())
            assertEquals(1, calls.get())
            assertEquals(SetupStep.WRITE_MODE, flow.step().current.step)
            release.countDown()
            assertNull(first.await())
        }
        assertEquals(1, calls.get())
        assertEquals(SetupStep.MANAGE_MEDIA, flow.step().current.step)
    }
}
