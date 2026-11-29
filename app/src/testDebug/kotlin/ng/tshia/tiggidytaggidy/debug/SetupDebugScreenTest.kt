package ng.tshia.tiggidytaggidy.debug

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
        compose.onAllNodesWithText("missing", substring = true).assertCountEquals(2)
    }

    @Test
    fun buttonOnlyForMissingOnes() {
        compose.setContent { SetupDebugScreen(state(Requirement.READ_MEDIA_AUDIO), {}) }
        compose.onAllNodesWithText("Grant").assertCountEquals(3)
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
                ),
                { asked += it },
            )
        }
        compose.onNodeWithText("Grant").performClick()
        assertEquals(listOf(Requirement.MANAGE_MEDIA), asked)
    }

    @Test
    fun hintOnlyOnGrapheneOs() {
        var graphene by mutableStateOf(false)
        compose.setContent { SetupDebugScreen(state(grapheneOs = graphene), {}) }
        compose.onAllNodesWithText(hint).assertCountEquals(0)
        graphene = true
        compose.onNodeWithText(hint).assertExists()
    }
}
