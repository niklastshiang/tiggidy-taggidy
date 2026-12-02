package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.test.junit4.v2.createComposeRule
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GivenSchemesTest {
    @get:Rule val compose = createComposeRule()

    private fun contrast(a: Color, b: Color): Double {
        val x = a.luminance().toDouble()
        val y = b.luminance().toDouble()
        return (max(x, y) + 0.05) / (min(x, y) + 0.05)
    }

    /** WCAG relative luminance of an sRGB colour. */
    private fun Color.luminance(): Float {
        fun lin(c: Float) =
            if (c <= 0.04045f) c / 12.92f
            else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
        return 0.2126f * lin(red) + 0.7152f * lin(green) + 0.0722f * lin(blue)
    }

    private fun pairs(s: ColorScheme): List<Triple<String, Color, Color>> =
        listOf(
            Triple("onPrimary/primary", s.onPrimary, s.primary),
            Triple("onPrimaryContainer/primaryContainer", s.onPrimaryContainer, s.primaryContainer),
            Triple("onSecondary/secondary", s.onSecondary, s.secondary),
            Triple(
                "onSecondaryContainer/secondaryContainer",
                s.onSecondaryContainer,
                s.secondaryContainer,
            ),
            Triple("onTertiary/tertiary", s.onTertiary, s.tertiary),
            Triple(
                "onTertiaryContainer/tertiaryContainer",
                s.onTertiaryContainer,
                s.tertiaryContainer,
            ),
            Triple("onError/error", s.onError, s.error),
            Triple("onBackground/background", s.onBackground, s.background),
            Triple("onSurface/surface", s.onSurface, s.surface),
            Triple("onSurface/surfaceContainer", s.onSurface, s.surfaceContainer),
            Triple("onSurface/surfaceContainerHigh", s.onSurface, s.surfaceContainerHigh),
            Triple("onSurfaceVariant/surface", s.onSurfaceVariant, s.surface),
            Triple("onSurfaceVariant/surfaceContainer", s.onSurfaceVariant, s.surfaceContainer),
            Triple(
                "onSurfaceVariant/surfaceContainerHigh",
                s.onSurfaceVariant,
                s.surfaceContainerHigh,
            ),
        )

    @Test
    fun everyGivenSchemeHasEnoughContrastBetweenEachOnRoleAndItsRole() {
        for (source in ColourSource.GIVEN) {
            for (dark in listOf(false, true)) {
                for ((name, on, role) in pairs(source.scheme(dark)!!)) {
                    assertTrue(
                        "$source dark=$dark $name: ${contrast(on, role)}",
                        contrast(on, role) >= 4.5,
                    )
                }
            }
        }
    }

    @Test
    fun theSixPrimariesDifferFromOneAnotherInBothThemes() {
        for (dark in listOf(false, true)) {
            val primaries = ColourSource.GIVEN.map { it.scheme(dark)!!.primary }
            assertEquals(6, primaries.toSet().size)
        }
    }

    @Test
    fun thereAreSixGivenColoursAndMaterialYouHasNoPreparedScheme() {
        assertEquals(6, ColourSource.GIVEN.size)
        assertEquals(ColourSource.APP, ColourSource.GIVEN.first())
        assertEquals(ColourSource.entries - ColourSource.MATERIAL_YOU, ColourSource.GIVEN)
        assertNull(ColourSource.MATERIAL_YOU.scheme(false))
        assertNull(ColourSource.MATERIAL_YOU.scheme(true))
    }

    @Test
    fun theStoredValueAppStillMeansViolet() {
        assertEquals(LightColorScheme, ColourSource.valueOf("APP").scheme(false))
        assertEquals(DarkColorScheme, ColourSource.valueOf("APP").scheme(true))
        assertEquals(Color(0xFF5B4AB8), ColourSource.DEFAULT.scheme(false)!!.primary)
    }

    @Test
    fun everyGivenSchemeSetsTheSameRolesAsTheVioletOne() {
        // A role left at Material's default would show the baseline purple in a coloured scheme.
        val default = androidx.compose.material3.lightColorScheme()
        for (source in ColourSource.GIVEN - ColourSource.APP) {
            val s = source.scheme(false)!!
            assertNotEquals(source.name, default.primary, s.primary)
            assertNotEquals(source.name, default.secondary, s.secondary)
            assertNotEquals(source.name, default.tertiary, s.tertiary)
            assertNotEquals(source.name, default.background, s.background)
        }
    }

    @Test
    fun theExtrasOfEveryGivenSchemeButVioletAreDerivedFromItsRoles() {
        for (dark in listOf(false, true)) {
            val own = if (dark) DarkTiggidyColors else LightTiggidyColors
            for (source in ColourSource.GIVEN - ColourSource.APP) {
                val scheme = source.scheme(dark)!!
                val derived = derivedTiggidyColors(own, scheme)
                assertEquals(
                    scheme.primary.copy(alpha = 0.35f).compositeOver(scheme.primaryContainer),
                    derived.cardTrack,
                )
                assertNotEquals(own.cardTrack, derived.cardTrack)
            }
        }
    }

    @Test
    fun eachGivenColourReachesTheThemeAtOnce() {
        val source = mutableStateOf(ColourSource.APP)
        var primary = Color.Unspecified
        var track = Color.Unspecified
        compose.setContent {
            TiggidyTheme(darkTheme = false, colours = source.value) {
                primary = MaterialTheme.colorScheme.primary
                track = LocalTiggidyColors.current.cardTrack
            }
        }
        compose.waitForIdle()
        assertEquals(LightTiggidyColors.cardTrack, track)
        for (next in ColourSource.GIVEN) {
            source.value = next
            compose.waitForIdle()
            assertEquals(next.scheme(false)!!.primary, primary)
            if (next != ColourSource.APP) {
                val scheme = next.scheme(false)!!
                assertEquals(derivedTiggidyColors(LightTiggidyColors, scheme).cardTrack, track)
            }
        }
    }

    @Test
    fun theDarkThemeTakesTheDarkSchemeOfTheGivenColour() {
        var primary = Color.Unspecified
        compose.setContent {
            TiggidyTheme(darkTheme = true, colours = ColourSource.TEAL) {
                primary = MaterialTheme.colorScheme.primary
            }
        }
        compose.waitForIdle()
        assertEquals(TealDarkColorScheme.primary, primary)
    }
}
