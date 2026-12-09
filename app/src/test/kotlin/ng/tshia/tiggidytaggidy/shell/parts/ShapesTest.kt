package ng.tshia.tiggidytaggidy.shell.parts

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShapesTest {
    @get:Rule val compose = createComposeRule()

    private fun path(progress: Float, side: Float = 200f): Path =
        (CookieShape(progress).createOutline(Size(side, side), LayoutDirection.Ltr, Density(1f))
                as Outline.Generic)
            .path

    /** Whether the small square around the point at [radius] (of 1) and [angle] lies in [path]. */
    private fun holds(path: Path, radius: Float, angle: Double, side: Float = 200f): Boolean {
        val centre = side / 2
        val at =
            Offset(
                centre + centre * radius * cos(angle).toFloat(),
                centre + centre * radius * sin(angle).toFloat(),
            )
        val dot = Path().apply { addRect(Rect(at.x - 1, at.y - 1, at.x + 1, at.y + 1)) }
        val cut = Path().apply { op(path, dot, PathOperation.Intersect) }
        return !cut.isEmpty
    }

    @Test
    fun theCookieFillsItsBoxNearlyAndNoMore() {
        val bounds = path(1f).getBounds()
        assertTrue(bounds.left >= -0.5f && bounds.left < 8f)
        assertTrue(bounds.top >= -0.5f && bounds.top < 8f)
        assertTrue(bounds.right <= 200.5f && bounds.right > 192f)
        assertTrue(bounds.bottom <= 200.5f && bounds.bottom > 192f)
    }

    @Test
    fun theCookieHasLobesAndValleysWhereTheCircleIsRound() {
        // Every point at 0.95 of the radius is inside a circle; the cookie's valleys are not.
        val angles = (0 until 360).map { it * PI / 180 }
        assertTrue(angles.all { holds(path(0f), 0.95f, it) })
        val inside = angles.map { holds(path(1f), 0.95f, it) }
        assertTrue(inside.any { it })
        assertTrue(inside.any { !it })
        // Inside, outside, inside ... once round: one change in and one out per lobe.
        val changes = inside.indices.count { inside[it] != inside[(it + 1) % inside.size] }
        assertEquals(2 * COOKIE_LOBES, changes)
    }

    @Test
    fun halfWayTheMorphLiesBetweenCircleAndCookie() {
        val angles = (0 until 360).map { it * PI / 180 }
        val count = { progress: Float, radius: Float ->
            angles.count { holds(path(progress), radius, it) }
        }
        // Near the rim the valleys have begun to open; further in they are not yet as deep.
        assertTrue(count(0.5f, 0.97f) < count(0f, 0.97f))
        assertTrue(count(0.5f, 0.92f) > count(1f, 0.92f))
    }

    @Test
    fun theLoadingIndicatorHasItsSizeAndSaysWhatItWaitsFor() {
        compose.setContent { TiggidyTheme(darkTheme = false) { TiggidyLoading("Reading songs") } }
        compose
            .onNodeWithContentDescription("Reading songs")
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(48.dp)
    }

    @Test
    fun withoutADescriptionTheLoadingIndicatorSaysNothing() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                TiggidyLoading(null, Modifier.testTag("shape"), size = 18.dp)
            }
        }
        val shape = compose.onNodeWithTag("shape").assertWidthIsEqualTo(18.dp)
        assertFalse(
            SemanticsProperties.ContentDescription in shape.fetchSemanticsNode().config,
        )
    }
}
