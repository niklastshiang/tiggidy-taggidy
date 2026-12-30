package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import ng.tshia.tiggidytaggidy.shell.status.StatusCardState
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Pulling the songs down (SPEC-pull-to-start): what it starts, when it asks, where it does not. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h700dp-xhdpi")
class PullToStartTest {
    @get:Rule val compose = createComposeRule()

    private var syncs = 0
    private var looks = 0
    private var charging by mutableStateOf(false)
    private var card by mutableStateOf<StatusCardState?>(null)

    private fun show(state: ListState) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                ListScreen(
                    state,
                    ThumbnailLoader { null },
                    onOpenSong = {},
                    onOpenSettings = {},
                    onToggleFilter = {},
                    onToggleExisting = {},
                    onFix = {},
                    onCancel = {},
                    onStartSync = { syncs++ },
                    onPulled = { looks++ },
                    pluggedIn = { charging },
                    statusCard = card,
                )
            }
        }
    }

    private fun idle(waiting: Int = 0) =
        mainState().copy(progress = null, waitingForAlignment = waiting)

    private fun pull() {
        compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() }
        compose.waitForIdle()
    }

    private fun assertDialog(shown: Boolean) =
        compose.onAllNodesWithText("Start").assertCountEquals(if (shown) 1 else 0)

    @Test
    fun aPullStartsAtOnceAndAsksNothing() {
        show(idle())
        pull()
        assertEquals(1, syncs)
        assertEquals(1, looks)
        assertDialog(false)
    }

    @Test
    fun theSignGoesByItselfAndTheNextPullCounts() {
        show(idle())
        pull()
        compose.mainClock.advanceTimeBy(PULLED_MS * 2)
        pull()
        assertEquals(2, syncs)
    }

    @Test
    fun songsThatWaitForTimingAreAskedAboutWithoutTheCharger() {
        show(idle(waiting = 3))
        pull()
        assertEquals(0, syncs)
        assertEquals("the look for new songs costs nothing", 1, looks)
        assertDialog(true)
        compose.onNodeWithText("Start").performClick()
        assertEquals(1, syncs)
    }

    @Test
    fun atTheChargerTheyAreNot() {
        charging = true
        show(idle(waiting = 3))
        pull()
        assertEquals(1, syncs)
        assertDialog(false)
    }

    @Test
    fun whileTheAppWorksAPullStartsNothingByItself() {
        card = StatusCardState.Working(1, 3)
        show(idle())
        pull()
        assertEquals(0, syncs)
        assertDialog(true)
    }

    @Test
    fun aSwipeFromFurtherDownOnlyScrolls() {
        val many = List(60) { row(it + 1, "Song $it") }
        show(idle().copy(newSongs = listOf(SongGroup(GroupLabel.ThisWeek, many))))
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(40)
        pull()
        assertEquals(0, syncs)
        assertEquals(0, looks)
    }

    @Test
    fun thePlaceSuggestionsCannotBePulled() {
        show(idle().copy(onlySuggestions = true))
        pull()
        assertEquals(0, syncs)
        assertEquals(0, looks)
        assertDialog(false)
    }
}
