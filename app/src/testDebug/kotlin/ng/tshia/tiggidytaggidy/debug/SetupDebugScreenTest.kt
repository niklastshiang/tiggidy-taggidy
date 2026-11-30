package ng.tshia.tiggidytaggidy.debug

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.Requirement
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SetupDebugScreenTest {
    @get:Rule val compose = createComposeRule()

    private val hint =
        "GrapheneOS: keep the Network permission on. Storage Scopes does not work with this app."

    private fun state(vararg granted: Requirement, grapheneOs: Boolean = false) =
        PermissionState(Requirement.entries.associateWith { it in granted }, grapheneOs)

    @Test
    fun showsOneRowPerRequirementWithItsState() {
        compose.setContent {
            SetupDebugScreen(state(Requirement.READ_MEDIA_AUDIO, Requirement.MANAGE_MEDIA), {})
        }
        Requirement.entries.forEach {
            compose.onNodeWithText(it.name, substring = true).assertExists()
        }
        compose.onAllNodesWithText("granted", substring = true).assertCountEquals(2)
        compose.onAllNodesWithText("missing", substring = true).assertCountEquals(3)
    }

    @Test
    fun buttonOnlyForMissingOnes() {
        compose.setContent { SetupDebugScreen(state(Requirement.READ_MEDIA_AUDIO), {}) }
        compose.onAllNodesWithText("Grant").assertCountEquals(4)
    }

    @Test
    fun noButtonWhenComplete() {
        compose.setContent { SetupDebugScreen(state(*Requirement.entries.toTypedArray()), {}) }
        compose.onAllNodesWithText("Grant").assertCountEquals(0)
    }

    @Test
    fun buttonReportsItsRequirement() {
        val asked = mutableListOf<Requirement>()
        compose.setContent {
            SetupDebugScreen(
                state(
                    Requirement.READ_MEDIA_AUDIO,
                    Requirement.ACCESS_MEDIA_LOCATION,
                    Requirement.POST_NOTIFICATIONS,
                    Requirement.INTERNET,
                ),
                { asked += it },
            )
        }
        compose.onNodeWithText("Grant").performClick()
        assertEquals(listOf(Requirement.MANAGE_MEDIA), asked)
    }

    @Test
    fun internetRowHasAGrantButtonWhenMissing() {
        val asked = mutableListOf<Requirement>()
        val others = Requirement.entries.filter { it != Requirement.INTERNET }
        compose.setContent { SetupDebugScreen(state(*others.toTypedArray()), { asked += it }) }
        compose.onNodeWithText("INTERNET: missing").assertExists()
        compose.onAllNodesWithText("Grant").assertCountEquals(1)
        compose.onNodeWithText("Grant").performClick()
        assertEquals(listOf(Requirement.INTERNET), asked)
    }

    @Test
    fun hintOnlyOnGrapheneOs() {
        var graphene by mutableStateOf(false)
        compose.setContent { SetupDebugScreen(state(grapheneOs = graphene), {}) }
        compose.onAllNodesWithText(hint).assertCountEquals(0)
        graphene = true
        compose.onNodeWithText(hint).assertExists()
    }

    @Test
    fun showsOneRowPerIntervalAndMarksTheCurrentOne() {
        compose.setContent {
            SetupDebugScreen(state(), {}, CheckInterval.HOUR_1, {})
        }
        listOf("15 min", "30 min", "2 h", "4 h").forEach {
            compose.onNodeWithText(it).assertExists()
        }
        compose.onAllNodesWithText("selected", substring = true).assertCountEquals(1)
        compose.onNodeWithText("1 h (selected)").assertExists()
    }

    @Test
    fun clickingAnIntervalReportsIt() {
        val chosen = mutableListOf<CheckInterval>()
        compose.setContent { SetupDebugScreen(state(), {}, CheckInterval.MIN_15, { chosen += it }) }
        compose.onNodeWithText("4 h").performScrollTo().performClick()
        assertEquals(listOf(CheckInterval.HOUR_4), chosen)
    }

    @Test
    fun debugSinkButtonShowsBothStatesAndTheNote() {
        var on by mutableStateOf(false)
        compose.setContent { SetupDebugScreen(state(), {}, debugSink = on) }
        compose.onNodeWithText("Debug sink: off").performScrollTo().assertExists()
        compose.onNodeWithText("Acts only on files named tiggidy-test*").assertExists()
        on = true
        compose.onNodeWithText("Debug sink: on").assertExists()
        compose.onAllNodesWithText("Debug sink: off").assertCountEquals(0)
    }

    @Test
    fun theBatteryRowHasAButtonOnlyWhileOptimised() {
        var opened = 0
        var exempt by mutableStateOf(false)
        compose.setContent {
            SetupDebugScreen(state(), {}, batteryExempt = exempt, onBattery = { opened++ })
        }
        compose.onNodeWithText("Battery for alignment: optimised").assertExists()
        compose.onNodeWithText("Open battery setting").performScrollTo().performClick()
        assertEquals(1, opened)
        exempt = true
        compose.onNodeWithText("Battery for alignment: unrestricted").assertExists()
        compose.onAllNodesWithText("Open battery setting").assertCountEquals(0)
    }

    @Test
    fun clickingTheDebugSinkButtonReportsTheOppositeValue() {
        val chosen = mutableListOf<Boolean>()
        var on by mutableStateOf(false)
        compose.setContent {
            SetupDebugScreen(state(), {}, debugSink = on, onDebugSink = { chosen += it })
        }
        compose.onNodeWithText("Debug sink: off").performScrollTo().performClick()
        on = true
        compose.onNodeWithText("Debug sink: on").performScrollTo().performClick()
        assertEquals(listOf(true, false), chosen)
    }
}
