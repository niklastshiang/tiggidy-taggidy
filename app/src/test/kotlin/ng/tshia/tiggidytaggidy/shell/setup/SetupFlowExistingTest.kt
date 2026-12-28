package ng.tshia.tiggidytaggidy.shell.setup

import android.content.Context
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.existingSongsStore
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

private class QuietScan : FirstScan {
    override val progress = MutableStateFlow<ScanProgress?>(null)

    override suspend fun run(): ScanResult = ScanResult.DONE
}

/**
 * The mode step's switch "Also work on existing songs" and the count behind its sentence
 * (SPEC-says-what-it-does, Part A 1 to 6): on by default, a tap stores nothing, Continue stores the
 * value and then the mode, the count is read off the main thread and again on request, and an
 * update with a finished setup never sees the step.
 */
@RunWith(RobolectricTestRunner::class)
class SetupFlowExistingTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val events = mutableListOf<String>()
    private var storedExisting = true
    private var storedMode: WriteMode? = null
    private var modeWorks = true
    private var count: Int? = null
    private var countThrows = false
    private val countThreads = mutableListOf<Thread>()

    private fun facts() =
        SetupFacts(
            PermissionState(Requirement.entries.associateWith { false }, false),
            false,
            false,
            false,
            441_314_679L,
            genreMoodBytes = 112_922_657L,
            modeChosen = storedMode != null,
        )

    private fun flow(store: SetupStore = setupStore(context)) =
        SetupFlow(
            ::facts,
            store,
            QuietScan(),
            giveConsent = {},
            storedMode = { storedMode },
            storeMode = {
                events += "mode:${it.name}"
                if (modeWorks) storedMode = it
                modeWorks
            },
            storedExisting = { storedExisting },
            storeExisting = {
                events += "existing:$it"
                storedExisting = it
            },
            countSongs = {
                countThreads += Thread.currentThread()
                if (countThrows) error("no cursor")
                count
            },
        )

    private fun SetupFlow.step(): SetupState.AtStep = current.value as SetupState.AtStep

    private fun SetupFlow.advanceTo(target: SetupStep) {
        while (step().current.step != target) assertNull(runBlocking { advance() })
    }

    @Test
    fun defaultsStayAutomaticAndOn() {
        val flow = flow()
        assertEquals(WriteMode.AUTOMATIC, flow.chosenMode.value)
        assertTrue(flow.existingOn.value)
        assertNull(flow.songCount.value)
    }

    @Test
    fun theSwitchOpensAsTheStoreHoldsIt() {
        storedExisting = false
        assertFalse(flow().existingOn.value)
    }

    @Test
    fun tapStoresNothing() {
        val flow = flow()
        flow.advanceTo(SetupStep.WRITE_MODE)
        flow.selectExisting(false)
        assertFalse(flow.existingOn.value)
        flow.selectExisting(true)
        flow.selectExisting(false)
        flow.reread()
        assertFalse(flow.existingOn.value)
        assertEquals(emptyList<String>(), events)
        assertTrue(storedExisting)
    }

    @Test
    fun continueStoresBothAndFailedModeKeepsStep() {
        val flow = flow()
        flow.advanceTo(SetupStep.WRITE_MODE)
        flow.selectExisting(false)
        flow.selectMode(WriteMode.MANUAL)
        modeWorks = false
        assertNull(runBlocking { flow.confirmMode() })
        // The value goes first, then the mode; the step stays because the mode was not stored.
        assertEquals(listOf("existing:false", "mode:MANUAL"), events)
        assertEquals(SetupStep.WRITE_MODE, flow.step().current.step)
        assertTrue(flow.modeNotSaved.value)
        modeWorks = true
        assertNull(runBlocking { flow.confirmMode() })
        assertEquals(WriteMode.MANUAL, storedMode)
        assertFalse(storedExisting)
        assertTrue(flow.step().statuses.first { it.step == SetupStep.WRITE_MODE }.met)
        assertTrue(flow.step().current.step != SetupStep.WRITE_MODE)
    }

    @Test
    fun continueWithTheDefaultsStoresTheValueOn() {
        val flow = flow()
        flow.advanceTo(SetupStep.WRITE_MODE)
        runBlocking { flow.confirmMode() }
        assertEquals(listOf("existing:true", "mode:AUTOMATIC"), events)
    }

    @Test
    fun writingTheSwitchStartsNothing() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val work = {
            WorkManager.getInstance(context)
                .getWorkInfos(WorkQuery.Builder.fromStates(WorkInfo.State.entries).build())
                .get()
        }
        val before = work().size
        val settings = settingsStore(context)
        val flow =
            SetupFlow(
                ::facts,
                setupStore(context),
                QuietScan(),
                giveConsent = {},
                storedMode = { null },
                storeMode = { settings.storeWriteMode(it) },
                storedExisting = { settings.workOnExisting },
                storeExisting = { settings.workOnExisting = it },
            )
        flow.advanceTo(SetupStep.WRITE_MODE)
        flow.selectExisting(false)
        runBlocking { flow.confirmMode() }
        assertEquals(before, work().size)
        assertFalse(setupStore(context).finished)
    }

    @Test
    fun settingsAndSetupReadTheSameValue() {
        val settings = settingsStore(context)
        val flow =
            SetupFlow(
                ::facts,
                setupStore(context),
                QuietScan(),
                giveConsent = {},
                storedExisting = { settings.workOnExisting },
                storeExisting = { settings.workOnExisting = it },
            )
        flow.advanceTo(SetupStep.WRITE_MODE)
        flow.selectExisting(false)
        runBlocking { flow.confirmMode() }
        assertFalse(settings.workOnExisting)
        assertFalse(existingSongsStore(context).workOnExisting)
        settings.workOnExisting = true
        assertTrue(existingSongsStore(context).workOnExisting)
    }

    @Test
    fun finishedSetupIsDoneAndValueUntouched() {
        // The stored state of release 7: the setup finished, the owner had switched it off.
        setupStore(context).finished = true
        settingsStore(context).workOnExisting = false
        val flow = flow()
        assertEquals(SetupState.Done, flow.current.value)
        assertEquals(emptyList<String>(), events)
        assertFalse(settingsStore(context).workOnExisting)
    }

    @Test
    fun theCountIsReadOffTheMainThreadAndKept() {
        count = 724
        val flow = flow()
        assertNull(flow.songCount.value)
        runBlocking { flow.readSongCount() }
        assertEquals(724, flow.songCount.value)
        assertEquals(1, countThreads.size)
        assertTrue(countThreads.single() !== Thread.currentThread())
    }

    @Test
    fun noAnswerZeroAndAThrowAreEachKeptAsTheyCame() {
        val flow = flow()
        count = null
        runBlocking { flow.readSongCount() }
        assertNull(flow.songCount.value)
        count = 0
        runBlocking { flow.readSongCount() }
        assertEquals(0, flow.songCount.value)
        count = 99
        runBlocking { flow.readSongCount() }
        assertEquals(99, flow.songCount.value)
        countThrows = true
        runBlocking { flow.readSongCount() }
        assertNull(flow.songCount.value)
    }

    @Test
    fun readingAgainTakesTheNewNumber() {
        val flow = flow()
        count = null
        runBlocking { flow.readSongCount() }
        assertNull(flow.songCount.value)
        // The music permission was granted meanwhile.
        count = 312
        runBlocking { flow.readSongCount() }
        assertEquals(312, flow.songCount.value)
    }
}
