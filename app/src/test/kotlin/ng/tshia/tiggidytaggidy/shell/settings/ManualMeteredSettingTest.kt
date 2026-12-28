package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.library.CheckIntervalStore
import ng.tshia.tiggidytaggidy.library.ExistingSongsStore
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.shell.setup.FixTracker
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
import org.robolectric.annotation.Config

/**
 * The switch "Work on songs now may use mobile data" (SPEC-status F6, owner, 2026-12-18): off until
 * the owner turns it on, kept in the preferences, shown in the work section, and turned by the
 * owner's tap only (the app's own work never writes it and turning it starts no run).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class ManualMeteredSettingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = RuntimeEnvironment.getApplication()
    private val prefs = app.getSharedPreferences("metered-settings", Context.MODE_PRIVATE)
    private val libraryPrefs = app.getSharedPreferences("metered-library", Context.MODE_PRIVATE)
    private val store =
        SettingsStore(
            prefs,
            ExistingSongsStore(libraryPrefs),
            CheckIntervalStore(libraryPrefs),
            setupFinished = { true },
        )
    private var runsRequested = 0

    private val controller by lazy {
        SettingsController(
            scope = CoroutineScope(Dispatchers.Unconfined),
            io = Dispatchers.Unconfined,
            store = store,
            read = {
                SettingsInput(
                    store.snapshot(),
                    store.interval,
                    emptyMap(),
                    true,
                    Manifest.PINNED,
                    emptyList(),
                )
            },
            actions =
                SettingsActions({ store.interval = it }, {}, {}, requestRun = { runsRequested++ }),
            fixes = FixTracker({ emptyList() }, {}),
        )
    }

    @Before
    fun clean() {
        prefs.edit().clear().commit()
        libraryPrefs.edit().clear().commit()
    }

    @Test
    fun theSwitchIsOffUntilTheOwnerTurnsItOnAndIsKept() {
        assertFalse(store.manualMetered)
        assertFalse(store.snapshot().manualMetered)
        store.manualMetered = true
        assertTrue(store.manualMetered)
        assertTrue(store.snapshot().manualMetered)
        // A new store on the same preferences reads it again.
        val again =
            SettingsStore(
                prefs,
                ExistingSongsStore(libraryPrefs),
                CheckIntervalStore(libraryPrefs),
                setupFinished = { true },
            )
        assertTrue(again.manualMetered)
        store.manualMetered = false
        assertFalse(again.manualMetered)
    }

    @Test
    fun theStateCarriesTheSwitch() {
        fun state(on: Boolean) =
            buildSettingsState(
                SettingsInput(
                    SettingsSnapshot(manualMetered = on),
                    store.interval,
                    emptyMap(),
                    true,
                    Manifest.PINNED,
                    emptyList(),
                ),
            )
        assertFalse(state(false).manualMetered)
        assertTrue(state(true).manualMetered)
    }

    @Test
    fun theControllerStoresTheSwitchAndStartsNoRun() {
        controller.reload()
        assertFalse(controller.state.value!!.manualMetered)
        controller.setManualMetered(true)
        assertTrue(store.manualMetered)
        assertTrue(controller.state.value!!.manualMetered)
        controller.setManualMetered(false)
        assertFalse(controller.state.value!!.manualMetered)
        assertEquals(0, runsRequested)
    }

    @Test
    fun theRowIsInTheWorkSectionAndATapTurnsTheSwitch() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SettingsRoute(controller, onBack = {}, onTop = true, place = SettingsPlace.WORK)
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("“Work on songs now” may use mobile data").performScrollTo()
        compose
            .onNodeWithText("Off: Lookups wait for a network without a data limit.")
            .assertExists()
        compose.onNodeWithText("“Work on songs now” may use mobile data").performClick()
        compose.waitForIdle()
        assertTrue(store.manualMetered)
        compose
            .onNodeWithText("On: The lookups of that run may use a network with a data limit.")
            .assertExists()
        assertEquals(0, runsRequested)
    }
}
