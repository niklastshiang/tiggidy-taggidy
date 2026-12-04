package ng.tshia.tiggidytaggidy.spike.colours

import android.graphics.Bitmap
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.palette.graphics.Palette
import com.materialkolor.dynamiccolor.DynamicScheme
import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.scheme.SchemeFidelity
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.score.Score
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import ng.tshia.tiggidytaggidy.shell.theme.DarkColorScheme
import ng.tshia.tiggidytaggidy.shell.theme.DarkTiggidyColors
import ng.tshia.tiggidytaggidy.shell.theme.LightColorScheme
import ng.tshia.tiggidytaggidy.shell.theme.LightTiggidyColors
import ng.tshia.tiggidytaggidy.shell.theme.contrastRatio
import ng.tshia.tiggidytaggidy.shell.theme.schemeFor
import ng.tshia.tiggidytaggidy.shell.theme.toOklch

/** The side every way looks at the cover with: small enough to be quick, enough for its colours. */
const val SIDE = 112

/** The roles the song view uses, as ARGB, by name. */
typealias Roles = Map<String, Int>

/** What a way made of one cover: the colour it took from it (null: none), and the two schemes. */
class Outcome(val seed: Int?, val light: Roles, val dark: Roles)

/** One way from a cover to the song view's colours. */
class Way(val id: String, val name: String, val make: (Bitmap) -> Outcome)

private fun small(cover: Bitmap): Bitmap = Bitmap.createScaledBitmap(cover, SIDE, SIDE, true)

fun pixels(cover: Bitmap): IntArray {
    val small = small(cover)
    return IntArray(SIDE * SIDE).also { small.getPixels(it, 0, SIDE, 0, 0, SIDE, SIDE) }
}

/** The roles of one of the app's schemes. */
fun rolesOf(s: ColorScheme): Roles = roles(s)

private fun roles(s: ColorScheme): Roles =
    mapOf(
        "primary" to s.primary,
        "onPrimary" to s.onPrimary,
        "primaryContainer" to s.primaryContainer,
        "onPrimaryContainer" to s.onPrimaryContainer,
        "secondaryContainer" to s.secondaryContainer,
        "onSecondaryContainer" to s.onSecondaryContainer,
        "background" to s.background,
        "onBackground" to s.onBackground,
        "surface" to s.surface,
        "onSurface" to s.onSurface,
        "onSurfaceVariant" to s.onSurfaceVariant,
        "surfaceContainer" to s.surfaceContainer,
        "surfaceContainerHigh" to s.surfaceContainerHigh,
        "outline" to s.outline,
        "error" to s.error,
    )
        .mapValues { it.value.toArgb() }

private fun roles(s: DynamicScheme): Roles =
    mapOf(
        "primary" to s.primary,
        "onPrimary" to s.onPrimary,
        "primaryContainer" to s.primaryContainer,
        "onPrimaryContainer" to s.onPrimaryContainer,
        "secondaryContainer" to s.secondaryContainer,
        "onSecondaryContainer" to s.onSecondaryContainer,
        "background" to s.background,
        "onBackground" to s.onBackground,
        "surface" to s.surface,
        "onSurface" to s.onSurface,
        "onSurfaceVariant" to s.onSurfaceVariant,
        "surfaceContainer" to s.surfaceContainer,
        "surfaceContainerHigh" to s.surfaceContainerHigh,
        "outline" to s.outline,
        "error" to s.error,
    )

/** The app's own scheme, used when a way finds no colour in the cover. */
private val appOutcome = Outcome(null, roles(LightColorScheme), roles(DarkColorScheme))

/** The app's scheme turned to the hue of [seed] (`schemeFor`), the tones of our own. */
private fun ownTones(seed: Int?): Outcome {
    if (seed == null) return appOutcome
    val hue = Color(seed).toOklch().h
    return Outcome(seed, roles(schemeFor(hue, dark = false)), roles(schemeFor(hue, dark = true)))
}

/** (a) Google's material-color-utilities: its quantiser, its score, one of its schemes. */
private fun mcu(cover: Bitmap, scheme: (Hct, Boolean) -> DynamicScheme): Outcome {
    val seed = Score.score(QuantizerCelebi.quantize(pixels(cover), MCU_COLOURS)).first()
    val hct = Hct.fromInt(seed)
    return Outcome(seed, roles(scheme(hct, false)), roles(scheme(hct, true)))
}

private const val MCU_COLOURS = 128

/** Below this OKLCH chroma a colour is too grey to name a hue. */
const val GREY = 0.04

/** (b) androidx.palette: its vibrant swatch, else its dominant one; then the tones of our own. */
private fun palette(cover: Bitmap): Outcome {
    val made = Palette.from(small(cover)).generate()
    val swatch = made.vibrantSwatch ?: made.dominantSwatch
    val seed = swatch?.rgb?.takeIf { Color(it).toOklch().c >= GREY }
    return ownTones(seed)
}

