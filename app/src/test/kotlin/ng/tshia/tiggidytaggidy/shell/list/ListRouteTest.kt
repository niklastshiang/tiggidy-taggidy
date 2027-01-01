package ng.tshia.tiggidytaggidy.shell.list

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.flow.MutableStateFlow
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.pipeline.AligningNow
import ng.tshia.tiggidytaggidy.shell.PLACES_BAR_TAG
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.clickTopLeft
import ng.tshia.tiggidytaggidy.shell.index.ScanResult
import ng.tshia.tiggidytaggidy.shell.settings.FoldStore
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class ListRouteTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = RuntimeEnvironment.getApplication()
    private val prefs = app.getSharedPreferences("route-list", Context.MODE_PRIVATE)
    private val aligning = MutableStateFlow<AligningNow?>(null)
    private var scans = 0
    private var cancels = 0
    private var syncs = 0
    private var consents = 0
    private var genreMoodOpen = false
    private var genreMoodAccepts = 0
    private var genreMoodDeclines = 0
    private val refusals = mutableListOf<SetupStep>()
    private val asked = mutableListOf<String>()
    private val opened = mutableListOf<Uri>()
    private var settings = 0
    private var reads = 0
    private var steps =
        listOf(
            StepStatus(SetupStep.READ_MEDIA_AUDIO, false, Fix.RequestPermission("p.music")),
            StepStatus(SetupStep.BATTERY, false, Fix.AppSettings),
            StepStatus(SetupStep.MODELS, false, Fix.DownloadModels(441_000_000L, true, false)),
        )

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

    /** Keeps what it is given until [open]: a phone whose cores are busy. */
    private class Busy : CoroutineDispatcher() {
        private val kept = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            kept += block
        }

        fun open() {
            while (true) (kept.removeFirstOrNull() ?: return).run()
        }
    }

    private var io: CoroutineDispatcher = Dispatchers.Unconfined

    private val controller by lazy {
        ListController(
            scope = CoroutineScope(Dispatchers.Unconfined),
            io = io,
            sources =
                ListSources(
                    songs = {
                        reads++
                        listOf(TestRows.complete(1), TestRows.bare(2))
                    },
                    queued = { emptySet() },
                    settings = { SettingsSnapshot() },
                    steps = { steps },
                    genreMoodOpen = { genreMoodOpen },
                    unseen = { unseen },
                ),
            builder = ListStateBuilder({ _, _ -> Memory.New }),
            fold = FoldStore(prefs),
            aligning = aligning,
            scan = {
                scans++
                ScanResult.DONE
            },
            cancelAlignment = { cancels++ },
            synchroniseNow = { syncs++ },
            recordRefusal = { refusals += it },
            markSeen = { unseen = unseen - it },
            acceptGenreMood = {
                genreMoodAccepts++
                genreMoodOpen = false
            },
            declineGenreMood = {
                genreMoodDeclines++
                genreMoodOpen = false
            },
        )
    }

    @Before fun clean() = prefs.edit().clear().commit().let {}

    private var onTop by mutableStateOf(true)
    private var unseen = emptySet<Uri>()

    private fun show() {
        compose.setContent {
            CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides
                    object : ActivityResultRegistryOwner {
                        override val activityResultRegistry = registry
                    },
            ) {
                TiggidyTheme(darkTheme = false) {
                    ListRoute(
                        controller,
                        { null },
                        consent = { consents++ },
                        onOpenSong = { opened += it },
                        onOpenSettings = { settings++ },
                        onTop = onTop,
                    )
                }
            }
        }
    }

    @Test
    fun theListIsDrawnAndTheIndexIsScannedWhenItComesToTheFront() {
        show()
        compose.waitForIdle()
        compose.onNodeWithText("Your songs").assertExists()
        compose.onNodeWithText("Title 1").assertExists()
        assertEquals(1, scans)
    }

    private val records =
        SemanticsMatcher.expectValue(
            SemanticsProperties.ProgressBarRangeInfo,
            ProgressBarRangeInfo.Indeterminate,
        )

    @Test
    fun untilTheFirstBuildTheTitleAndTheBarAreThereAndSoonTheRecord() {
        val busy = Busy()
        io = busy
        compose.mainClock.autoAdvance = false
        show()
        compose.mainClock.advanceTimeBy(100)
        assertNull(controller.state.value)
        compose.onNodeWithText("Your songs").assertIsDisplayed()
        compose.onAllNodes(records).assertCountEquals(0)
        val title = compose.onNodeWithText("Your songs").getBoundsInRoot()
        val bar = compose.onNodeWithTag(PLACES_BAR_TAG).getBoundsInRoot()
        // Its question needs the list: until then the button is only a picture.
        compose.onAllNodesWithContentDescription("Start now").assertCountEquals(0)
        compose.mainClock.advanceTimeBy(400)
        compose.onNode(records).assertIsDisplayed()
        compose.onNodeWithContentDescription("Settings").performClick()
        assertEquals(1, settings)

        compose.runOnUiThread { busy.open() }
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Title 1").assertExists()
        compose.onAllNodes(records).assertCountEquals(0)
        compose.onNodeWithContentDescription("Start now").assertExists()
        // Nothing jumps when the songs come.
        assertEquals(title.left, compose.onNodeWithText("Your songs").getBoundsInRoot().left)
        assertEquals(title.top, compose.onNodeWithText("Your songs").getBoundsInRoot().top)
        assertEquals(bar, compose.onNodeWithTag(PLACES_BAR_TAG).getBoundsInRoot())
    }

    @Test
    fun untilTheFirstBuildTheSuggestionsAreTheirOwnPlaceAndBackLeadsToTheSongs() {
        io = Busy()
        compose.mainClock.autoAdvance = false
        controller.lookThrough()
        show()
        compose.mainClock.advanceTimeBy(100)
        compose.onAllNodesWithText("Your songs").assertCountEquals(0)
        compose.onAllNodesWithText("Suggestions").onFirst().assertIsDisplayed()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Your songs").assertIsDisplayed()
    }

    @Test
    fun theGenreMoodNoticeReachesTheControllerAndGoesOnceAnswered() {
        genreMoodOpen = true
        show()
        compose.waitForIdle()
        compose.onNodeWithText("Genre and mood").assertExists()
        compose.onNodeWithText("Not now").performClick()
        assertEquals(1, genreMoodDeclines)
        assertEquals(0, genreMoodAccepts)
        compose.onAllNodesWithText("Genre and mood").assertCountEquals(0)
        genreMoodOpen = true
        controller.reload()
        compose.waitForIdle()
        compose.onAllNodesWithText("Download")[0].performClick()
        assertEquals(1, genreMoodAccepts)
        assertEquals(0, consents)
        compose.onAllNodesWithText("Genre and mood").assertCountEquals(0)
    }

    @Test
    fun aListKeptBelowAnotherScreenScansOnlyOnceItIsOnTopAgain() {
        onTop = false
        show()
        compose.waitForIdle()
        assertEquals(0, scans)
        compose.runOnIdle { onTop = true }
        compose.waitForIdle()
        assertEquals(1, scans)
    }

    @Test
    fun newSongsAreSeenOnlyWhereTheSongsAreInFront() {
        val songs = { controller.state.value!!.arrived.size }
        unseen = setOf(TestRows.uri(2))
        controller.lookThrough()
        show()
        compose.waitForIdle()
        assertEquals(1, unseen.size)
        // To the log, as the shell goes: the list is the songs again, but below another screen.
        compose.runOnIdle {
            controller.showSongs()
            onTop = false
        }
        compose.waitForIdle()
        assertEquals(1, unseen.size)
        assertEquals(1, songs())
        compose.runOnIdle { onTop = true }
        compose.waitForIdle()
        assertEquals(0, unseen.size)
        assertEquals(1, songs())
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertEquals(0, songs())
        // Back to the front: seen is seen. (The rule cannot end on a stopped activity either.)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        assertEquals(0, songs())
    }

    @Test
    fun theButtonsOfTheScreenReachTheCallbacksAndTheController() {
        show()
        compose.onNodeWithText("Title 1").clickTopLeft()
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithContentDescription("Only songs with gaps").performClick()
        assertEquals(listOf(TestRows.uri(1)), opened)
        assertEquals(1, settings)
        assertEquals(true, controller.state.value!!.onlyMissing)
    }

    @Test
    fun theProgressCardCancelsTheService() {
        show()
        aligning.value = AligningNow("Teardrop", 1, 3, 1, 3)
        compose.waitForIdle()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(1, cancels)
    }

    @Test
    fun aPullLooksForNewSongsAndStartsTheRunAtTheCharger() {
        val charging =
            Intent(Intent.ACTION_BATTERY_CHANGED)
                .putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_AC)
                .putExtra(BatteryManager.EXTRA_LEVEL, 80)
                .putExtra(BatteryManager.EXTRA_SCALE, 100)
        // sendStickyBroadcast is deprecated, and warnings are errors; Robolectric still supports
        // it.
        Context::class
            .java
            .getMethod("sendStickyBroadcast", Intent::class.java)
            .invoke(app, charging)
        show()
        compose.waitForIdle()
        compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() }
        compose.waitForIdle()
        assertEquals(2, scans)
        assertEquals(1, syncs)
        compose.onAllNodesWithText("Start").assertCountEquals(0)
    }

    @Test
    fun theSyncButtonAsksFirstAndStartTheRun() {
        show()
        compose.onNodeWithContentDescription("Start now").performClick()
        assertEquals(0, syncs)
        compose.onNodeWithText("Start").performClick()
        compose.waitForIdle()
        assertEquals(1, syncs)
    }

    @Test
    fun aRefusedDialogOfANoticeIsCounted() {
        steps = steps.take(1)
        show()
        compose.onNodeWithText("Music access needed").assertExists()
        compose.onNodeWithText("Fix").performClick()
        assertEquals(listOf("p.music"), asked)
        assertEquals(listOf(SetupStep.READ_MEDIA_AUDIO), refusals)
    }

    @Test
    fun theModelsNoticeRecordsTheConsent() {
        show()
        compose.onNodeWithText("Download").performClick()
        assertEquals(1, consents)
    }

    @Test
    fun theModelsNoticeFollowsTheDownloadWhileItRuns() {
        steps =
            listOf(
                StepStatus(SetupStep.MODELS, false, Fix.DownloadModels(441_000_000L, true, true)),
            )
        show()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Waiting for a network without a data limit").assertExists()

        steps =
            listOf(
                StepStatus(
                    SetupStep.MODELS,
                    false,
                    Fix.DownloadModels(441_000_000L, true, true, onDisk = 120_000_000L),
                ),
            )
        compose.mainClock.advanceTimeBy(1_000)
        val size = { bytes: Long -> Formatter.formatShortFileSize(app, bytes) }
        compose
            .onNodeWithText("Downloading: ${size(120_000_000L)} of ${size(441_000_000L)}")
            .assertExists()

        steps =
            listOf(
                StepStatus(
                    SetupStep.MODELS,
                    false,
                    Fix.DownloadModels(441_000_000L, true, true, failure = "HTTP 503"),
                ),
            )
        compose.mainClock.advanceTimeBy(1_000)
        compose
            .onNodeWithText(
                "Failed: the server is busy. The app tries again by itself. You do not have to do anything.",
            )
            .assertExists()
        compose.onAllNodesWithText("HTTP 503", substring = true).assertCountEquals(0)

        steps = emptyList()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onAllNodesWithText("Failed:", substring = true).assertCountEquals(0)
    }

    @Test
    fun aListBelowAnotherScreenDoesNotFollowTheDownload() {
        steps =
            listOf(
                StepStatus(SetupStep.MODELS, false, Fix.DownloadModels(441_000_000L, true, true)),
            )
        onTop = false
        show()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(100)
        steps =
            listOf(
                StepStatus(
                    SetupStep.MODELS,
                    false,
                    Fix.DownloadModels(441_000_000L, true, true, failure = "HTTP 503"),
                ),
            )
        compose.mainClock.advanceTimeBy(3_000)
        compose.onNodeWithText("Waiting for a network without a data limit").assertExists()
    }

    @Test
    fun theAppSettingsNoticeOpensTheSettingsPage() {
        steps = listOf(StepStatus(SetupStep.BATTERY, false, Fix.AppSettings))
        show()
        compose.onNodeWithText("Fix").performClick()
        assertEquals(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            shadowOf(compose.activity).nextStartedActivity.action,
        )
    }

    @Test
    fun theSearchReadsNothingAgainAndItsTextOutlivesTheScreen() {
        show()
        compose.onNodeWithContentDescription("Search").performClick()
        compose.waitForIdle()
        val before = reads
        compose.onNodeWithContentDescription("Title, artist or album").performTextInput("title")
        compose.onNodeWithText("1 song").assertExists()
        compose.onNodeWithText("Title 1").assertExists()
        assertEquals(before, reads)
        assertEquals("title", controller.search.typed)
    }
}
