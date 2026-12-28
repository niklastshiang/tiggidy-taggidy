package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import android.content.Intent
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
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckIntervalStore
import ng.tshia.tiggidytaggidy.library.ExistingSongsStore
import ng.tshia.tiggidytaggidy.models.FileState
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.FixTracker
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class SettingsRouteTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = RuntimeEnvironment.getApplication()
    private val prefs = app.getSharedPreferences("route-settings", Context.MODE_PRIVATE)
    private val libraryPrefs = app.getSharedPreferences("route-library", Context.MODE_PRIVATE)
    private val store =
        SettingsStore(
            prefs,
            ExistingSongsStore(libraryPrefs),
            CheckIntervalStore(libraryPrefs),
            setupFinished = { true },
        )
    private var reads = 0
    private var files: Map<String, FileState> =
        mapOf("mms.onnx" to FileState.Ready, "mms_vocab.json" to FileState.Ready)
    private var genreMoodFiles: Map<String, FileState> =
        Manifest.GENRE_MOOD.files.associate { it.name to FileState.Ready }
    private var genreMoodConsented = true
    private var downloads = 0
    private var deletes = 0
    private var genreMoodDownloads = 0
    private var genreMoodDeletes = 0
    private var backs = 0
    private val refusals = mutableListOf<SetupStep>()
    private val asked = mutableListOf<String>()
    private val steps =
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

    private val controller by lazy {
        SettingsController(
            scope = CoroutineScope(Dispatchers.Unconfined),
            io = Dispatchers.Unconfined,
            store = store,
            read = {
                reads++
                SettingsInput(
                    store.snapshot(),
                    store.interval,
                    files,
                    true,
                    Manifest.PINNED,
                    steps,
                    genreMoodFiles = genreMoodFiles,
                    genreMoodConsented = genreMoodConsented,
                )
            },
            actions =
                SettingsActions(
                    { store.interval = it },
                    { downloads++ },
                    { deletes++ },
                    downloadGenreMood = { genreMoodDownloads++ },
                    deleteGenreMood = {
                        genreMoodDeletes++
                        genreMoodFiles =
                            Manifest.GENRE_MOOD.files.associate { it.name to FileState.Missing }
                        genreMoodConsented = false
                    },
                ),
            fixes = FixTracker({ steps }, { refusals += it }),
        )
    }

    @Before
    fun clean() {
        prefs.edit().clear().commit()
        libraryPrefs.edit().clear().commit()
    }

    /** The page shown; null: the tiles. */
    private var place by mutableStateOf<SettingsPlace?>(null)
    private val opened = mutableListOf<SettingsPlace>()

    private fun show(first: SettingsPlace? = null) {
        place = first
        compose.setContent {
            CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides
                    object : ActivityResultRegistryOwner {
                        override val activityResultRegistry = registry
                    },
            ) {
                TiggidyTheme(darkTheme = false) {
                    SettingsRoute(
                        controller,
                        onBack = { backs++ },
                        onTop = true,
                        place = place,
                        onOpen = { opened += it },
                    )
                }
            }
        }
    }

    @Test
    fun theStateIsReadWhenTheScreenComesToTheFront() {
        show()
        compose.waitForIdle()
        compose.onNodeWithText("Your bar").assertExists()
        assertEquals(1, reads)
        compose.onNodeWithText("Your bar").performClick()
        assertEquals(listOf(SettingsPlace.BAR), opened)
    }

    @Test
    @Config(qualifiers = "fr-w412dp-h3200dp-xhdpi")
    fun aMistakeInTheTextsIsReportedOnGitHubWithTheLanguageAndTheVersion() {
        show(SettingsPlace.ABOUT)
        compose.onNodeWithText("Signaler une erreur de traduction").performClick()
        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals(
            "https://github.com/niklastshiang/tiggidy-taggidy/issues/new" +
                "?template=translation.yml&language=fr&version=${BuildConfig.VERSION_NAME}",
            started.dataString,
        )
        assertTrue(File("../.github/ISSUE_TEMPLATE/translation.yml").exists())
    }

    @Test
    fun theModelRowsFollowTheDownloadUntilTheModelsAreReady() {
        files = mapOf("mms.onnx" to FileState.Missing, "mms_vocab.json" to FileState.Missing)
        show(SettingsPlace.LYRICS)
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(100)
        val size = { bytes: Long -> Formatter.formatShortFileSize(app, bytes) }
        val total = Manifest.PINNED.files.filter { it.name.startsWith("mms") }.sumOf { it.size }
        compose
            .onAllNodesWithText("${size(total)} · Waiting for a network without a data limit")
            .assertCountEquals(1)

        files =
            mapOf(
                "mms.onnx" to FileState.Partial(1_000_000L),
                "mms_vocab.json" to FileState.Missing,
            )
        compose.mainClock.advanceTimeBy(1_000)
        compose
            .onNodeWithText("${size(total)} · ${size(1_000_000L)} of ${size(total)} downloaded")
            .assertExists()

        files =
            mapOf("mms.onnx" to FileState.Failed("HTTP 503"), "mms_vocab.json" to FileState.Missing)
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("${size(total)} · Failed: the server is busy").assertExists()

        files =
            mapOf(
                "mms.onnx" to FileState.Ready,
                "mms_vocab.json" to FileState.Ready,
                "htdemucs.onnx" to FileState.Ready,
            )
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("${size(total)} · Ready").assertExists()
        val readsAtTheEnd = reads
        compose.mainClock.advanceTimeBy(5_000)
        assertEquals(readsAtTheEnd, reads)
    }

    @Test
    fun theGenreMoodRowsFollowTheirDownloadAndTheButtonsReachTheirOwnActions() {
        files = Manifest.PINNED.files.associate { it.name to FileState.Ready }
        genreMoodConsented = true
        genreMoodFiles = Manifest.GENRE_MOOD.files.associate { it.name to FileState.Missing }
        show(SettingsPlace.GENRE_MOOD)
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(100)
        val size = { bytes: Long -> Formatter.formatShortFileSize(app, bytes) }
        val maest = Manifest.GENRE_MOOD.files.first { it.name.startsWith("discogs-maest") }
        compose
            .onNodeWithText("${size(maest.size)} · Waiting for a network without a data limit")
            .assertExists()

        genreMoodFiles =
            Manifest.GENRE_MOOD.files.associate {
                it.name to if (it === maest) FileState.Partial(40_000_000L) else FileState.Ready
            }
        compose.mainClock.advanceTimeBy(1_000)
        compose
            .onNodeWithText(
                "${size(maest.size)} · ${size(40_000_000L)} of ${size(maest.size)} downloaded",
            )
            .assertExists()

        genreMoodFiles = Manifest.GENRE_MOOD.files.associate { it.name to FileState.Ready }
        compose.mainClock.advanceTimeBy(1_000)
        val readsAtTheEnd = reads
        compose.mainClock.advanceTimeBy(5_000)
        assertEquals(readsAtTheEnd, reads)

        compose.onNodeWithText("Delete models").performClick()
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Delete").performClick()
        compose.mainClock.advanceTimeBy(100)
        assertEquals(1, genreMoodDeletes)
        assertEquals(0, deletes)
        compose.onAllNodesWithText("Download")[0].performClick()
        compose.mainClock.advanceTimeBy(100)
        compose.onAllNodesWithText("Download")[2].performClick()
        compose.mainClock.advanceTimeBy(100)
        assertEquals(1, genreMoodDownloads)
        assertEquals(0, downloads)
    }

    @Test
    fun aSwitchChangesTheStoreAtOnceAndBackGoesBack() {
        show(SettingsPlace.BAR)
        compose.onNodeWithText("Mood").performClick()
        assertFalse(store.isOnBar(BarItem.MOOD))
        place = SettingsPlace.LOOK
        compose.onNodeWithText("Day").performClick()
        assertEquals(Grouping.DAY, store.grouping)
        place = SettingsPlace.COVER
        compose.onNodeWithText("Huge").performClick()
        assertEquals(CoverQuality.HUGE, store.coverQuality)
        place = SettingsPlace.WORK
        compose.onNodeWithText("Also work on existing songs").performClick()
        assertFalse(store.workOnExisting)
        place = SettingsPlace.LYRICS
        compose.onNodeWithText("Check LRCLIB’s times on the phone").performClick()
        assertTrue(store.checkLyrics)
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
    }

    @Test
    fun aRefusedDialogOfARequirementIsCounted() {
        show(SettingsPlace.SETUP)
        compose.onAllNodesWithText("Fix")[0].performClick()
        assertEquals(listOf("p.music"), asked)
        assertEquals(listOf(SetupStep.READ_MEDIA_AUDIO), refusals)
    }

    @Test
    fun theBatteryFixOpensTheAppsSettingsPage() {
        show(SettingsPlace.SETUP)
        compose.onAllNodesWithText("Fix")[1].performClick()
        assertEquals(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            shadowOf(compose.activity).nextStartedActivity.action,
        )
    }

    @Test
    fun theModelsRowsReachDownloadAndDelete() {
        show(SettingsPlace.LYRICS)
        compose.onNodeWithText("Delete models").performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("Download").performClick()
        assertEquals(1, deletes)
        assertEquals(1, downloads)
    }
}
