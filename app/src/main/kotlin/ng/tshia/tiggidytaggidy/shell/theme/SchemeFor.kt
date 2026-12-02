package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import java.util.concurrent.ConcurrentHashMap

/*
 * The own colour's schemes (SPEC-app-shell, *Settings*, "Colours"), derived in the app from the
 * violet scheme of Colors.kt, the method the first version's six given colours were prepared with:
 *
 * 1. Every role of the violet scheme, including the secondary and tertiary roles that Colors.kt
 *    leaves at Material's baseline, is converted to OKLCH (Oklch.kt) and has its hue rotated by the
 *    difference between the target hue and the seed's (285.5), keeping lightness and chroma.
 * 2. A colour that falls outside sRGB loses chroma until it fits.
 * 3. The error roles are not rotated, and a colour without chroma stays as it is.
 * 4. Every role that has an on-role (primary, the containers, the surfaces) is moved in lightness,
 *    away from its on-role, in steps of [LIGHTNESS_STEP] until all its on-roles reach a contrast of
 *    [TARGET_CONTRAST], a margin over the 4.5:1 that the tests check.
 */

/** The hue of the violet seed (#5B4AB8) in OKLCH. */
private const val SEED_HUE = 285.5

/** The contrast every on-role is held to; ThemeTest and SchemeForTest check 4.5. */
private const val TARGET_CONTRAST = 4.6

/** How far lightness moves in one step while a pair is short of [TARGET_CONTRAST]. */
private const val LIGHTNESS_STEP = 0.004

private val cache = ConcurrentHashMap<Pair<Double, Boolean>, ColorScheme>()

/**
 * The scheme of an own colour with the OKLCH [hue] (degrees) for the light or [dark] theme, derived
 * from the violet scheme as described above. Pure and deterministic; results are cached per hue and
 * theme.
 */
fun schemeFor(hue: Double, dark: Boolean): ColorScheme =
    cache.getOrPut(hue.mod(360.0) to dark) {
        val base = if (dark) DarkColorScheme else LightColorScheme
        settle(rotate(base, hue.mod(360.0) - SEED_HUE))
    }

/** [color] with its hue turned by [delta] degrees and brought back into sRGB. */
private fun rotated(color: Color, delta: Double): Color {
    val lch = color.toOklch()
    if (lch.c < 1e-4) return color
    return fromOklch(lch.l, lch.c, (lch.h + delta).mod(360.0)).copy(alpha = color.alpha)
}

private fun rotate(s: ColorScheme, delta: Double): ColorScheme {
    fun r(color: Color) = rotated(color, delta)
    return s.copy(
        primary = r(s.primary),
        onPrimary = r(s.onPrimary),
        primaryContainer = r(s.primaryContainer),
        onPrimaryContainer = r(s.onPrimaryContainer),
        inversePrimary = r(s.inversePrimary),
        secondary = r(s.secondary),
        onSecondary = r(s.onSecondary),
        secondaryContainer = r(s.secondaryContainer),
        onSecondaryContainer = r(s.onSecondaryContainer),
        tertiary = r(s.tertiary),
        onTertiary = r(s.onTertiary),
        tertiaryContainer = r(s.tertiaryContainer),
        onTertiaryContainer = r(s.onTertiaryContainer),
        background = r(s.background),
        onBackground = r(s.onBackground),
        surface = r(s.surface),
        onSurface = r(s.onSurface),
        surfaceVariant = r(s.surfaceVariant),
        onSurfaceVariant = r(s.onSurfaceVariant),
        surfaceTint = r(s.surfaceTint),
        inverseSurface = r(s.inverseSurface),
        inverseOnSurface = r(s.inverseOnSurface),
        outline = r(s.outline),
        outlineVariant = r(s.outlineVariant),
        scrim = r(s.scrim),
        surfaceBright = r(s.surfaceBright),
        surfaceDim = r(s.surfaceDim),
        surfaceContainer = r(s.surfaceContainer),
        surfaceContainerHigh = r(s.surfaceContainerHigh),
        surfaceContainerHighest = r(s.surfaceContainerHighest),
        surfaceContainerLow = r(s.surfaceContainerLow),
        surfaceContainerLowest = r(s.surfaceContainerLowest),
        primaryFixed = r(s.primaryFixed),
        primaryFixedDim = r(s.primaryFixedDim),
        onPrimaryFixed = r(s.onPrimaryFixed),
        onPrimaryFixedVariant = r(s.onPrimaryFixedVariant),
        secondaryFixed = r(s.secondaryFixed),
        secondaryFixedDim = r(s.secondaryFixedDim),
        onSecondaryFixed = r(s.onSecondaryFixed),
        onSecondaryFixedVariant = r(s.onSecondaryFixedVariant),
        tertiaryFixed = r(s.tertiaryFixed),
        tertiaryFixedDim = r(s.tertiaryFixedDim),
        onTertiaryFixed = r(s.onTertiaryFixed),
        onTertiaryFixedVariant = r(s.onTertiaryFixedVariant),
    )
}

/**
 * [role] moved in lightness, away from [ons] , until every one of them has a contrast of
 * [TARGET_CONTRAST] with it (or lightness runs out).
 */
private fun settled(role: Color, ons: List<Color>): Color {
    if (ons.all { contrastRatio(it, role) >= TARGET_CONTRAST }) return role
    val lch = role.toOklch()
    val step = if (isLighter(ons.first(), role)) -LIGHTNESS_STEP else LIGHTNESS_STEP
    var l = lch.l
    var color = role
    while (ons.any { contrastRatio(it, color) < TARGET_CONTRAST } && l + step in 0.0..1.0) {
        l += step
        color = fromOklch(l, lch.c, lch.h)
    }
    return color.copy(alpha = role.alpha)
}

private fun settle(s: ColorScheme): ColorScheme =
    s.copy(
        primary = settled(s.primary, listOf(s.onPrimary)),
        primaryContainer = settled(s.primaryContainer, listOf(s.onPrimaryContainer)),
        secondary = settled(s.secondary, listOf(s.onSecondary)),
        secondaryContainer = settled(s.secondaryContainer, listOf(s.onSecondaryContainer)),
        tertiary = settled(s.tertiary, listOf(s.onTertiary)),
        tertiaryContainer = settled(s.tertiaryContainer, listOf(s.onTertiaryContainer)),
        background = settled(s.background, listOf(s.onBackground)),
        surface = settled(s.surface, listOf(s.onSurface, s.onSurfaceVariant)),
        surfaceContainer = settled(s.surfaceContainer, listOf(s.onSurface, s.onSurfaceVariant)),
        surfaceContainerHigh =
            settled(s.surfaceContainerHigh, listOf(s.onSurface, s.onSurfaceVariant)),
    )
