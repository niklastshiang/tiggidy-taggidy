package ng.tshia.tiggidytaggidy.shell.parts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import ng.tshia.tiggidytaggidy.shell.theme.DarkColorScheme
import ng.tshia.tiggidytaggidy.shell.theme.DarkTiggidyColors
import ng.tshia.tiggidytaggidy.shell.theme.LightColorScheme
import ng.tshia.tiggidytaggidy.shell.theme.LightTiggidyColors
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The one rule for the buttons (SPEC-buttons 1, 2, 4, 5, 6). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class ButtonsTest {
    @get:Rule val compose = createComposeRule()

    private val schemes = listOf(LightColorScheme, DarkColorScheme)

    @Test
    fun eachWeightHasItsOwnLook() {
        for (scheme in schemes) {
            assertEquals(
                ButtonLook(scheme.primary, scheme.onPrimary),
                buttonLook(ButtonWeight.PREFERRED, scheme),
            )
            assertEquals(
                ButtonLook(scheme.primaryContainer, scheme.onPrimaryContainer),
                buttonLook(ButtonWeight.LEVEL, scheme),
            )
            assertEquals(
                ButtonLook(scheme.error, scheme.onError),
                buttonLook(ButtonWeight.FINAL, scheme),
            )
            assertEquals(
                ButtonLook(Color.Transparent, scheme.error),
                buttonLook(ButtonWeight.ASKS, scheme),
            )
            assertEquals(
                ButtonLook(Color.Transparent, scheme.primary),
                buttonLook(ButtonWeight.QUIET, scheme),
            )
        }
    }

    @Test
    fun onAColouredCardTheButtonTakesTheCardsColours() {
        val card = CardColours(ground = Color.Yellow, ink = Color.Black)
        assertEquals(
            ButtonLook(Color.Black, Color.Yellow),
            buttonLook(ButtonWeight.PREFERRED, LightColorScheme, card),
        )
        assertEquals(
            ButtonLook(Color.Transparent, Color.Black),
            buttonLook(ButtonWeight.QUIET, LightColorScheme, card),
        )
        // A level one stands out from the card it lies on, in the card's own colours.
        val level = buttonLook(ButtonWeight.LEVEL, LightColorScheme, card)
        assertEquals(Color.Black, level.content)
        assertNotEquals(card.ground, level.container)
        assertEquals(1f, level.container.alpha)
        assertNotEquals(LightColorScheme.primaryContainer, level.container)
        // What cannot be brought back is red everywhere.
        assertEquals(
            LightColorScheme.error,
            buttonLook(ButtonWeight.FINAL, LightColorScheme, card).container,
        )
    }

    @Test
    fun everyTextCanBeReadOnItsButton() {
        for (scheme in schemes) {
            for (weight in ButtonWeight.entries) {
                val look = buttonLook(weight, scheme)
                val ground =
                    if (look.container == Color.Transparent) scheme.surfaceContainerHigh
                    else look.container
                assertReadable("$weight", look.content, ground)
            }
        }
        for (own in listOf(LightTiggidyColors, DarkTiggidyColors)) {
            val card = CardColours(own.noticeContainer, own.onNoticeContainer)
            for (weight in listOf(ButtonWeight.PREFERRED, ButtonWeight.LEVEL)) {
                val look = buttonLook(weight, LightColorScheme, card)
                assertReadable("$weight on the notice", look.content, look.container)
            }
        }
    }

    private fun assertReadable(what: String, text: Color, ground: Color) {
        val (dark, light) = listOf(text.luminance(), ground.luminance()).sorted()
        val contrast = (light + 0.05f) / (dark + 0.05f)
        assertTrue("$what: $contrast", contrast >= 4.5f)
    }

    @Test
    fun aButtonIs48HighAndAFootButton56() {
        var clicks = 0
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                ButtonPair(
                    main = { AppButton("Start", { clicks++ }, ButtonWeight.PREFERRED, it) },
                    other = {
                        AppButton("Cancel", {}, ButtonWeight.QUIET, it, size = ButtonSize.FOOT)
                    },
                )
            }
        }
        compose
            .onNodeWithText("Start")
            .assertHasClickAction()
            .assertHeightIsEqualTo(48.dp)
            .performClick()
        compose.onNodeWithText("Cancel").assertHeightIsEqualTo(56.dp)
        assertEquals(1, clicks)
    }

    /** Its corners cannot be seen, and a held "Cancel" did not change by a pixel on the phone. */
    @Test
    fun aHeldTextButtonShowsItsGround() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) { AppButton("Cancel", {}, ButtonWeight.QUIET) }
        }
        val cancel = compose.onNodeWithText("Cancel")
        fun ground() = cancel.captureToImage().toPixelMap().let { it[it.width / 2, 8] }
        val before = ground()
        cancel.performTouchInput { down(center) }
        compose.waitForIdle()
        assertNotEquals(before, ground())
        cancel.performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(before, ground())
    }

    @Test
    fun aButtonThatIsOffCannotBePressed() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                AppButton("Delete", {}, ButtonWeight.FINAL, enabled = false)
            }
        }
        compose.onNodeWithText("Delete").assertIsNotEnabled()
    }

    @Test
    fun atTheEndOfACardTheMainButtonStandsRightAndWithLargeLettersOnTop() {
        var fontScale by mutableFloatStateOf(1f)
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                TiggidyTheme(darkTheme = false) {
                    Box(Modifier.width(380.dp)) {
                        ButtonsAtEnd(
                            main = { AppButton("Start", {}, ButtonWeight.PREFERRED) },
                            other = { AppButton("Cancel", {}, ButtonWeight.QUIET) },
                        )
                    }
                }
            }
        }
        val main = compose.onNodeWithText("Start")
        val other = compose.onNodeWithText("Cancel")
        assertEquals(380f, main.getUnclippedBoundsInRoot().right.value, 1f)
        assertTrue(other.getUnclippedBoundsInRoot().right <= main.getUnclippedBoundsInRoot().left)
        fontScale = 2f
        compose.waitForIdle()
        assertEquals(380f, main.getUnclippedBoundsInRoot().right.value, 1f)
        assertTrue(main.getUnclippedBoundsInRoot().bottom <= other.getUnclippedBoundsInRoot().top)
    }

    @Test
    fun twoLongNamesAtTheEndOfACardStandApartAndTheMainOneOnTop() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                Box(Modifier.width(300.dp)) {
                    ButtonsAtEnd(
                        main = { AppButton("AcoustID verbinden", {}, ButtonWeight.PREFERRED) },
                        other = { AppButton("Schlüssel einfügen", {}, ButtonWeight.LEVEL) },
                    )
                }
            }
        }
        val main = compose.onNodeWithText("AcoustID verbinden").getUnclippedBoundsInRoot()
        val other = compose.onNodeWithText("Schlüssel einfügen").getUnclippedBoundsInRoot()
        assertEquals("$main, $other", 8f, (other.top - main.bottom).value, 0.5f)
        assertEquals(300f, main.right.value, 1f)
        assertEquals(300f, other.right.value, 1f)
    }

    private fun pair(level: Boolean, fontScale: Float = 1f): Pair<DpRect, DpRect> {
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                TiggidyTheme(darkTheme = false) {
                    Box(Modifier.width(380.dp)) {
                        ButtonPair(
                            main = { AppButton("Only this one", {}, ButtonWeight.LEVEL, it) },
                            other = { AppButton("Both", {}, ButtonWeight.LEVEL, it) },
                            even = level,
                        )
                    }
                }
            }
        }
        return compose.onNodeWithText("Only this one").getUnclippedBoundsInRoot() to
            compose.onNodeWithText("Both").getUnclippedBoundsInRoot()
    }

    @Test
    fun theMainButtonStandsRightAndTakesTheRoomThatIsLeft() {
        val (main, other) = pair(level = false)
        assertTrue("$other, $main", other.right <= main.left)
        assertEquals(main.top, other.top)
        assertEquals(380f, main.right.value, 1f)
        assertTrue("$other, $main", main.width > other.width * 2)
    }

    @Test
    fun twoOfTheSameWeightAreEquallyWide() {
        val (main, other) = pair(level = true)
        assertTrue("$other, $main", other.right <= main.left)
        assertEquals(main.width.value, other.width.value, 1f)
    }

    @Test
    fun withLargeLettersTheMainButtonStandsOnTop() {
        val (main, other) = pair(level = false, fontScale = 2f)
        assertTrue("$main, $other", main.bottom <= other.top)
        assertEquals(380f, main.width.value, 1f)
        assertEquals(380f, other.width.value, 1f)
    }
}
