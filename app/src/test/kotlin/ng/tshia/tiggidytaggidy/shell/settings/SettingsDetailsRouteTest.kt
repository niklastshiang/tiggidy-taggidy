package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.CheckIntervalStore
import ng.tshia.tiggidytaggidy.library.ExistingSongsStore
import ng.tshia.tiggidytaggidy.library.JournalCounts
import ng.tshia.tiggidytaggidy.library.RunProgressNow
import ng.tshia.tiggidytaggidy.models.FileState
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.shell.setup.FixTracker
import ng.tshia.tiggidytaggidy.shell.status.LookupsNow
import ng.tshia.tiggidytaggidy.shell.status.NetworkKind
import ng.tshia.tiggidytaggidy.shell.status.StatusDetailsController
import ng.tshia.tiggidytaggidy.shell.status.StatusDetailsReader
import ng.tshia.tiggidytaggidy.shell.status.StatusDetailsSources
import ng.tshia.tiggidytaggidy.shell.status.StatusSources
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The settings' section "What the app is doing" is wired (SPEC-status 14): read when the screen
 * comes to the front and every second while it is on top, and not at all while it is not, shown
 * only with a state holder, and reading it never changes a setting.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class SettingsDetailsRouteTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = RuntimeEnvironment.getApplication()
    private val prefs = app.getSharedPreferences("details-settings", Context.MODE_PRIVATE)
    private val libraryPrefs = app.getSharedPreferences("details-library", Context.MODE_PRIVATE)
    private val store =
        SettingsStore(
            prefs,
            ExistingSongsStore(libraryPrefs),
            CheckIntervalStore(libraryPrefs),
            setupFinished = { true },
        )
    private var detailReads = 0
    private var counts = 0

    private val controller by lazy {
        SettingsController(
            scope = CoroutineScope(Dispatchers.Unconfined),
            io = Dispatchers.Unconfined,
            store = store,
            read = {
                SettingsInput(
                    store.snapshot(),
                    store.interval,
                    mapOf("mms.onnx" to FileState.Ready, "mms_vocab.json" to FileState.Ready),
                    true,
                    Manifest.PINNED,
                    emptyList(),
                )
            },
            actions = SettingsActions({ store.interval = it }, {}, {}),
            fixes = FixTracker({ emptyList() }, {}),
        )
    }

    private val details by lazy {
        StatusDetailsController(
            CoroutineScope(Dispatchers.Unconfined),
            Dispatchers.Unconfined,
            StatusDetailsReader(
                StatusDetailsSources(
                    StatusSources(
                        runLock = { false },
                        progress = { RunProgressNow(null, 0, null) },
                        pluggedIn = { true },
                        lookups = { LookupsNow.ALLOWED },
                        workLeft = {
                            counts++
                            0
                        },
                        jobs = { emptyList() },
                        lastLooked = { null },
                        batteryPercent = {
                            detailReads++
                            77
                        },
                    ),
                    network = { NetworkKind.UNMETERED },
                    unrestricted = { true },
                    networkPermission = { true },
                    interval = { CheckInterval.HOUR_1 },
                    serviceAtWork = { false },
                    journal = { emptyList() },
                    songsLeft = {
                        counts++
                        JournalCounts()
                    },
                    doors = { emptyList() },
                ),
            ),
        )
    }

    @Before
    fun clean() {
        prefs.edit().clear().commit()
        libraryPrefs.edit().clear().commit()
    }

    private fun show(
        onTop: Boolean = true,
        withDetails: Boolean = true,
        place: SettingsPlace? = SettingsPlace.RUNNING,
    ) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SettingsRoute(
                    controller,
                    onBack = {},
                    onTop = onTop,
                    details = if (withDetails) details else null,
                    place = place,
                )
            }
        }
    }

    @Test
    fun theSectionIsReadWhenTheScreenComesToTheFrontAndShown() {
        show()
        compose.waitForIdle()
        assertEquals(1, detailReads)
        compose.onNodeWithText("What the app is doing").assertExists()
        compose.onNodeWithText("77 %").assertExists()
    }

    @Test
    fun theSectionIsReadAgainEverySecondWhileOnTop() {
        show()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(100)
        val first = detailReads
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(first + 1, detailReads)
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(first + 2, detailReads)
    }

    @Test
    fun aScreenThatIsNotOnTopReadsNothing() {
        show(onTop = false)
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(3_000)
        assertEquals(0, detailReads)
    }

    @Test
    fun withoutAStateHolderThereIsNoSection() {
        show(withDetails = false)
        compose.waitForIdle()
        compose.onNodeWithText("What is running").assertExists()
        assertEquals(0, compose.onAllNodesWithTextCount("What the app is doing"))
        assertEquals(0, detailReads)
    }

    @Test
    fun theTilesReadItTooForTheirLine() {
        show(place = null)
        compose.waitForIdle()
        assertEquals(1, detailReads)
        compose.onNodeWithText("The studio is quiet").assertExists()
    }

    @Test
    fun theTilesNeverCountTheSongsLeft() {
        show(place = null)
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(3_100)
        assertTrue("read $detailReads times", detailReads >= 3)
        assertEquals(0, counts)
    }

    @Test
    fun thePageCountsTheSongsLeft() {
        show()
        compose.waitForIdle()
        assertEquals(2, counts)
    }

    @Test
    fun anotherPageReadsNothingOfIt() {
        show(place = SettingsPlace.WORK)
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(3_000)
        assertEquals(0, detailReads)
    }

    @Test
    fun readingTheSectionChangesNoSetting() {
        show()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(3_000)
        assertEquals(CheckInterval.MIN_15, store.interval)
        assertEquals(emptyMap<String, Any?>(), prefs.all)
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(
        text: String,
    ) = onAllNodesWithText(text).fetchSemanticsNodes().size
}
