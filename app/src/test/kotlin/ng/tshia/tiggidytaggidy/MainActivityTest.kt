package ng.tshia.tiggidytaggidy

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import ng.tshia.tiggidytaggidy.shell.owner.NoticeWorkRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule val rules: RuleChain = RuleChain.outerRule(NoticeWorkRule()).around(compose)

    @Test
    fun aFreshInstallStartsAtTheFirstSetupStep() {
        compose.onNodeWithText("Find your songs").assertExists()
        compose.onNodeWithText("Allow music access").assertExists()
    }
}
