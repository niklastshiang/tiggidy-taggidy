package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ng.tshia.tiggidytaggidy.shell.Destination
import ng.tshia.tiggidytaggidy.shell.Navigator
import ng.tshia.tiggidytaggidy.shell.TiggidyShell
import ng.tshia.tiggidytaggidy.shell.clickTopLeft
import ng.tshia.tiggidytaggidy.shell.parts.FlightPhase
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A tile growing into the head of its page and back (SPEC-lively-look 1, 2). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class TileFlightTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val flight = TileFlight()
    private val navigator = Navigator(listOf(Destination.List, Destination.Settings))
    private val page = Destination.SettingsPage(SettingsPlace.COVER)

    private fun show() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                TiggidyShell(
                    navigator,
                    setup = {},
                    list = {},
                    song = { _, _ -> },
                    settings = { onTop ->
                        SettingsTiles(
                            everySetting(),
                            onOpen = { navigator.open(Destination.SettingsPage(it)) },
                            details = doing(),
                            onTop = onTop,
                        )
                    },
                    settingsPage = { shown, onTop ->
                        SettingsPage(
                            shown.place,
                            everySetting(),
                            PageActions(),
                            onBack = {},
                            details = doing(),
                            onTop = onTop,
                        )
                    },
                    tiles = flight,
                )
            }
        }
        compose.waitForIdle()
    }

    private fun removeAnimations() =
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )

    private fun frames(n: Int) = repeat(n) { compose.mainClock.advanceTimeByFrame() }

    private fun tile(name: String): Rect =
        compose.onNodeWithText(name).fetchSemanticsNode().boundsInRoot

    private fun tapAndFly(name: String = "Cover") {
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(name).performClick()
        var waited = 0
        while (flight.frame(0f) == null && waited++ < 10) frames(1)
    }

    private fun rest() {
        var waited = 0
        while (flight.phase == FlightPhase.OPENING && waited++ < 300) frames(1)
    }

    private fun back() = compose.runOnUiThread {
        compose.activity.onBackPressedDispatcher.onBackPressed()
    }

    private fun assertNear(expected: Rect, actual: Rect, by: Float = 3f) {
        val off =
            listOf(
                expected.left - actual.left,
                expected.top - actual.top,
                expected.right - actual.right,
                expected.bottom - actual.bottom,
            )
        assertTrue("expected $expected, was $actual", off.all { it in -by..by })
    }

    @Test
    fun aTapSendsTheTileToTheHeadOfItsPage() {
        show()
        val from = tile("Cover")
        tapAndFly()
        val first = flight.frame(0f)
        assertNotNull(first)
        assertNear(from, first!!.tile.rect)
        // 28 dp corners at 2 px a dp.
        assertEquals(56f, first.tile.top)
        assertTrue("its picture lies on it", from.inflate(1f).contains(first.picture.center))
        assertTrue(flight.hides(SettingsPlace.COVER))
        assertFalse(flight.hides(SettingsPlace.LYRICS))
        var last: TileFrame = first
        while (flight.phase == FlightPhase.OPENING) {
            flight.frame(0f)?.let { last = it }
            frames(1)
        }
        val head = compose.onNodeWithTag(PAGE_PICTURE_TAG).fetchSemanticsNode().boundsInRoot
        assertNear(head, last.tile.rect)
        assertEquals(64f, last.tile.top, 1f)
        assertTrue("its picture grew", last.picture.width > first.picture.width)
        assertNull(flight.frame(0f))
        assertEquals(1f, flight.screenAlpha)
    }

    @Test
    fun aBackSendsTheHeadBackIntoItsTile() {
        show()
        val home = tile("Cover")
        tapAndFly()
        rest()
        back()
        frames(2)
        assertEquals(FlightPhase.RETURNING, flight.phase)
        var end: Rect? = null
        var waited = 0
        while (flight.phase == FlightPhase.RETURNING && waited++ < 100) {
            end = flight.frame(1f)!!.tile.rect
            frames(1)
        }
        assertNear(home, end!!, by = 12f)
        assertEquals(FlightPhase.IDLE, flight.phase)
        assertFalse(flight.hides(SettingsPlace.COVER))
        assertEquals(Destination.Settings, navigator.current)
    }

    @Test
    fun everyTileFindsTheHeadOfItsPage() {
        show()
        for (place in SettingsPlace.entries - SettingsPlace.LEAVE_OUT) {
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            val name = context.getString(place.title)
            compose.onNodeWithText(name).performScrollTo()
            compose.mainClock.autoAdvance = false
            compose.onNodeWithText(name).clickTopLeft()
            var waited = 0
            while (flight.frame(0f) == null && waited++ < 10) frames(1)
            assertNotNull(place.name, flight.frame(0f))
            rest()
            back()
            compose.mainClock.advanceTimeBy(2_000)
            assertEquals(place.name, Destination.Settings, navigator.current)
        }
    }

    @Test
    fun aPageThatIsOpenedWithoutATapStartsNothing() {
        show()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { navigator.open(page) }
        frames(3)
        assertEquals(FlightPhase.IDLE, flight.phase)
        assertEquals(1f, flight.arrival)
        back()
        frames(3)
        assertNull(flight.frame(0f))
    }

    @Test
    fun withAnimationsRemovedThePageIsSimplyThere() {
        removeAnimations()
        show()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Cover").performClick()
        frames(2)
        assertEquals(FlightPhase.IDLE, flight.phase)
        assertEquals(1f, flight.screenAlpha)
        compose.onNodeWithTag(PAGE_PICTURE_TAG).assertExists()
    }

    @Test
    fun aBackOnTheWayInEndsTheWayInAtOnce() {
        show()
        tapAndFly()
        frames(3)
        back()
        frames(1)
        assertFalse(flight.opening)
        assertEquals(1f, flight.screenAlpha)
        compose.mainClock.advanceTimeBy(3_000)
        assertEquals(FlightPhase.IDLE, flight.phase)
        assertEquals(Destination.Settings, navigator.current)
    }

    @Test
    fun theRowsRiseOneAfterTheOtherAndAllArrive() {
        assertEquals(0f, risen(0f, 0))
        assertTrue(risen(0.3f, 0) > risen(0.3f, 3))
        for (row in listOf(0, 3, 7, 40)) assertEquals(1f, risen(1f, row), 0.001f)
    }
}
