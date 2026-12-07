package ng.tshia.tiggidytaggidy.shell.parts

import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import ng.tshia.tiggidytaggidy.shell.FOLLOW_EVERY_MILLIS
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The bar under a model download's text (SPEC-download-progress). */
@RunWith(RobolectricTestRunner::class)
class DownloadBarTest {
    @get:Rule val compose = createComposeRule()

    private var done by mutableLongStateOf(0L)

    private fun show(bytes: Long) {
        done = bytes
        compose.mainClock.autoAdvance = false
        compose.setContent { TiggidyTheme(darkTheme = false) { DownloadBar(done, total = 400L) } }
        compose.mainClock.advanceTimeByFrame()
    }

    /** One of the readings the screens make every second brings [bytes]. */
    private fun reading(bytes: Long) {
        done = bytes
        compose.mainClock.advanceTimeBy(FOLLOW_EVERY_MILLIS)
    }

    private val bar
        get() = compose.onNodeWithTag(DOWNLOAD_BAR).fetchSemanticsNode().config

    @Test
    fun theLengthIsTheShareOfTheBytes() {
        show(1L)
        assertEquals(1f / 400f, bar[DownloadShare], 0.0001f)
        reading(100L)
        assertEquals(0.25f, bar[DownloadShare], 0.0001f)
        reading(400L)
        assertEquals(1f, bar[DownloadShare], 0.0001f)
    }

    @Test
    fun itLiesFlatUntilAByteArrives() {
        show(120L)
        assertFalse("bytes from before say nothing about now", bar[DownloadWaves])
        reading(120L)
        assertFalse(bar[DownloadWaves])
        reading(121L)
        assertTrue(bar[DownloadWaves])
    }

    @Test
    fun oneReadingWithoutAByteDoesNotStopItTwoDo() {
        show(120L)
        reading(130L)
        reading(130L)
        assertTrue("one reading without a byte", bar[DownloadWaves])
        reading(130L)
        assertFalse("two readings without a byte", bar[DownloadWaves])
        assertEquals("the length stays", 130f / 400f, bar[DownloadShare], 0.0001f)
        reading(131L)
        assertTrue("the next byte", bar[DownloadWaves])
    }

    @Test
    fun bytesThatGoAreNoBytesThatArrive() {
        show(120L)
        reading(130L)
        reading(10L)
        assertFalse(bar[DownloadWaves])
    }

    @Test
    fun itNeverWavesWithTheSystemsAnimationsOff() {
        Settings.Global.putFloat(
            RuntimeEnvironment.getApplication().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        show(120L)
        reading(130L)
        assertFalse(bar[DownloadWaves])
    }

    @Test
    fun aScreenReaderHearsTheTextNextToItOnly() {
        show(120L)
        assertFalse(SemanticsProperties.ProgressBarRangeInfo in bar)
        assertFalse(SemanticsProperties.ContentDescription in bar)
    }
}
