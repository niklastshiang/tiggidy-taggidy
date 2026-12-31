package ng.tshia.tiggidytaggidy.shell.wrapup

import android.content.Context
import android.provider.Settings
import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import ng.tshia.tiggidytaggidy.shell.cameraOnTheLeft
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * What stops the pages in the app, and what their being on screen remembers (SPEC-wrap-up 10, 15).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class WrapUpRouteTest {
    @get:Rule val compose = createComposeRule()

    private val context = RuntimeEnvironment.getApplication()
    private val store =
        WrapUpStore(context.getSharedPreferences("wrap-up-test", Context.MODE_PRIVATE))
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val controller =
        WrapUpController(
            scope,
            Dispatchers.Unconfined,
            { WrapFixtures.facts },
            store,
            today = { LocalDate.of(2027, 6, 21) },
            zone = { ZoneOffset.UTC },
        )
    private var onTop by mutableStateOf(true)
    private var covered by mutableStateOf(false)
    private var view: View? = null
    private val owner =
        object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }

    @Before
    fun clean() {
        store.seen = 0
    }

    @After fun end() = scope.cancel()

    private fun show() {
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.setContent {
            view = LocalView.current
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                TiggidyTheme(darkTheme = false) {
                    WrapUpRoute(controller, {}, onTop, covered, {})
                }
            }
        }
        pass(200)
    }

    /** What was changed is noticed first: a page at rest draws no frame that would. */
    private fun pass(ms: Long) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }

    private fun page() =
        compose
            .onNodeWithTag(WRAP_UP_TAG)
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.PaneTitle)

    private fun assertStands() {
        pass(20_000)
        assertEquals("Page 1 of 10", page())
    }

    private fun assertGoes() {
        pass(9_000)
        assertEquals("Page 2 of 10", page())
    }

    @Test
    fun theTextsStayClearOfTheCameraAndTheGroundDoesNot() {
        show()
        compose.runOnUiThread { view!!.dispatchApplyWindowInsets(cameraOnTheLeft(200)) }
        pass(200)
        val ground = compose.onNodeWithTag(WRAP_UP_TAG).fetchSemanticsNode()
        assertEquals(0f, ground.boundsInRoot.left)
        val title = compose.onNode(isHeading()).fetchSemanticsNode()
        assertTrue("${title.boundsInRoot}", title.boundsInRoot.left >= 200f)
    }

    @Test
    fun onScreenThePagesGoByThemselvesAndAreSeen() {
        show()
        assertEquals(2027, store.seen)
        assertGoes()
    }

    @Test
    fun underAnotherScreenTheyAreNeitherSeenNorDoTheyGo() {
        onTop = false
        show()
        assertEquals(0, store.seen)
        controller.reload()
        pass(200)
        assertStands()
        onTop = true
        pass(200)
        assertEquals(2027, store.seen)
        assertGoes()
    }

    @Test
    fun theNewsOfAReleaseOverThePageStopTheTime() {
        covered = true
        show()
        assertStands()
        covered = false
        assertGoes()
    }

    @Test
    fun theAppInTheBackgroundStopsTheTime() {
        show()
        compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.STARTED }
        assertStands()
        compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        assertGoes()
    }

    @Test
    fun withTalkBackNoPageGoesByItself() {
        val manager = context.getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setTouchExplorationEnabled(true)
        show()
        assertStands()
    }

    @Test
    fun withoutAnimationsNoPageGoesByItself() {
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        show()
        assertStands()
    }

    @Test
    fun theChoiceOfAPictureStopsTheTime() {
        show()
        compose.onNodeWithContentDescription("Share picture").performClick()
        pass(1_000)
        compose.onNodeWithTag(WRAP_UP_PICTURE_TAG + PictureShape.STORY.name).assertExists()
        assertStands()
    }
}
