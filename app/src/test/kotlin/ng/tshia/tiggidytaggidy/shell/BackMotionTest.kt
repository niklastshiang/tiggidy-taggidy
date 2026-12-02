package ng.tshia.tiggidytaggidy.shell

import android.view.RoundedCorner
import androidx.activity.BackEventCompat
import androidx.compose.ui.graphics.RectangleShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BackMotionTest {
    @Test
    fun theProgressIsEasedWithTheMastodonCurveAndKeepsItsEnds() {
        assertEquals(0f, easedProgress(0f), 0.001f)
        assertEquals(1f, easedProgress(1f), 0.001f)
        assertTrue(easedProgress(0.1f) > 0.3f)
    }

    @Test
    fun theTouchOffsetIsClampedEasedOutAndKeepsItsSign() {
        assertEquals(0f, easedOffset(500f, 500f, 2000f), 0f)
        assertEquals(1f, easedOffset(3000f, 0f, 2000f), 0f)
        assertEquals(-1f, easedOffset(0f, 3000f, 2000f), 0f)
        val half = easedOffset(500f, 0f, 2000f)
        assertTrue(half > 0.5f && half < 1f)
        assertEquals(-half, easedOffset(-500f, 0f, 2000f), 0.0001f)
        assertEquals(0f, easedOffset(10f, 0f, 0f), 0f)
    }

    @Test
    fun theShiftsAndTheScaleFollowTheFormulas() {
        assertEquals(-(1000f / 20f - 8f) * 0.5f, leavingShiftX(0.5f, -1f, 1000f, 8f), 0.001f)
        assertEquals((2000f / 20f - 8f) * -0.5f * 0.5f, shiftY(0.5f, -0.5f, 2000f, 8f), 0.001f)
        assertEquals(0.95f, scaleAt(0.5f), 0.0001f)
        assertEquals(-1f, sideOf(BackEventCompat.EDGE_RIGHT), 0f)
        assertEquals(1f, sideOf(BackEventCompat.EDGE_LEFT), 0f)
    }

    @Test
    fun theCornerRadiusIsTheSmallestOfTheFourOrTheFallback() {
        val corners =
            mapOf(
                RoundedCorner.POSITION_TOP_LEFT to RoundedCorner(0, 90, 0, 0),
                RoundedCorner.POSITION_TOP_RIGHT to RoundedCorner(1, 60, 0, 0),
                RoundedCorner.POSITION_BOTTOM_RIGHT to RoundedCorner(2, 75, 0, 0),
            )
        assertEquals(60f, displayCornerRadius({ corners[it] }, 28f), 0f)
        assertEquals(28f, displayCornerRadius({ null }, 28f), 0f)
    }

    @Test
    fun aBackStartsFromTheFirstEventAndResetsAllAtOnce() {
        val motion = BackMotion()
        assertFalse(motion.running)
        motion.begin(RectangleShape)
        assertTrue(motion.running)
        motion.track(BackEventCompat(0.1f, 400f, 0.2f, BackEventCompat.EDGE_RIGHT), first = true)
        motion.track(BackEventCompat(0.1f, 600f, 0.5f, BackEventCompat.EDGE_RIGHT), first = false)
        assertEquals(400f, motion.startY, 0f)
        assertEquals(600f, motion.touchY, 0f)
        assertEquals(0.5f, motion.progress, 0f)
        assertEquals(BackEventCompat.EDGE_RIGHT, motion.edge)
        motion.reset()
        assertFalse(motion.running)
        assertEquals(0f, motion.progress, 0f)
        assertEquals(0f, motion.exit, 0f)
    }
}
