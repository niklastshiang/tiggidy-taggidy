package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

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
    fun textHasNoLetterSpacingUnlessAScreenSetsIt() {
        var plain = TextStyle.Default
        var styles = emptyList<TextStyle>()
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                plain = LocalTextStyle.current
                val type = MaterialTheme.typography
                styles =
                    listOf(
                        type.displayLarge,
                        type.displayMedium,
                        type.displaySmall,
                        type.headlineLarge,
                        type.headlineMedium,
                        type.headlineSmall,
                        type.titleLarge,
                        type.titleMedium,
                        type.titleSmall,
                        type.bodyLarge,
                        type.bodyMedium,
                        type.bodySmall,
                        type.labelLarge,
                        type.labelMedium,
                        type.labelSmall,
                    )
            }
        }
        compose.waitForIdle()
        assertEquals(0.sp, plain.letterSpacing)
        assertEquals(List(15) { 0.sp }, styles.map { it.letterSpacing })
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

    private fun roles(scheme: ColorScheme) =
        listOf(
            scheme.primary,
            scheme.primaryContainer,
            scheme.secondaryContainer,
            scheme.surface,
            scheme.surfaceContainer,
            scheme.onSurface,
            scheme.error,
        )

    private fun materialYou(dark: Boolean): Pair<List<Color>, Color> {
        var shown = emptyList<Color>()
        var good = Color.Unspecified
        compose.setContent {
            TiggidyTheme(darkTheme = dark, colours = ColourChoice(ColourSource.MATERIAL_YOU)) {
                shown = roles(MaterialTheme.colorScheme)
                good = LocalTiggidyColors.current.good
            }
        }
        compose.waitForIdle()
        return shown to good
    }

    @Test
    fun materialYouTakesTheSystemsDynamicLightScheme() {
        val (shown, good) = materialYou(dark = false)
        assertEquals(roles(dynamicLightColorScheme(RuntimeEnvironment.getApplication())), shown)
        assertEquals(LightTiggidyColors.good, good)
    }

    @Test
    fun materialYouTakesTheSystemsDynamicDarkScheme() {
        val (shown, good) = materialYou(dark = true)
        assertEquals(roles(dynamicDarkColorScheme(RuntimeEnvironment.getApplication())), shown)
        assertEquals(DarkTiggidyColors.good, good)
    }

    @Test
    fun theColourSourceChangesAtOnceWithoutRecreatingTheHost() {
        val source = mutableStateOf(ColourChoice(ColourSource.ORIGINAL))
        var primary = Color.Unspecified
        compose.setContent {
            TiggidyTheme(darkTheme = false, colours = source.value) {
                primary = MaterialTheme.colorScheme.primary
            }
        }
        compose.waitForIdle()
        assertEquals(LightColorScheme.primary, primary)
        source.value = ColourChoice(ColourSource.MATERIAL_YOU)
        compose.waitForIdle()
        assertEquals(
            dynamicLightColorScheme(RuntimeEnvironment.getApplication()).primary,
            primary,
        )
        source.value = ColourChoice(ColourSource.ORIGINAL)
        compose.waitForIdle()
        assertEquals(LightColorScheme.primary, primary)
    }

    @Test
    fun onADynamicSchemeOnlyTheProgressTrackIsDerivedFromTheSchemeRoles() {
        for ((own, scheme) in
            listOf(
                LightTiggidyColors to LightColorScheme,
                DarkTiggidyColors to DarkColorScheme,
            )) {
            val derived = derivedTiggidyColors(own, scheme)
            assertEquals(own.copy(cardTrack = derived.cardTrack), derived)
            val expected = scheme.primary.copy(alpha = 0.35f).compositeOver(scheme.primaryContainer)
            assertEquals(expected, derived.cardTrack)
            assertNotEquals(scheme.primaryContainer, derived.cardTrack)
            assertNotEquals(scheme.primary, derived.cardTrack)
        }
    }

    @Test
    fun theThemeFollowsTheSystemByDefault() {
        var primary = Color.Unspecified
        compose.setContent { TiggidyTheme { primary = MaterialTheme.colorScheme.primary } }
        compose.waitForIdle()
        assertEquals(LightColorScheme.primary, primary)
    }

    @Test
    fun anOwnColourReachesTheThemeAtOnceForEveryBlockAndKeepsTheOriginalOnTheWayBack() {
        val choice = mutableStateOf(ColourChoice(ColourSource.ORIGINAL))
        var primary = Color.Unspecified
        var track = Color.Unspecified
        compose.setContent {
            TiggidyTheme(darkTheme = false, colours = choice.value) {
                primary = MaterialTheme.colorScheme.primary
                track = LocalTiggidyColors.current.cardTrack
            }
        }
        compose.waitForIdle()
        assertEquals(LightTiggidyColors.cardTrack, track)
        for (block in 0 until ColourBlocks.COUNT) {
            choice.value = ColourChoice(ColourSource.OWN, block)
            compose.waitForIdle()
            val scheme = schemeFor(ColourBlocks.hue(block), dark = false)
            assertEquals(scheme.primary, primary)
            assertEquals(derivedTiggidyColors(LightTiggidyColors, scheme).cardTrack, track)
        }
        choice.value = ColourChoice(ColourSource.ORIGINAL, block = 3)
        compose.waitForIdle()
        assertEquals(LightColorScheme.primary, primary)
        assertEquals(LightTiggidyColors.cardTrack, track)
    }

    @Test
    fun theDarkThemeTakesTheDarkSchemeOfTheOwnColour() {
        var primary = Color.Unspecified
        compose.setContent {
            TiggidyTheme(darkTheme = true, colours = ColourChoice(ColourSource.OWN, block = 6)) {
                primary = MaterialTheme.colorScheme.primary
            }
        }
        compose.waitForIdle()
        assertEquals(schemeFor(ColourBlocks.hue(6), dark = true).primary, primary)
    }

    @Test
    fun theDefaultChoiceIsTheOriginalStyleWithTheVioletBlockReadyForTheOwnColour() {
        assertEquals(ColourSource.ORIGINAL, ColourChoice.DEFAULT.source)
        assertEquals(ColourBlocks.VIOLET, ColourChoice.DEFAULT.block)
        assertEquals(ColourSource.ORIGINAL, ColourSource.DEFAULT)
        assertEquals(
            listOf(ColourSource.ORIGINAL, ColourSource.MATERIAL_YOU, ColourSource.OWN),
            ColourSource.entries,
        )
    }
}
