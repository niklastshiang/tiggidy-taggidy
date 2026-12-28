package ng.tshia.tiggidytaggidy.shell.setup

import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.shell.index.ScanProgress
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class ScanScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun show(progress: ScanProgress) {
        compose.setContent { TiggidyTheme(darkTheme = false) { ScanScreen(progress) } }
    }

    @Test
    fun showsTheNumbersTheBarAndTheTwoTexts() {
        show(ScanProgress(312, 724))
        compose.onNodeWithText("Soundcheck: who’s in the band?").assertExists()
        compose.onNodeWithText("312").assertExists()
        compose.onNodeWithText("of 724").assertExists()
        compose.onNodeWithContentDescription("Progress: 312 of 724").assertExists()
        compose
            .onNodeWithText(
                "Every song in Music and Download steps on stage once",
                substring = true,
            )
            .assertExists()
        compose.onNodeWithText("You can leave the app.", substring = true).assertExists()
    }

    @Test
    fun beforeTheTotalIsKnownTheBarRunsIndeterminate() {
        show(ScanProgress(0, 0))
        compose.onNodeWithText("of 0").assertExists()
        // SPEC-expressive-look, 6: the loading indicator, not a line that shows no progress.
        compose
            .onNodeWithContentDescription("Progress: 0 of 0")
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(48.dp)
    }

    @Test
    @Config(qualifiers = "de")
    fun theTextsAreGermanWithTheGermanLocale() {
        show(ScanProgress(312, 724))
        compose.onNodeWithText("Soundcheck: Wer ist alles da?").assertExists()
        compose.onNodeWithText("von 724").assertExists()
        compose.onNodeWithContentDescription("Fortschritt: 312 von 724").assertExists()
        compose.onNodeWithText("Du kannst die App verlassen.", substring = true).assertExists()
    }
}
