package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ThemeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun theSchemesCarryThePalettesOfTheDrawings() {
        assertEquals(Color(0xFF5B4AB8), LightColorScheme.primary)
        assertEquals(Color(0xFFFCF8FF), LightColorScheme.background)
        assertEquals(Color(0xFFF0ECF9), LightColorScheme.surfaceContainer)
        assertEquals(Color(0xFFBA1A1A), LightColorScheme.error)
        assertEquals(Color(0xFFC6BFFF), DarkColorScheme.primary)
        assertEquals(Color(0xFF141318), DarkColorScheme.background)
        assertEquals(Color(0xFF201F25), DarkColorScheme.surfaceContainer)
        assertEquals(Color(0xFFFFB4AB), DarkColorScheme.error)
    }

    @Test
    fun theExtraColoursAreTheDrawingsQualityTints() {
        assertEquals(Color(0xFFDDF1E2), LightTiggidyColors.goodContainer)
        assertEquals(Color(0xFFFBEFC9), LightTiggidyColors.okContainer)
        assertEquals(Color(0xFFFBE3DF), LightTiggidyColors.lowContainer)
        assertEquals(Color(0xFF1E3527), DarkTiggidyColors.goodContainer)
        assertEquals(Color(0xFF3A3015), DarkTiggidyColors.okContainer)
        assertEquals(Color(0xFF40221F), DarkTiggidyColors.lowContainer)
        assertEquals(Color(0xFF1B6E3C), LightTiggidyColors.good)
        assertEquals(Color(0xFF86D6A0), DarkTiggidyColors.good)
    }

    @Test
    fun theLightThemeProvidesTheLightPalette() {
        var primary = Color.Unspecified
        var good = Color.Unspecified
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                primary = MaterialTheme.colorScheme.primary
                good = LocalTiggidyColors.current.good
            }
        }
        compose.waitForIdle()
        assertEquals(LightColorScheme.primary, primary)
        assertEquals(LightTiggidyColors.good, good)
    }

    @Test
    fun theDarkThemeProvidesTheDarkPalette() {
        var primary = Color.Unspecified
        var good = Color.Unspecified
        compose.setContent {
            TiggidyTheme(darkTheme = true) {
                primary = MaterialTheme.colorScheme.primary
                good = LocalTiggidyColors.current.good
            }
        }
        compose.waitForIdle()
        assertEquals(DarkColorScheme.primary, primary)
        assertEquals(DarkTiggidyColors.good, good)
    }

    @Test
    fun theThemeFollowsTheSystemByDefault() {
        var primary = Color.Unspecified
        compose.setContent { TiggidyTheme { primary = MaterialTheme.colorScheme.primary } }
        compose.waitForIdle()
        assertEquals(LightColorScheme.primary, primary)
    }
}
