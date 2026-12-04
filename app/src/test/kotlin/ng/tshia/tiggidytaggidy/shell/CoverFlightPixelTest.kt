package ng.tshia.tiggidytaggidy.shell

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import kotlin.math.roundToInt
import ng.tshia.tiggidytaggidy.shell.parts.CoverFlight
import ng.tshia.tiggidytaggidy.shell.parts.FlightPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What is drawn while a cover is on its way (SPEC-expressive-look, 21), read off the pixels. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class CoverFlightPixelTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val flight = CoverFlight()
    private val navigator = Navigator(listOf(Destination.List))

    private fun pixel(at: Offset): Color =
        compose.onRoot().captureToImage().toPixelMap()[at.x.roundToInt(), at.y.roundToInt()]

    private fun tapAndFly(title: String) {
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText(title).clickTopLeft()
        var waited = 0
        while (flight.frame(0f) == null && waited++ < 10) compose.mainClock.advanceTimeByFrame()
        repeat(4) { compose.mainClock.advanceTimeByFrame() }
    }

    @Test
    fun theCoverOnItsWayIsDrawnOverBothScreens() {
        compose.setContent { FlightShell(navigator, flight, picture(BLUE), picture(RED)) }
        tapAndFly("Blinding Lights")
        assertEquals(FlightPhase.OPENING, flight.phase)
        // The view has its cover decoded: that one is on its way, not the row's small one.
        assertEquals(Color.Blue, pixel(flight.frame(0f)!!.rect.center))
    }

    @Test
    fun aSongWithoutACoverSendsThePlaceholder() {
        compose.setContent { FlightShell(navigator, flight, cover = null, thumbnail = null) }
        compose.waitForIdle()
        val background = pixel(Offset(2f, 2f))
        tapAndFly("Tilidin")
        val rect = flight.frame(0f)!!.rect
        // The tile, and in its middle the cookie: neither is the screen's background.
        val tile = pixel(Offset(rect.left + rect.width * 0.5f, rect.top + rect.height * 0.1f))
        val cookie = pixel(Offset(rect.left + rect.width * 0.5f, rect.top + rect.height * 0.3f))
        assertNotEquals(background, tile)
        assertNotEquals(background, cookie)
        assertNotEquals(tile, cookie)
    }

    @Test
    fun theSongViewShowsTheRowsCoverUntilItsOwnIsDecoded() {
        compose.setContent {
            FlightShell(navigator, flight, cover = null, thumbnail = picture(RED))
        }
        tapAndFly("Blinding Lights")
        compose.mainClock.advanceTimeBy(3_000)
        assertEquals(FlightPhase.REST, flight.phase)
        val cover = compose.onNodeWithTag("cover").fetchSemanticsNode().boundsInRoot
        assertEquals(Color.Red, pixel(cover.center))
    }

    private companion object {
        const val RED = 0xFFFF0000.toInt()
        const val BLUE = 0xFF0000FF.toInt()
    }
}
