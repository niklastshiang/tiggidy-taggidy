package ng.tshia.tiggidytaggidy.shell.parts

import android.graphics.Matrix
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath

/** How many lobes the cookie has (SPEC-expressive-look, 5). */
const val COOKIE_LOBES = 9

private const val TIP = 1.09f
private const val VALLEY = 0.87f
private val Round = CornerRounding(0.32f)

private val CircleToCookie: Morph by lazy {
    Morph(
        RoundedPolygon.circle(numVertices = COOKIE_LOBES * 2),
        RoundedPolygon.star(
            numVerticesPerRadius = COOKIE_LOBES,
            // Rounding pulls the tips in by about a twelfth; the radius makes up for it.
            radius = TIP,
            innerRadius = VALLEY,
            rounding = Round,
            innerRounding = Round,
        ),
    )
}

/**
 * The cookie the "done" mark and the cover's placeholder are drawn in, built with
 * `androidx.graphics.shapes`. At [progress] 0 it is a circle, at 1 the cookie; between, the morph
 * from one to the other, centred in its box.
 */
class CookieShape(private val progress: Float = 1f) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val path = CircleToCookie.toPath(progress.coerceIn(0f, 1f))
        // The polygons have radius 1 around the origin: scaled around their centre, so the lobes
        // stay even (a fit to the bounds would squash an odd number of them).
        val fit = Matrix()
        fit.setScale(size.width / 2, size.height / 2)
        fit.postTranslate(size.width / 2, size.height / 2)
        path.transform(fit)
        return Outline.Generic(path.asComposePath())
    }

    override fun equals(other: Any?): Boolean = other is CookieShape && other.progress == progress

    override fun hashCode(): Int = progress.hashCode()
}
