package ng.tshia.tiggidytaggidy.shell.parts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import ng.tshia.tiggidytaggidy.pipeline.StepState
import ng.tshia.tiggidytaggidy.shell.assign.SearchRuns
import ng.tshia.tiggidytaggidy.shell.list.ListScreen
import ng.tshia.tiggidytaggidy.shell.list.PULLED_MS
import ng.tshia.tiggidytaggidy.shell.list.PULL_RECORD
import ng.tshia.tiggidytaggidy.shell.list.PullSign
import ng.tshia.tiggidytaggidy.shell.list.ThumbnailLoader
import ng.tshia.tiggidytaggidy.shell.list.mainState
import ng.tshia.tiggidytaggidy.shell.song.Dots
import ng.tshia.tiggidytaggidy.shell.song.PageSign
import ng.tshia.tiggidytaggidy.shell.studio.StepSign
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The places that had another round sign show the record (SPEC-record 5 and 6). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h700dp-xxhdpi")
class RecordPlacesTest {
    @get:Rule val compose = createComposeRule()

    private var ink = Color.Unspecified

    @Before
    fun theClockIsTheTests() {
        compose.mainClock.autoAdvance = false
    }

    private fun show(ink: @Composable () -> Color, content: @Composable () -> Unit) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                this.ink = ink()
                content()
            }
        }
        compose.mainClock.advanceTimeBy(FRAMES)
    }

    private fun assertRecord(size: Int) {
        val groove = if (size <= 20) RecordLook.SMALL else RecordLook.LARGE
        compose
            .onNode(isWaiting, useUnmergedTree = true)
            .record(size * 3f, ink)
            .assertRecord(groove)
    }

    @Test
    fun theStudiosRunningStep() {
        show({ MaterialTheme.colorScheme.primary }) { StepSign(StepState.RUNNING) }
        assertRecord(20)
    }

    @Test
    fun theSignUnderTheCoverWhileCoversAreLookedFor() {
        show({ MaterialTheme.colorScheme.outline }) {
            Dots(listOf(PageSign.COVER, PageSign.LOADING, PageSign.END), current = 0)
        }
        assertRecord(18)
    }

    @Test
    fun theSearchOfAssignSong() {
        show({ MaterialTheme.colorScheme.primary }) { SearchRuns() }
        assertRecord(48)
    }

    @Test
    fun thePullOnTheSongs() {
        show({ MaterialTheme.colorScheme.onPrimaryContainer }) {
            ListScreen(
                mainState().copy(progress = null, waitingForAlignment = 0),
                ThumbnailLoader { null },
                onOpenSong = {},
                onOpenSettings = {},
                onToggleFilter = {},
                onToggleExisting = {},
                onFix = {},
                onCancel = {},
                onStartSync = {},
            )
        }
        compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() }
        compose.mainClock.advanceTimeBy(PULLED_MS * 2 / 3)
        assertRecord(40)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun theFingerTurnsTheRecordOfThePull() {
        var pulled by mutableFloatStateOf(1f)
        lateinit var pull: PullToRefreshState
        show({ MaterialTheme.colorScheme.onPrimaryContainer }) {
            pull = rememberPullToRefreshState()
            LaunchedEffect(pulled) { pull.snapTo(pulled) }
            // The sign comes down from its place: without room below it would be cut off.
            Box(Modifier.fillMaxSize()) { PullSign(pull, pulled = false, Modifier) }
        }
        val before = pullRecord()
        before.assertRecord(RecordLook.LARGE)
        pulled += 1 / 8f
        // With the clock in the test's hands the new value reaches the screen only after this.
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(FRAMES)
        assertEquals("the pull went on", pulled, pull.distanceFraction, 0.001f)
        val turned = pullRecord().groove(RecordLook.LARGE) - before.groove(RecordLook.LARGE)
        assertEquals(45f, (turned + 180) % 180, 4f)
    }

    private fun pullRecord() = compose.onNodeWithTag(PULL_RECORD).record(40 * 3f, ink)

    private companion object {
        const val FRAMES = 14 * 16L
    }
}
