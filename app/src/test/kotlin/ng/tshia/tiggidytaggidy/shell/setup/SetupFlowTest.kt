package ng.tshia.tiggidytaggidy.shell.setup

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.models.ModelGroup
import ng.tshia.tiggidytaggidy.shell.index.ScanProgress
import ng.tshia.tiggidytaggidy.shell.index.ScanResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private class FakeScan(var result: ScanResult = ScanResult.DONE) : FirstScan {
    override val progress = MutableStateFlow<ScanProgress?>(null)
    var runs = 0
    var onRun: () -> Unit = {}

    override suspend fun run(): ScanResult {
        runs++
        onRun()
        return result
    }
}

@RunWith(RobolectricTestRunner::class)
class SetupFlowTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val missing = Requirement.entries.toMutableSet()
    private var grapheneOs = false
    private var battery = false
    private var modelsReady = false
    private var consented = false
    private var consents = 0
    private var genreMoodReady = false
    private var genreMoodConsented = false
    private var skips = 0
    private val consentedGroups = mutableListOf<ModelGroup>()
    private val scan = FakeScan()

    private fun facts() =
        SetupFacts(
            PermissionState(Requirement.entries.associateWith { it !in missing }, grapheneOs),
            battery,
            modelsReady,
            consented,
            441_314_679L,
            genreMoodReady = genreMoodReady,
            genreMoodConsented = genreMoodConsented,
            genreMoodBytes = 112_922_657L,
        )

    private fun flow(store: SetupStore = setupStore(context)) =
        SetupFlow(::facts, store, scan, skipGenreMood = { skips++ }) { group ->
            consents++
            consentedGroups += group
            if (group == ModelGroup.GENRE_MOOD) genreMoodConsented = true else consented = true
        }

    private fun SetupFlow.step(): SetupState.AtStep = current.value as SetupState.AtStep

    private fun SetupFlow.advanceTo(target: SetupStep) {
        while (step().current.step != target) {
            // The mode step cannot be skipped: Continue is what moves on there.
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
    fun itStartsAtTheFirstStepWithEveryStepsState() {
        val flow = flow()
        val at = flow.step()
        assertEquals(SetupStep.READ_MEDIA_AUDIO, at.current.step)
        assertEquals(0, at.index)
        assertEquals(SetupStep.entries.size, at.statuses.size)
        assertTrue(at.statuses.none { it.met })
        assertFalse(at.grapheneOs)
    }

    @Test
    fun theNetworkStepIsOnlyThereOnGrapheneOsOrWhileItIsOff() {
        missing.remove(Requirement.INTERNET)
        assertEquals(9, flow().step().statuses.size)
        grapheneOs = true
        val onGraphene = flow().step()
        assertEquals(10, onGraphene.statuses.size)
        assertTrue(onGraphene.grapheneOs)
    }

    @Test
    fun skipMovesOnWithoutTheRequirementInTheSpecsOrder() {
        val flow = flow()
        val seen = mutableListOf(flow.step().current.step)
        repeat(SetupStep.entries.size - 1) {
            assertNull(
                runBlocking {
                    when (flow.step().current.step) {
                        SetupStep.WRITE_MODE -> flow.confirmMode()
                        SetupStep.BAR -> flow.confirmBar()
                        else -> flow.advance()
                    }
                },
            )
            seen += flow.step().current.step
        }
        assertEquals(SetupStep.entries, seen)
        assertTrue(flow.step().statuses.none { it.met })
    }

    @Test
    fun everyStepReReadsItsStateWhenTheAppReturns() {
        val flow = flow()
        assertFalse(flow.step().current.met)
        missing.remove(Requirement.READ_MEDIA_AUDIO)
        flow.reread()
        assertTrue(flow.step().current.met)
        assertEquals(SetupStep.READ_MEDIA_AUDIO, flow.step().current.step)
        flow.advanceTo(SetupStep.BATTERY)
        battery = true
        flow.reread()
        assertTrue(flow.step().current.met)
    }

    @Test
    fun theNetworkStepGivesWayOnceItIsGrantedOnStockAndroid() {
        val flow = flow()
        flow.advanceTo(SetupStep.NETWORK)
        missing.remove(Requirement.INTERNET)
        flow.reread()
        assertEquals(SetupStep.BATTERY, flow.step().current.step)
    }

    @Test
    fun afterTwoRefusalsTheStepOpensTheAppsSettingsAndTheCountIsKept() {
        val flow = flow()
        assertEquals(
            Fix.RequestPermission(Requirement.READ_MEDIA_AUDIO.permission),
            flow.step().current.fix,
        )
        flow.dialogReturned()
        assertTrue(flow.step().current.fix is Fix.RequestPermission)
        flow.dialogReturned()
        assertEquals(Fix.AppSettings, flow.step().current.fix)
        // a later start with the same preferences
        assertEquals(Fix.AppSettings, flow().step().current.fix)
        assertEquals(Fix.AppSettings, flow().statuses().first().fix)
    }

    @Test
    fun aDialogThatGrantedIsNoRefusalAndOtherStepsAreNotCounted() {
        val flow = flow()
        missing.remove(Requirement.READ_MEDIA_AUDIO)
        flow.dialogReturned()
        flow.dialogReturned()
        assertTrue(flow.step().current.met)
        assertEquals(0, setupStore(context).refusals(SetupStep.READ_MEDIA_AUDIO))
        flow.advanceTo(SetupStep.MANAGE_MEDIA)
        flow.dialogReturned()
        flow.dialogReturned()
        // the settings page for this permission is not a runtime dialog: nothing to count
        assertEquals(Fix.ManageMediaSettings, flow.step().current.fix)
        assertEquals(0, setupStore(context).refusals(SetupStep.MANAGE_MEDIA))
    }

    @Test
    fun consentIsGivenAndTheModelStepShowsIt() {
        val flow = flow()
        flow.advanceTo(SetupStep.MODELS)
        assertEquals(Fix.DownloadModels(441_314_679L, true, false), flow.step().current.fix)
        flow.consent(ModelGroup.LYRICS)
        assertEquals(1, consents)
        assertEquals(Fix.DownloadModels(441_314_679L, true, true), flow.step().current.fix)
        assertFalse(flow.step().current.met)
    }

    @Test
    fun theGenreMoodModelsAreTheLastStepWithAConsentOfTheirOwn() {
        val flow = flow()
        flow.advanceTo(SetupStep.GENRE_MOOD_MODELS)
        assertEquals(SetupStep.entries.last(), flow.step().current.step)
        assertEquals(
            Fix.DownloadModels(112_922_657L, true, false, group = ModelGroup.GENRE_MOOD),
            flow.step().current.fix,
        )
        flow.consent(ModelGroup.GENRE_MOOD)
        assertEquals(listOf(ModelGroup.GENRE_MOOD), consentedGroups)
        assertFalse(consented)
        assertEquals(
            Fix.DownloadModels(112_922_657L, true, true, group = ModelGroup.GENRE_MOOD),
            flow.step().current.fix,
        )
        assertFalse(flow.step().current.met)
    }

    @Test
    fun theLyricsConsentDoesNotCoverTheGenreMoodStep() {
        val flow = flow()
        flow.advanceTo(SetupStep.MODELS)
        flow.consent(ModelGroup.LYRICS)
        flow.advanceTo(SetupStep.GENRE_MOOD_MODELS)
        assertFalse((flow.step().current.fix as Fix.DownloadModels).consented)
        assertEquals(listOf(ModelGroup.LYRICS), consentedGroups)
    }

    @Test
    fun skippingTheGenreMoodStepIsADecisionAndSkippingAnyOtherStepIsNot() {
        val flow = flow()
        flow.advanceTo(SetupStep.GENRE_MOOD_MODELS)
        assertEquals(0, skips)
        runBlocking { flow.advance() }
        assertEquals(1, skips)
        assertEquals(SetupState.Done, flow.current.value)
    }

    @Test
    fun aFinishedGenreMoodStepIsNoSkip() {
        genreMoodReady = true
        val flow = flow()
        flow.advanceTo(SetupStep.GENRE_MOOD_MODELS)
        assertTrue(flow.step().current.met)
        runBlocking { flow.advance() }
        assertEquals(0, skips)
    }

    @Test
    fun afterTheLastStepTheFirstScanRunsThenTheSetupIsDoneAndKept() {
        val flow = flow()
        flow.advanceTo(SetupStep.GENRE_MOOD_MODELS)
        scan.onRun = { assertEquals(SetupState.Scanning, flow.current.value) }
        assertEquals(ScanResult.DONE, runBlocking { flow.advance() })
        assertEquals(1, scan.runs)
        assertEquals(SetupState.Done, flow.current.value)
        assertTrue(setupStore(context).finished)
        // a later start goes straight to done; advance and reread do nothing
        val later = flow()
        assertEquals(SetupState.Done, later.current.value)
        assertNull(runBlocking { later.advance() })
        later.reread()
        later.dialogReturned()
        assertEquals(1, scan.runs)
        assertEquals(SetupState.Done, later.current.value)
    }

    @Test
    fun theScanProgressIsTheScansOwn() {
        val flow = flow()
        scan.progress.value = ScanProgress(312, 724)
        assertEquals(ScanProgress(312, 724), flow.scanProgress.value)
    }

    @Test
    fun aMissingMediaPermissionStillEndsTheSetupAndIsReportedAndShowsAsANotice() {
        scan.result = ScanResult.PERMISSION_MISSING
        val flow = flow()
        flow.advanceTo(SetupStep.GENRE_MOOD_MODELS)
        assertEquals(ScanResult.PERMISSION_MISSING, runBlocking { flow.advance() })
        assertEquals(SetupState.Done, flow.current.value)
        val notice = missingSteps(flow.statuses()).first()
        assertEquals(SetupStep.READ_MEDIA_AUDIO, notice.step)
    }

    @Test
    fun statusesAreTheListsNoticesToo() {
        missing.clear()
        battery = true
        modelsReady = true
        genreMoodReady = true
        val flow = flow()
        assertEquals(emptyList<StepStatus>(), missingSteps(flow.statuses()))
        battery = false
        assertEquals(listOf(SetupStep.BATTERY), missingSteps(flow.statuses()).map { it.step })
    }
}
