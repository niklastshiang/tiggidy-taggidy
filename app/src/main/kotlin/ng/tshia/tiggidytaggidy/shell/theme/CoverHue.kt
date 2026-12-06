package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.graphics.scale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Colours from the cover (SPEC-expressive-look, 15; spikes/cover-colours/RESULTS.md): the cover
 * names a hue, and `schemeFor` makes the song view's scheme of it, as strong as the app's own
 * colours. Every pixel that has a colour votes for its hue with its chroma, in bins of ten
 * degrees; the strongest bin together with its two neighbours gives the hue.
 */

/** The side the cover is scaled to before its pixels vote. */
private const val SIDE = 112

/** The bins of the hue circle, ten degrees each. */
private const val BINS = 36
private const val BIN_DEGREES = 360.0 / BINS

/** Below this OKLCH chroma a pixel is grey, outside these lightnesses nearly black or white. */
private const val COLOURED_CHROMA = 0.04
private const val DARKEST = 0.18
private const val LIGHTEST = 0.96

/** The share of its pixels that must have a colour for a cover to have one. */
private const val COLOURED_SHARE = 0.01

/**
 * The hue (OKLCH, whole degrees, 0 to 359) a cover's [pixels] (ARGB) name, or null when fewer than
 * a hundredth of them have a colour. Whole degrees, so that a cover can only give one of 360 hues
 * and the schemes of all of them can be tested. Call it off the main thread.
 */
fun coverHue(pixels: IntArray): Int? {
    val weight = DoubleArray(BINS)
    val x = DoubleArray(BINS)
    val y = DoubleArray(BINS)
    var coloured = 0
    for (argb in pixels) {
        val lch = Color(argb).toOklch()
        if (lch.c < COLOURED_CHROMA || lch.l < DARKEST || lch.l > LIGHTEST) continue
        coloured++
        val bin = (lch.h / BIN_DEGREES).toInt().mod(BINS)
        val radians = Math.toRadians(lch.h)
        weight[bin] += lch.c
        x[bin] += lch.c * cos(radians)
        y[bin] += lch.c * sin(radians)
    }
    if (coloured == 0 || coloured < pixels.size * COLOURED_SHARE) return null
    fun around(values: DoubleArray, bin: Int) =
        values[(bin - 1).mod(BINS)] + values[bin] + values[(bin + 1).mod(BINS)]
    val best = (0 until BINS).maxBy { around(weight, it) }
    val hue = Math.toDegrees(atan2(around(y, best), around(x, best)))
    return hue.roundToInt().mod(FULL_TURN)
}

private const val FULL_TURN = 360

/** The pixels of [cover] scaled to 112 x 112, as [coverHue] wants them. */
fun coverPixels(cover: ImageBitmap): IntArray {
    val small = cover.asAndroidBitmap().scale(SIDE, SIDE)
    return IntArray(SIDE * SIDE).also { small.getPixels(it, 0, SIDE, 0, 0, SIDE, SIDE) }
}

/**
 * The hue of [cover], with both of its schemes made, so that the screen that takes them finds them
 * ready. Call it off the main thread.
 */
fun coverHueOf(cover: ImageBitmap): Int? =
    coverHue(coverPixels(cover))?.also {
        schemeFor(it.toDouble(), dark = false)
        schemeFor(it.toDouble(), dark = true)
    }

/**
 * [content] in the colours of a cover with [hue]: the scheme [schemeFor] makes of it, light or dark
 * as the theme around it is, with the app's extra colours derived as for the own colour. Without a
 * hue (no cover, or a cover without a colour) the theme around it stays. With [animate] (after the
 * first swipe, expressive-look 15) a new hue's colours move in with the motion scheme's default
 * effects spec; before, they are simply there. Either way [content] stays where it is in the
 * composition, so a change of hue keeps its state (the pager's page, the scroll).
 */
@Composable
fun CoverTheme(hue: Int?, animate: Boolean = false, content: @Composable () -> Unit) {
    val around = MaterialTheme.colorScheme
    val aroundExtras = LocalTiggidyColors.current
    val dark = !isLighter(around.background, around.onBackground)
    val target = hue?.let { schemeFor(it.toDouble(), dark) } ?: around
    val scheme = if (animate) movingTo(target) else target
    val own = if (dark) DarkTiggidyColors else LightTiggidyColors
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalTiggidyColors provides
                if (hue == null) aroundExtras else derivedTiggidyColors(own, scheme),
            content = content,
        )
    }
}

/** [target] with the roles the song view paints moving to their new colours. */
@Composable
private fun movingTo(target: ColorScheme): ColorScheme {
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    @Composable fun moving(color: Color) = animateColorAsState(color, spec, label = "cover").value
    return target.copy(
        background = moving(target.background),
        onBackground = moving(target.onBackground),
        surface = moving(target.surface),
        onSurface = moving(target.onSurface),
        onSurfaceVariant = moving(target.onSurfaceVariant),
        primary = moving(target.primary),
        onPrimary = moving(target.onPrimary),
        primaryContainer = moving(target.primaryContainer),
        onPrimaryContainer = moving(target.onPrimaryContainer),
        secondaryContainer = moving(target.secondaryContainer),
        onSecondaryContainer = moving(target.onSecondaryContainer),
        surfaceContainerLow = moving(target.surfaceContainerLow),
        surfaceContainer = moving(target.surfaceContainer),
        surfaceContainerHigh = moving(target.surfaceContainerHigh),
        surfaceContainerHighest = moving(target.surfaceContainerHighest),
        outline = moving(target.outline),
        outlineVariant = moving(target.outlineVariant),
    )
}
