package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A colour in OKLCH (Ottosson, 2020, bottosson.github.io/posts/oklab): perceptual lightness [l] (0
 * to 1), chroma [c] and hue [h] in degrees (0 until 360). The hue of a colour without chroma is 0.
 */
internal data class Oklch(val l: Double, val c: Double, val h: Double)

private const val FULL_CIRCLE = 360.0

/** Below this chroma a colour is grey and has no hue worth rotating. */
private const val GREY = 1e-4

/** The room a colour may lie outside sRGB before it counts as outside. */
private const val GAMUT_EPSILON = 1e-9

private fun decode(c: Float): Double {
    val v = c.toDouble()
    return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
}

private fun encode(v: Double): Double =
    if (v <= 0.0031308) 12.92 * v else 1.055 * v.pow(1 / 2.4) - 0.055

/** The colour (sRGB) in OKLCH. */
internal fun Color.toOklch(): Oklch {
    val r = decode(red)
    val g = decode(green)
    val b = decode(blue)
    val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    val lightness = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s
    val a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
    val bb = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
    val chroma = hypot(a, bb)
    val hue = if (chroma < GREY) 0.0 else Math.toDegrees(atan2(bb, a)).mod(FULL_CIRCLE)
    return Oklch(lightness, chroma, hue)
}

/** Linear sRGB of an OKLCH colour; components may lie outside 0 to 1. */
private fun linearRgb(l: Double, c: Double, h: Double): DoubleArray {
    val a = c * cos(Math.toRadians(h))
    val b = c * sin(Math.toRadians(h))
    val lm = (l + 0.3963377774 * a + 0.2158037573 * b).pow(3)
    val mm = (l - 0.1055613458 * a - 0.0638541728 * b).pow(3)
    val sm = (l - 0.0894841775 * a - 1.2914855480 * b).pow(3)
    return doubleArrayOf(
        4.0767416621 * lm - 3.3077115913 * mm + 0.2309699292 * sm,
        -1.2684380046 * lm + 2.6097574011 * mm - 0.3413193965 * sm,
        -0.0041960863 * lm - 0.7034186147 * mm + 1.7076147010 * sm,
    )
}

private fun fits(rgb: DoubleArray) = rgb.all { it >= -GAMUT_EPSILON && it <= 1 + GAMUT_EPSILON }

/**
 * The 8-bit sRGB colour of an OKLCH colour. A colour outside sRGB keeps its lightness and hue and
 * loses chroma, as much as it takes to fit (a bisection, so the result is the most chromatic colour
 * that fits).
 */
internal fun fromOklch(l: Double, c: Double, h: Double): Color {
    val lightness = l.coerceIn(0.0, 1.0)
    var chroma = max(c, 0.0)
    if (!fits(linearRgb(lightness, chroma, h))) {
        var low = 0.0
        var high = chroma
        repeat(BISECTION_STEPS) {
            val middle = (low + high) / 2
            if (fits(linearRgb(lightness, middle, h))) low = middle else high = middle
        }
        chroma = low
    }
    val rgb = linearRgb(lightness, chroma, h)
    fun bits(v: Double) = (encode(min(max(v, 0.0), 1.0)) * 255).roundToInt()
    return Color(bits(rgb[0]), bits(rgb[1]), bits(rgb[2]))
}

private const val BISECTION_STEPS = 40

/** The WCAG relative luminance of an sRGB colour. */
private fun luminance(color: Color) =
    0.2126 * decode(color.red) + 0.7152 * decode(color.green) + 0.0722 * decode(color.blue)

/** The WCAG contrast ratio (1 to 21) between two colours, whichever is lighter. */
internal fun contrastRatio(a: Color, b: Color): Double {
    val x = luminance(a)
    val y = luminance(b)
    return (max(x, y) + 0.05) / (min(x, y) + 0.05)
}

/** Whether [a] is lighter than [b] (by relative luminance). */
internal fun isLighter(a: Color, b: Color) = luminance(a) > luminance(b)

/** The smallest angle between two hues, in degrees (0 to 180). */
internal fun hueDistance(a: Double, b: Double): Double {
    val d = abs(a - b).mod(FULL_CIRCLE)
    return min(d, FULL_CIRCLE - d)
}
