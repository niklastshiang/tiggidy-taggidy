package ng.tshia.tiggidytaggidy.shell.setup

import android.content.Context
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.index.ScanProgress
import ng.tshia.tiggidytaggidy.shell.index.ScanResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The setup's first question and what a restored backup answers (SPEC-backup 18). */
@RunWith(RobolectricTestRunner::class)
class SetupFlowBackupTest {
    private val store =
        SetupStore(
            RuntimeEnvironment.getApplication()
                .getSharedPreferences("setup-${UUID.randomUUID()}", Context.MODE_PRIVATE),
        )
    private var mode: WriteMode? = null
    private var existing = true
    private var bar = BarChoice.DEFAULT

    private val scan =
        object : FirstScan {
            override val progress = MutableStateFlow<ScanProgress?>(null)

            override suspend fun run() = ScanResult.DONE
        }

    private fun flow(asks: Boolean = true) =
        SetupFlow(
            {
                SetupFacts(
                    PermissionState(Requirement.entries.associateWith { false }, false),
                    batteryExempt = false,
                    modelsReady = false,
                    modelsConsented = false,
                    modelBytes = 1,
                    modeChosen = mode != null,
                    bar = bar.items,
                    barChosen = store.barChosen,
                )
            },
            store,
            scan,
            storedMode = { mode },
            storeMode = {
                mode = it
                true
            },
            storedExisting = { existing },
            storedBar = { bar },
            io = Dispatchers.Unconfined,
            asksForBackup = asks,
            giveConsent = {},
        )

    private val SetupFlow.step
        get() = (current.value as SetupState.AtStep).current.step

    /** The steps that are shown from here to the end, each left with its own button. */
    private fun SetupFlow.walk(): List<SetupStep> = buildList {
        while (current.value is SetupState.AtStep) {
            add(step)
            runBlocking {
                when (step) {
                    SetupStep.WRITE_MODE -> confirmMode()
                    SetupStep.BAR -> confirmBar()
                    else -> advance()
                }
            }
        }
    }

    @Test
    fun theFirstQuestionIsAskedOnceAndWithoutABackupEveryStepFollows() {
        val flow = flow()
        assertEquals(SetupState.Welcome, flow.current.value)
        // Coming back to the app, or a press that belongs to a step, does not answer it.
        flow.reread()
        flow.dialogReturned()
        runBlocking { flow.advance() }
        assertEquals(SetupState.Welcome, flow.current.value)
        assertFalse(store.backupAsked)
        flow.beginWithout()
        assertEquals(SetupStep.READ_MEDIA_AUDIO, flow.step)
        // A process that dies in the middle of the setup does not ask again.
        val later = flow()
        assertEquals(SetupStep.READ_MEDIA_AUDIO, later.step)
        val steps = later.walk()
        assertTrue(SetupStep.WRITE_MODE in steps && SetupStep.BAR in steps)
        assertEquals(SetupState.Done, later.current.value)
    }

    @Test
    fun aRestoredBackupLeavesOutTheQuestionsItHasAnswered() {
        val flow = flow()
        mode = WriteMode.AUTOMATIC
        existing = false
        bar = BarChoice(setOf(BarItem.TITLE), false)
        flow.beginRestored()
        assertEquals(WriteMode.AUTOMATIC, flow.chosenMode.value)
        assertEquals(bar, flow.chosenBar.value)
        assertFalse(flow.existingOn.value)
        val expected =
            listOf(
                SetupStep.READ_MEDIA_AUDIO,
                SetupStep.ACCESS_MEDIA_LOCATION,
                SetupStep.MANAGE_MEDIA,
                SetupStep.POST_NOTIFICATIONS,
                SetupStep.NETWORK,
                SetupStep.BATTERY,
            )
        assertEquals(expected, flow.walk())
        assertTrue(store.finished)
    }

    @Test
    fun aModeStoredWithoutABackupIsStillShown() {
        // The process died after the mode step: the owner sees his answer again on the way.
        mode = WriteMode.AUTOMATIC
        val flow = flow()
        flow.beginWithout()
        assertTrue(SetupStep.WRITE_MODE in flow.walk())
    }

    @Test
    fun aBackupWithoutAModeStillAsksForIt() {
        val flow = flow()
        flow.beginRestored()
        val steps = flow.walk()
        assertTrue(SetupStep.WRITE_MODE in steps)
        assertFalse(SetupStep.BAR in steps)
    }

    @Test
    fun afterTheQuestionNothingAnswersItAgain() {
        val flow = flow()
        flow.beginWithout()
        runBlocking { flow.advance() }
        flow.beginRestored()
        flow.beginWithout()
        assertEquals(SetupStep.ACCESS_MEDIA_LOCATION, flow.step)
        assertFalse(store.restored)
        assertFalse(store.barChosen)
    }

    @Test
    fun aFinishedSetupNeverAsks() {
        store.finished = true
        assertEquals(SetupState.Done, flow().current.value)
        assertFalse(store.backupAsked)
    }

    @Test
    fun aFlowThatDoesNotAskBeginsWithTheSteps() =
        assertEquals(SetupStep.READ_MEDIA_AUDIO, flow(asks = false).step)
}
