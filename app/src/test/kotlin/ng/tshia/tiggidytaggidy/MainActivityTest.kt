package ng.tshia.tiggidytaggidy

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun showsTheReleaseAndTheRustCoreVersion() {
        compose.onNodeWithText("Day 1: release 0, Rust core 0").assertExists()
    }
}
