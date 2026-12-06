package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The view's colours after a swipe move to the new scheme, and the view keeps its state. */
@RunWith(RobolectricTestRunner::class)
class CoverThemeMotionTest {
    @get:Rule val compose = createComposeRule()

    private var hue by mutableStateOf<Int?>(200)
    private var background = Color.Unspecified
    private val remembered = mutableSetOf<Any>()
    private var app = Color.Unspecified

    private fun show() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                app = MaterialTheme.colorScheme.background
                CoverTheme(hue, animate = true) {
                    background = MaterialTheme.colorScheme.background
                    // State inside the view: it must outlive a change to and from no hue.
                    remembered += remember { Any() }
                }
            }
        }
    }

    @Test
    fun theColoursMoveToTheNewSchemeAndNotAtOnce() {
        show()
        compose.waitForIdle()
        assertEquals(schemeFor(200.0, dark = false).background, background)
        compose.mainClock.autoAdvance = false
        hue = 20
        Snapshot.sendApplyNotifications()
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        assertNotEquals(schemeFor(20.0, dark = false).background, background)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(schemeFor(20.0, dark = false).background, background)
    }

    @Test
    fun withoutAHueTheAppsColoursComeBackAndTheViewKeepsItsState() {
        show()
        compose.waitForIdle()
        hue = null
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        assertEquals(app, background)
        hue = 200
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        assertEquals(1, remembered.size)
    }
}
