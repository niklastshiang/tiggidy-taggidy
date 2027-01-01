package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * With large letters a row's button goes under its words (SPEC-buttons 5): beside them it broke
 * "Benachrichtigungen" and "Stimmentrennung" in two (seen on the phone, 2027-01-01).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h915dp-xhdpi")
class RowsWithLargeLettersTest {
    @get:Rule val compose = createComposeRule()

    private fun show(fontScale: Float, row: @Composable () -> Unit) {
        RuntimeEnvironment.setFontScale(fontScale)
        compose.setContent { TiggidyTheme(darkTheme = false) { row() } }
    }

    private fun bounds(text: String) = compose.onNodeWithText(text).getUnclippedBoundsInRoot()

    @Composable
    private fun Notifications() =
        RequirementRow(
            StepStatus(SetupStep.POST_NOTIFICATIONS, false, Fix.AppSettings),
            onFix = {},
            RoundedCornerShape(8.dp),
        )

    @Test
    fun theFixOfARequirementStandsUnderItsName() {
        show(2f) { Notifications() }
        assertTrue(bounds("Beheben").top >= bounds("Benachrichtigungen").bottom)
    }

    @Test
    fun theDownloadOfAModelStandsUnderItsName() {
        show(2f) {
            ModelRowView(
                ModelRow(ModelGroup.SEPARATION, 356_188_273L, ModelCondition.Missing),
                onDownload = {},
            )
        }
        assertTrue(bounds("Herunterladen").top >= bounds("Stimmentrennung (HTD_16k)").bottom)
    }

    @Test
    fun withUsualLettersTheButtonStaysBesideTheName() {
        show(1f) { Notifications() }
        assertTrue(bounds("Beheben").left >= bounds("Benachrichtigungen").right)
    }
}
