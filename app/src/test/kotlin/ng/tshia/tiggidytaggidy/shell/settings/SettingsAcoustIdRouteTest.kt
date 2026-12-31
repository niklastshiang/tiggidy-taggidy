package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.identify.AcoustIdLinker
import ng.tshia.tiggidytaggidy.identify.KeyState
import ng.tshia.tiggidytaggidy.identify.LinkResult
import ng.tshia.tiggidytaggidy.identify.LinkStatusResult
import ng.tshia.tiggidytaggidy.identify.acoustIdKeys
import ng.tshia.tiggidytaggidy.library.CheckIntervalStore
import ng.tshia.tiggidytaggidy.library.ExistingSongsStore
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.shell.setup.FixTracker
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The section "AcoustID" in the real route: the browser and the waiting (app-shell-38). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class SettingsAcoustIdRouteTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = RuntimeEnvironment.getApplication()
    private val prefs = app.getSharedPreferences("route-acoustid", Context.MODE_PRIVATE)
    private val store =
        SettingsStore(
            prefs,
            ExistingSongsStore(prefs),
            CheckIntervalStore(prefs),
            setupFinished = { true },
        )
    private val keys = acoustIdKeys(app)
    private var approved = false
    private var asked = 0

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
                    false,
                    Manifest.PINNED,
                    emptyList(),
                    acoustId = keys.standing,
                )
            },
            actions =
                SettingsActions(
                    changeInterval = {},
                    download = {},
                    deleteModels = {},
                    linker =
                        AcoustIdLinker(
                            keys,
                            requestLink = {
                                LinkResult.Link(
                                    "pending-Q2f",
                                    "https://acoustid.org/l/abc",
                                    "abc",
                                    "",
                                )
                            },
                            linkStatus = {
                                asked++
                                LinkStatusResult.State(
                                    if (approved) KeyState.APPROVED else KeyState.PENDING,
                                )
                            },
                            newChance = { 3 },
                        ),
                    device = "Pixel 6",
                ),
            fixes = FixTracker({ emptyList() }, {}),
        )
    }

    private fun show() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SettingsRoute(
                    controller,
                    onBack = {},
                    onTop = true,
                    place = SettingsPlace.ACOUSTID,
                )
            }
        }
    }

    @Test
    fun connectOpensTheLinkInTheBrowser() {
        show()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Connect AcoustID").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(100)
        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals("https://acoustid.org/l/abc", started.dataString)
    }

    @Test
    fun whileWaitingTheRouteAsksEveryFewSecondsUntilTheKeyIsApproved() {
        keys.waiting("pending-Q2f", "https://acoustid.org/l/abc")
        show()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(100)
        // Once on coming to the front.
        assertEquals(1, asked)
        compose.mainClock.advanceTimeBy(3_000)
        assertEquals(2, asked)
        approved = true
        compose.mainClock.advanceTimeBy(3_000)
        assertEquals(3, asked)
        compose.onNodeWithText("Key ending in …Q2f").performScrollTo()
        compose
            .onNodeWithText("3 songs not found so far get a new chance", substring = true)
            .assertExists()
        compose.mainClock.advanceTimeBy(9_000)
        assertEquals(3, asked)
    }

    @Test
    fun aPhoneWithoutABrowserStaysOnThePageAndWaits() {
        shadowOf(app).checkActivities(true)
        show()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Connect AcoustID").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Open the link again").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(100)
        assertNull(shadowOf(compose.activity).nextStartedActivity)
        compose.onNodeWithText("Open the link again").assertExists()
    }
}