private const val BINS = 36
private const val DARKEST = 0.18
private const val LIGHTEST = 0.96

/** The share of the cover's pixels that must have a colour for the cover to have one. */
const val COLOURED_SHARE = 0.03

/**
 * (c) A quantiser of our own: every pixel that has a colour (not grey, not nearly black or white)
 * votes for its hue with its chroma, in 36 bins of 10 degrees; the bins are smoothed with their
 * neighbours, and the winner's hue is the weighted mean of the votes in it and beside it. A cover
 * with too few coloured pixels has no colour.
 */
fun ownSeed(pixels: IntArray): Int? {
    val weight = DoubleArray(BINS)
    val x = DoubleArray(BINS)
    val y = DoubleArray(BINS)
    val lightness = DoubleArray(BINS)
    val chroma = DoubleArray(BINS)
    var coloured = 0
    for (argb in pixels) {
        val lch = Color(argb).toOklch()
        if (lch.c < GREY || lch.l < DARKEST || lch.l > LIGHTEST) continue
        coloured++
        val bin = (lch.h / (360.0 / BINS)).toInt().mod(BINS)
        val radians = Math.toRadians(lch.h)
        weight[bin] += lch.c
        x[bin] += lch.c * cos(radians)
        y[bin] += lch.c * sin(radians)
        lightness[bin] += lch.c * lch.l
        chroma[bin] += lch.c * lch.c
    }
    if (coloured < pixels.size * COLOURED_SHARE) return null
    fun around(values: DoubleArray, bin: Int) =
        values[(bin - 1).mod(BINS)] + values[bin] + values[(bin + 1).mod(BINS)]
    val best = (0 until BINS).maxBy { around(weight, it) }
    val total = around(weight, best)
    val hue = Math.toDegrees(atan2(around(y, best), around(x, best))).mod(360.0)
    return ng.tshia.tiggidytaggidy.shell.theme
        .fromOklch(around(lightness, best) / total, around(chroma, best) / total, hue)
        .toArgb()
}

/** The ways compared (SPEC-expressive-look, choice 2); (a) in two of its schemes. */
val ways: List<Way> =
    listOf(
        Way("a1", "(a) material-color-utilities, tonal spot") { cover ->
            mcu(cover) { seed, dark -> SchemeTonalSpot(seed, dark, 0.0) }
        },
        Way("a2", "(a) material-color-utilities, fidelity") { cover ->
            mcu(cover) { seed, dark -> SchemeFidelity(seed, dark, 0.0) }
        },
        Way("b", "(b) androidx.palette, the app's own tones", ::palette),
        Way("c", "(c) a quantiser of our own, the app's own tones") { cover ->
            ownTones(ownSeed(pixels(cover)))
        },
    )

/** A pair of roles that carries text in the song view; [own] when Material does not pair them. */
class TextPair(val text: String, val on: String, val own: Boolean = false)

/** The pairs the app's own contrast tests hold to 4.5 (SchemeForTest), as far as the view has them. */
val textPairs: List<TextPair> =
    listOf(
        TextPair("onPrimary", "primary"),
        TextPair("onPrimaryContainer", "primaryContainer"),
        TextPair("onSecondaryContainer", "secondaryContainer"),
        TextPair("onBackground", "background"),
        TextPair("onSurface", "surface"),
        TextPair("onSurface", "surfaceContainer"),
        TextPair("onSurface", "surfaceContainerHigh"),
        TextPair("onSurfaceVariant", "surface"),
        TextPair("onSurfaceVariant", "surfaceContainer"),
        TextPair("onSurfaceVariant", "surfaceContainerHigh"),
        // The louder look's own: the lyrics card, the large titles, the gap and "good".
        TextPair("error", "primaryContainer", own = true),
        TextPair("onSurface", "primaryContainer", own = true),
        TextPair("onSurfaceVariant", "primaryContainer", own = true),
        TextPair("good", "primaryContainer", own = true),
        TextPair("primary", "background", own = true),
        TextPair("primary", "surfaceContainer", own = true),
    )

const val ENOUGH = 4.5

/** The contrast of every pair of [textPairs] in [roles]; "good" is the app's fixed green. */
fun contrasts(roles: Roles, dark: Boolean): List<Pair<TextPair, Double>> {
    val good = (if (dark) DarkTiggidyColors else LightTiggidyColors).good.toArgb()
    val all = roles + ("good" to good)
    return textPairs.map { pair ->
        pair to contrastRatio(Color(all.getValue(pair.text)), Color(all.getValue(pair.on)))
    }
}
