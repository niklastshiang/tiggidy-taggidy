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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import kotlinx.coroutines.flow.first
import ng.tshia.tiggidytaggidy.pipeline.StepState
import ng.tshia.tiggidytaggidy.shell.assign.SearchRuns
import ng.tshia.tiggidytaggidy.shell.list.ListScreen
import ng.tshia.tiggidytaggidy.shell.list.ListWaiting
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
import org.junit.Assert.assertTrue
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
    fun theListThatIsStillBuiltShowsOneThatStandsStill() {
        show({ MaterialTheme.colorScheme.primary }) {
            ListWaiting(false, {}, {}, {}, {}, onTop = true)
        }
        compose.mainClock.advanceTimeBy(400)
        val sign = { compose.onNode(isWaiting, useUnmergedTree = true).record(48 * 3f, ink) }
        val before = sign()
        before.assertRecord(RecordLook.LARGE)
        // A quarter of a round for a record that turns.
        compose.mainClock.advanceTimeBy(450)
        val turned = sign().groove(RecordLook.LARGE) - before.groove(RecordLook.LARGE)
        assertEquals(0f, turned, 1f)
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

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun letGoFarBeyondThePointTheRecordGoesOnWithoutAJump() {
        var pulled by mutableStateOf(false)
        lateinit var pull: PullToRefreshState
        show({ MaterialTheme.colorScheme.onPrimaryContainer }) {
            pull = rememberPullToRefreshState()
            // What the list's own modifier does with the sign: to its place, then out of sight.
            LaunchedEffect(Unit) {
                pull.snapTo(FAR)
                snapshotFlow { pulled }.first { it }
                pull.animateToThreshold()
                snapshotFlow { pulled }.first { !it }
                pull.animateToHidden()
            }
            Box(Modifier.fillMaxSize()) { PullSign(pull, pulled, Modifier) }
        }
        assertEquals("a long pull", FAR, pull.distanceFraction, 0.001f)

        pulled = true
        assertGoesOn("let go") { compose.mainClock.currentTime - it < LET_GO_MS }
        assertEquals("the sign is at its place", 1f, pull.distanceFraction, 0.01f)

        pulled = false
        // Further up the screen's edge cuts the sign off.
        assertGoesOn("on its way out") { pull.distanceFraction > 0.8f }
    }

    /** The record turns on, picture by picture, while [lasts], which is given the start's time. */
    private fun assertGoesOn(phase: String, lasts: (Long) -> Boolean) {
        val start = compose.mainClock.currentTime
        var before = pullRecord().groove(RecordLook.LARGE)
        val steps = mutableListOf<Float>()
        while (lasts(start)) {
            compose.waitForIdle()
            compose.mainClock.advanceTimeByFrame()
            val now = pullRecord().groove(RecordLook.LARGE)
            steps += (now - before + 270) % 180 - 90
            before = now
        }
        assertTrue("$phase: $steps", steps.isNotEmpty() && steps.all { it in -MOST..MOST })
        assertTrue("$phase, forwards: $steps", steps.sum() > 0)
    }

    private fun pullRecord() = compose.onNodeWithTag(PULL_RECORD).record(40 * 3f, ink)

    private companion object {
        const val FRAMES = 14 * 16L

        /** A pull far beyond the point that counts, which is 1. */
        const val FAR = 1.6f

        /** Long enough for the sign to reach its place, about 0.4 of a round. */
        const val LET_GO_MS = 45 * 16L

        /** The degrees of one picture: 3.2 by itself, and what reading the pixels may be off. */
        const val MOST = 9f
    }
}
