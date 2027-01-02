package ng.tshia.tiggidytaggidy.shell.parts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TabsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun aTappedTabAtTheEdgeComesIntoViewWhole() {
        var chosen by mutableIntStateOf(0)
        compose.setContent {
            Box(Modifier.width(240.dp)) {
                TextTabs(listOf("One", "Two", "Three"), chosen, { chosen = it })
            }
        }
        val before = compose.onNodeWithText("Three").getUnclippedBoundsInRoot()
        assertTrue("cut off at first: $before", before.left < 240.dp && before.right > 240.dp)

        compose.onNodeWithText("Three").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Three").assertIsSelected()
        val after = compose.onNodeWithText("Three").getUnclippedBoundsInRoot()
        assertTrue("whole after the tap: $after", after.right <= 241.dp)
    }
}
