package ng.tshia.tiggidytaggidy.shell.status

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Review fix F7: the status card listens to a run's signals only while its screen is at least
 * started. The composable is run under a real lifecycle that the test moves.
 */
@RunWith(RobolectricTestRunner::class)
class WatchWhileStartedTest {
    @get:Rule val compose = createComposeRule()

    private class Owner : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle
            get() = registry
    }

    @Test
    fun itWatchesOnlyWhileTheScreenIsStartedAndInFront() {
        val owner = Owner()
        val told = mutableListOf<Boolean>()
        var onTop by mutableStateOf(true)
        compose.runOnUiThread { owner.registry.currentState = Lifecycle.State.CREATED }
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                WatchWhileStarted(onTop) { told += it }
            }
        }
        compose.waitForIdle()
        assertEquals("created only: not told yet", emptyList<Boolean>(), told)

        compose.runOnUiThread { owner.registry.currentState = Lifecycle.State.STARTED }
        compose.waitForIdle()
        assertEquals(listOf(true), told)

        compose.runOnUiThread { owner.registry.currentState = Lifecycle.State.CREATED }
        compose.waitForIdle()
        assertEquals("the app went to the background", listOf(true, false), told)

        compose.runOnUiThread { owner.registry.currentState = Lifecycle.State.RESUMED }
        compose.waitForIdle()
        assertEquals("and came back", listOf(true, false, true), told)

        onTop = false
        compose.waitForIdle()
        assertEquals("another screen is on top", listOf(true, false, true, false), told)
    }
}
