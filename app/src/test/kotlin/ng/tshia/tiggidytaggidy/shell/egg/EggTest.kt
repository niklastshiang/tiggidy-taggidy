package ng.tshia.tiggidytaggidy.shell.egg

import android.content.Context
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import ng.tshia.tiggidytaggidy.shell.Destination
import ng.tshia.tiggidytaggidy.shell.Navigator
import ng.tshia.tiggidytaggidy.shell.TiggidyShell
import ng.tshia.tiggidytaggidy.shell.list.ListScreen
import ng.tshia.tiggidytaggidy.shell.list.SYNC_GROUND_TAG
import ng.tshia.tiggidytaggidy.shell.list.mainState
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/** The Easter egg (SPEC-lively-look 12 to 18), really drawn. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-mdpi")
class EggTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val egg = Egg()
    private var runs = 0
    private val spot = "Work on songs now"

    private fun show() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                TiggidyShell(
                    Navigator(listOf(Destination.List)),
                    setup = {},
                    list = { onTop ->
                        ListScreen(
                            mainState().copy(progress = null),
                            { null },
                            onOpenSong = {},
                            onOpenSettings = {},
                            onToggleFilter = {},
                            onToggleExisting = {},
                            onFix = {},
                            onCancel = {},
                            onStartSync = { runs++ },
                            onTop = onTop,
                        )
                    },
                    song = { _, _ -> },
                    settings = {},
                    egg = egg,
                )
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    private fun elapse(ms: Long) = compose.mainClock.advanceTimeBy(ms)

    /** Taps beside the dialog where the button lies under it, or [off] from there. */
    private fun knock(off: Offset = Offset.Zero) {
        val button = compose.onNodeWithContentDescription(spot).fetchSemanticsNode()
        val on = button.positionOnScreen + Offset(button.size.width / 2f, button.size.height / 2f)
        val ground = compose.onNodeWithTag(SYNC_GROUND_TAG)
        val at = on - ground.fetchSemanticsNode().positionOnScreen + off
        ground.performTouchInput { click(at) }
        elapse(200)
    }

    private fun open() {
        compose.onNodeWithContentDescription(spot).performClick()
        elapse(300)
        compose.onNodeWithTag(SYNC_GROUND_TAG).assertExists()
    }

    private fun wake() {
        open()
        repeat(KNOCKS - 1) { knock() }
        assertTrue(egg.runs)
    }

    private fun SemanticsNodeInteraction.pixels(): List<Int> {
        val image = captureToImage().asAndroidBitmap()
        val all = IntArray(image.width * image.height)
        image.getPixels(all, 0, image.width, 0, 0, image.width, image.height)
        return all.toList()
    }

    private fun back() = compose.runOnUiThread {
        compose.activity.onBackPressedDispatcher.onBackPressed()
    }

    @Test
    fun fiveTapsOnTheButtonWakeItAndStartNoRun() {
        show()
        open()
        repeat(KNOCKS - 2) {
            knock()
            assertFalse(egg.runs)
        }
        knock()
        assertTrue(egg.runs)
        assertEquals(0, runs)
        elapse(50)
        compose.onNodeWithTag(SYNC_GROUND_TAG).assertDoesNotExist()
        compose.onNodeWithTag(EGG_TAG).assertExists()
    }

    @Test
    fun oneTapOpensTheDialogWhichStaysAndStartsARun() {
        show()
        open()
        elapse(3_000)
        compose.onNodeWithText("Start").performClick()
        elapse(300)
        assertEquals(1, runs)
        assertFalse(egg.runs)
        compose.onNodeWithTag(SYNC_GROUND_TAG).assertDoesNotExist()
    }

    @Test
    fun aPauseOrATapElsewhereForgetsTheTaps() {
        show()
        open()
        repeat(KNOCKS - 2) { knock() }
        elapse(KNOCK_PAUSE_MS + 100)
        compose.onNodeWithTag(SYNC_GROUND_TAG).assertDoesNotExist()
        open()
        knock()
        knock(Offset(0f, -200f))
        elapse(100)
        compose.onNodeWithTag(SYNC_GROUND_TAG).assertDoesNotExist()
        open()
        repeat(KNOCKS - 2) { knock() }
        assertFalse(egg.runs)
        assertEquals(0, runs)
    }

    @Test
    fun itEndsByItselfAndIsDrawnInEveryAct() {
        show()
        wake()
        val acts = mutableListOf<List<Int>>()
        for (step in 0..(EggTimes.END / 700)) {
            elapse(700)
            if (egg.runs) acts += compose.onRoot().pixels()
        }
        assertFalse(egg.runs)
        assertTrue("different pictures: ${acts.toSet().size}", acts.toSet().size > 8)
        elapse(100)
        compose.onNodeWithTag(EGG_TAG).assertDoesNotExist()
        compose.onNodeWithContentDescription(spot).assertExists()
        assertEquals(0, ShadowToast.shownToastCount())
    }

    @Test
    fun aTapEndsItButNotOneThatComesTooSoon() {
        show()
        wake()
        elapse(100)
        compose.onNodeWithTag(EGG_TAG).performTouchInput { click() }
        elapse(50)
        assertTrue(egg.runs)
        elapse(EggTimes.TAP_ENDS.toLong())
        compose.onNodeWithTag(EGG_TAG).performTouchInput { click() }
        elapse(50)
        assertFalse(egg.runs)
        assertEquals("Fooled you. Your songs are fine.", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun backEndsItAndStaysInTheApp() {
        show()
        wake()
        elapse(100)
        back()
        elapse(50)
        assertFalse(egg.runs)
        assertFalse(compose.activity.isFinishing)
    }

    @Test
    fun withAnimationsRemovedItIsOneStillPictureAndTheEnding() {
        val context: Context = RuntimeEnvironment.getApplication()
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        show()
        wake()
        elapse(100)
        val first = compose.onRoot().pixels()
        elapse(1_500)
        assertEquals(first, compose.onRoot().pixels())
        elapse(1_500)
        assertEquals(first, compose.onRoot().pixels())
        elapse(1_500)
        val ending = compose.onRoot().pixels()
        assertFalse(first == ending)
        elapse(EggTimes.STILL_END.toLong())
        assertFalse(egg.runs)
    }

    @Test
    fun theWholeScreenFlashesAtMostThreeTimesInASecond() {
        val starts = EggTimes.flashes.map { it.first }
        for (from in starts) {
            val within = starts.count { it >= from && it < from + 1_000 }
            assertTrue("$within flashes from $from", within <= 3)
        }
        // Each is one rise and one fall: the screen is covered once for each and free between.
        var rises = 0
        for (ms in 1..EggTimes.COLLAPSE) {
            if (EggTimes.flash(ms - 1) == 0f && EggTimes.flash(ms) > 0f) rises++
        }
        assertEquals(starts.size, rises)
    }

    @Test
    fun theStripsAreSmallerThanTheAreaThatMayFlicker() {
        val area = EggTimes.STRIPS * EggTimes.STRIP_HEIGHT * EggTimes.STRIP_WIDTH
        assertTrue("$area dp²", area < 21_800)
    }
}
