package ng.tshia.tiggidytaggidy.shell.setup

import android.app.Application
import android.content.Context
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.models.ModelGroup
import ng.tshia.tiggidytaggidy.shell.index.ScanProgress
import ng.tshia.tiggidytaggidy.shell.index.ScanResult
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

private class GatedScan : FirstScan {
    val gate = CompletableDeferred<Unit>()
    override val progress = MutableStateFlow<ScanProgress?>(null)
    var started = false

    override suspend fun run(): ScanResult {
        started = true
        progress.value = ScanProgress(312, 724)
        gate.await()
        progress.value = null
        return ScanResult.DONE
    }
}

@RunWith(RobolectricTestRunner::class)
class SetupRouteTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val prefs = app.getSharedPreferences("route-test", Context.MODE_PRIVATE)
    private val granted = mutableSetOf<Requirement>()
    private var batteryExempt = false
    private var consents = 0
    private val groups = mutableListOf<ModelGroup>()
    private var consented = false
    private var modelsReady = false
    private var onDisk = 0L
    private var failure: String? = null
    private val scan = GatedScan()
    private val asked = mutableListOf<String>()
    private var done = 0
    private var storedMode: WriteMode? = null
    private var barChosen = false
    private var asksForBackup = false
    private val stores = mutableListOf<WriteMode>()
    private val bars = mutableListOf<BarChoice>()

    /** Answers every runtime dialog with "refused". */
    private val registry =
        object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) {
                asked += input as String
                dispatchResult(requestCode, false)
            }
        }

    private val flow by lazy {
        SetupFlow(
            facts = {
                SetupFacts(
                    PermissionState(Requirement.entries.associateWith { it in granted }, false),
                    batteryExempt,
                    modelsReady = modelsReady,
                    modelsConsented = consented,
                    modelBytes = 441_000_000L,
                    modelBytesOnDisk = onDisk,
                    modelFailure = failure,
                    modeChosen = storedMode != null,
                    barChosen = barChosen,
                )
            },
            store = SetupStore(prefs),
            scan = scan,
            io = kotlinx.coroutines.Dispatchers.Unconfined,
            storedMode = { storedMode },
            storeMode = {
                stores += it
                storedMode = it
                true
            },
            storeBar = {
                bars += it
                barChosen = true
                true
            },
            asksForBackup = asksForBackup,
            giveConsent = { group ->
                consents++
                groups += group
                if (group == ModelGroup.LYRICS) consented = true
            },
        )
    }

    @Before fun clean() = prefs.edit().clear().commit().let {}

    private fun show() {
        compose.setContent {
            CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides
                    object : ActivityResultRegistryOwner {
                        override val activityResultRegistry = registry
                    },
            ) {
                TiggidyTheme(darkTheme = false) {
                    SetupRoute(
                        flow,
                        CoroutineScope(Dispatchers.Unconfined),
                        onDone = { done++ },
                        onTop = true,
                    )
                }
            }
        }
    }

    @Test
    fun skipMovesOnThroughTheSteps() {
        show()
        compose.onNodeWithText("Your songs, centre stage").assertExists()
        compose.onNodeWithText("Skip").performClick()
        compose.onNodeWithText("Allow writing, part 1").assertExists()
    }

    @Test
    fun aRefusedDialogIsCountedAndTheSecondOneTurnsTheButtonIntoTheSettingsPage() {
        show()
        compose.onNodeWithText("Allow music access").performClick()
        assertEquals(listOf("android.permission.READ_MEDIA_AUDIO"), asked)
        assertEquals(1, SetupStore(prefs).refusals(SetupStep.READ_MEDIA_AUDIO))
        compose.onNodeWithText("Allow music access").performClick()
        assertEquals(2, SetupStore(prefs).refusals(SetupStep.READ_MEDIA_AUDIO))
        compose.onNodeWithText("Open the app’s settings").performClick()
        val page = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, page.action)
        assertEquals("package:${app.packageName}", page.dataString)
        assertEquals(2, asked.size)
    }

    @Test
    fun theMediaManagementStepOpensItsSystemPage() {
        show()
        pass(4)
        compose.onNodeWithText("Open the setting").performClick()
        assertEquals(
            Settings.ACTION_REQUEST_MANAGE_MEDIA,
            shadowOf(compose.activity).nextStartedActivity.action,
        )
    }

    @Test
    fun theModelsStepRecordsTheConsent() {
        show()
        pass(8)
        compose.onNodeWithText("Get the lyrics models").assertExists()
        compose.onNodeWithText("Download").performClick()
        assertEquals(1, consents)
    }

    @Test
    fun theGenreMoodStepIsTheLastAndRecordsItsOwnConsent() {
        show()
        pass(9)
        compose.onNodeWithText("Get the genre and mood models").assertExists()
        compose.onNodeWithText("Step 10 of 10").assertExists()
        compose.onNodeWithText("Download").performClick()
        assertEquals(listOf(ModelGroup.GENRE_MOOD), groups)
        assertFalse(consented)
    }

    @Test
    fun theModelDownloadIsFollowedEverySecondFromTheConsentToTheEnd() {
        show()
        pass(8)
        compose.onNodeWithText("Download").performClick()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Waiting for a network without a data limit").assertExists()

        // Nothing arrived yet: still waiting for Wi-Fi.
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Waiting for a network without a data limit").assertExists()

        onDisk = 120_000_000L
        compose.mainClock.advanceTimeBy(1_000)
        val size = { bytes: Long -> Formatter.formatShortFileSize(app, bytes) }
        compose
            .onNodeWithText("Downloading: ${size(120_000_000L)} of ${size(441_000_000L)}")
            .assertExists()

        onDisk = 300_000_000L
        compose.mainClock.advanceTimeBy(1_000)
        compose
            .onNodeWithText("Downloading: ${size(300_000_000L)} of ${size(441_000_000L)}")
            .assertExists()

        failure = "HTTP 503"
        compose.mainClock.advanceTimeBy(1_000)
        compose
            .onNodeWithText(
                "Failed: the server is busy. The app tries again by itself. You do not have to do anything.",
            )
            .assertExists()

        failure = null
        modelsReady = true
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Downloaded").assertExists()
        compose.onNodeWithText("Continue").assertExists()
    }

    @Test
    fun theReReadStopsWhenTheModelsAreReady() {
        var reads = 0
        consented = true
        val counting =
            SetupFlow(
                facts = {
                    reads++
                    SetupFacts(
                        PermissionState(Requirement.entries.associateWith { true }, false),
                        true,
                        modelsReady = modelsReady,
                        modelsConsented = true,
                        modelBytes = 441_000_000L,
                        barChosen = true,
                    )
                },
                store = SetupStore(prefs).also { it.finished = false },
                scan = scan,
                io = Dispatchers.Unconfined,
                giveConsent = {},
            )
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SetupRoute(counting, CoroutineScope(Dispatchers.Unconfined), {}, onTop = true)
            }
        }
        repeat(7) { compose.onNodeWithText("Continue").performClick() }
        compose.onNodeWithText("Get the lyrics models").assertExists()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(3_000)
        val whileRunning = reads
        modelsReady = true
        compose.mainClock.advanceTimeBy(1_000)
        val atTheEnd = reads
        compose.mainClock.advanceTimeBy(5_000)
        assertTrue(whileRunning >= 3)
        assertEquals(atTheEnd, reads)
    }

    @Test
    fun comingBackToTheAppReadsTheStateAgain() {
        show()
        compose.onNodeWithText("Allow music access").assertExists()
        granted += Requirement.READ_MEDIA_AUDIO
        compose.runOnUiThread {
            compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        }
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.onNodeWithText("Allowed").assertExists()
        compose.onNodeWithText("Continue").assertExists()
    }

    @Test
    fun afterTheLastStepTheScanShowsItsProgressAndThenTheSetupIsDone() {
        show()
        pass(SetupStep.entries.size)
        assertTrue(scan.started)
        compose.onNodeWithText("312").assertExists()
        compose.onNodeWithText("of 724").assertExists()
        assertEquals(0, done)
        scan.gate.complete(Unit)
        compose.waitForIdle()
        assertEquals(1, done)
    }

    @Test
    fun aFinishedSetupIsDoneAtOnce() {
        SetupStore(prefs).finished = true
        show()
        compose.waitForIdle()
        assertEquals(1, done)
    }

    @Test
    fun theModeStepStoresTheTappedChoiceOnlyWhenContinueIsPressedAndOffersNoSkip() {
        show()
        pass(2)
        compose.onNodeWithText("Should the app just do it, or ask first?").assertExists()
        compose.onAllNodesWithText("Skip").assertCountEquals(0)
        compose.onNodeWithText("Ask first").performScrollTo().performClick()
        compose.onAllNodes(androidx.compose.ui.test.isSelectable()).assertCountEquals(2)
        compose
            .onNode(
                androidx.compose.ui.test.isSelectable() and
                    androidx.compose.ui.test.hasText("Ask first"),
            )
            .assertIsSelected()
        assertEquals(emptyList<WriteMode>(), stores)
        compose.onNodeWithText("Continue").performClick()
        assertEquals(listOf(WriteMode.MANUAL), stores)
        compose.onNodeWithText("What does a song need to get on your stage?").assertExists()
    }

    @Test
    fun theBarStepStoresTheChoiceOnlyWhenContinueIsPressedAndOffersNoSkip() {
        show()
        pass(3)
        compose.onNodeWithText("What does a song need to get on your stage?").assertExists()
        compose.onAllNodesWithText("Skip").assertCountEquals(0)
        assertEquals(emptyList<BarChoice>(), bars)
        compose.onNodeWithText("Continue").performClick()
        assertEquals(listOf(BarChoice.DEFAULT), bars)
        compose.onNodeWithText("Allow writing, part 2").assertExists()
    }

    /**
     * Moves on [steps] steps: Skip, and Continue on the mode step and the bar step, which cannot be
     * skipped.
     */
    private fun pass(steps: Int) {
        repeat(steps) {
            val atQuestion =
                listOf(
                        "Should the app just do it, or ask first?",
                        "What does a song need to get on your stage?",
                    )
                    .any {
                        compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()
                    }
            compose.onNodeWithText(if (atQuestion) "Continue" else "Skip").performClick()
        }
    }

    @Test
    fun withoutAWayToOpenABackupTheQuestionIsNotAsked() {
        asksForBackup = true
        show()
        compose.onNodeWithText("Your songs, centre stage").assertExists()
        assertEquals(true, SetupStore(prefs).backupAsked)
    }
}
