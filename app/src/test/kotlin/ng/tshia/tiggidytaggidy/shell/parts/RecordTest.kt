package ng.tshia.tiggidytaggidy.shell.parts

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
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
import org.robolectric.annotation.GraphicsMode

/** The record the app waits with (SPEC-record 1 to 4 and 8), read off its pixels. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h300dp-xxhdpi")
class RecordTest {
    @get:Rule val compose = createComposeRule()

    @Before
    fun theClockIsTheTests() {
        // Endless animations run only then.
        compose.mainClock.autoAdvance = false
    }

    private fun show(size: Dp) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                Box(Modifier.background(GROUND)) { TiggidyLoading(null, size = size, color = INK) }
            }
        }
        compose.mainClock.advanceTimeBy(FRAMES_14)
    }

    private fun look(size: Dp) = compose.onNode(isWaiting).record(size.value * 3, INK)

    /** How far the record turned from [before] to [after], -90 to 90 degrees. */
    private fun turned(before: Float, after: Float): Float = (after - before + 270) % 180 - 90

    @Test
    fun itIsADiscWithGroovesALabelAndAHoleThatShowWhatIsBehind() {
        show(48.dp)
        val look = look(48.dp)
        look.assertRecord(RecordLook.LARGE)
        assertTrue("the ground shows", RecordLook.same(look.inTheHole, GROUND.toArgb()))
        assertEquals("the ring around the label is open", 0f, look.drawn(6.75f), 0.02f)
        assertEquals("the label is whole", 1f, look.drawn(3.8f), 0.02f)
        assertEquals("nothing outside the disc", 0f, look.drawn(23.5f), 0.02f)
    }

    @Test
    fun aSmallOneHasOneBroadGrooveAndOneLargeHole() {
        show(18.dp)
        val look = look(18.dp)
        look.assertRecord(RecordLook.SMALL)
        assertEquals("the hole is as wide as a label", 0f, look.drawn(3f), 0.02f)
        assertEquals("no fine line around it", 1f, look.drawn(8f), 0.05f)
    }

    @Test
    fun itTurnsClockwiseOnceIn1800Milliseconds() {
        show(48.dp)
        val start = look(48.dp).groove(RecordLook.LARGE)
        compose.mainClock.advanceTimeBy(FRAMES_14)
        val eighth = look(48.dp).groove(RecordLook.LARGE)
        assertEquals(360 * FRAMES_14 / 1_800f, turned(start, eighth), 4f)
        compose.mainClock.advanceTimeBy(1_792 - FRAMES_14)
        assertEquals(0f, turned(start, look(48.dp).groove(RecordLook.LARGE)), 4f)
    }

    @Test
    fun withAnimationsRemovedItIsTheSameRecordStandingStill() {
        val context: Context = RuntimeEnvironment.getApplication()
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        show(48.dp)
        val look = look(48.dp)
        look.assertRecord(RecordLook.LARGE)
        compose.mainClock.advanceTimeBy(FRAMES_14)
        val moved = turned(look.groove(RecordLook.LARGE), look(48.dp).groove(RecordLook.LARGE))
        assertTrue("moved by $moved", abs(moved) < 0.5f)
    }

    private companion object {
        val INK = Color(0xFF5B4AB8)
        val GROUND = Color(0xFFFFDFA0)

        /** 14 frames of the test's clock, about an eighth of a round. */
        const val FRAMES_14 = 14 * 16L
    }
}
