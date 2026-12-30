package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp

/** How much of the primary colour the progress card's track takes on a dynamic scheme. */
private const val TRACK_STRENGTH = 0.35f

/**
 * The extra colours on any scheme but the violet one: [base] with the progress card's track derived
 * from the scheme (the primary colour, [TRACK_STRENGTH] strong, over the card's container), because
 * the hand-picked track was tuned to the violet scheme. The quality tints, the notice's amber and
 * "good" stay as they are. Used for the own colour and for Material You.
 */
internal fun derivedTiggidyColors(base: TiggidyColors, scheme: ColorScheme): TiggidyColors =
    base.copy(
        cardTrack =
            scheme.primary.copy(alpha = TRACK_STRENGTH).compositeOver(scheme.primaryContainer),
    )

/**
 * Material's type scale in the app's font ([family]) and without its letter spacing. The drawings
 * space letters only where a screen says so (the large titles, the small capitals); Material's
 * scale adds up to 0.5 sp to every style, which makes the small text look stretched next to them.
 */
private fun typographyIn(family: FontFamily): Typography =
    Typography().run {
        fun TextStyle.unspaced() = copy(letterSpacing = 0.sp, fontFamily = family)
        copy(
            displayLarge = displayLarge.unspaced(),
            displayMedium = displayMedium.unspaced(),
            displaySmall = displaySmall.unspaced(),
            headlineLarge = headlineLarge.unspaced(),
            headlineMedium = headlineMedium.unspaced(),
            headlineSmall = headlineSmall.unspaced(),
            titleLarge = titleLarge.unspaced(),
            titleMedium = titleMedium.unspaced(),
            titleSmall = titleSmall.unspaced(),
            bodyLarge = bodyLarge.unspaced(),
            bodyMedium = bodyMedium.unspaced(),
            bodySmall = bodySmall.unspaced(),
            labelLarge = labelLarge.unspaced(),
            labelMedium = labelMedium.unspaced(),
            labelSmall = labelSmall.unspaced(),
        )
    }

/**
 * The app's theme (SPEC-app-shell, *Look*): Material 3 Expressive with the expressive motion
 * scheme, light or dark as the system says ([darkTheme]), the colours [colours] says (the original
 * violet, the drawings' colours, by default; the system's dynamic colours for
 * [ColourSource.MATERIAL_YOU]; or the scheme [schemeFor] derives for the chosen block of the own
 * colour), and Nunito as thick as [thickness] says in Material's type scale. minSdk 36 is above the
 * dynamic colours' API 31, so they need no check.
 */
@Composable
fun TiggidyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    colours: ColourChoice = ColourChoice.DEFAULT,
    thickness: TextThickness = TextThickness.DEFAULT,
    content: @Composable () -> Unit,
) {
    val own = if (darkTheme) DarkTiggidyColors else LightTiggidyColors
    val scheme: ColorScheme
    val extra: TiggidyColors
    when (colours.source) {
        ColourSource.ORIGINAL -> {
            scheme = if (darkTheme) DarkColorScheme else LightColorScheme
            extra = own
        }
        ColourSource.MATERIAL_YOU -> {
            val context = LocalContext.current
            scheme =
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            extra = derivedTiggidyColors(own, scheme)
        }
        ColourSource.OWN -> {
            scheme = schemeFor(ColourBlocks.hue(ColourBlocks.valid(colours.block)), darkTheme)
            extra = derivedTiggidyColors(own, scheme)
        }
    }
    val typography = remember(thickness) { typographyIn(thickness.family) }
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        typography = typography,
    ) {
        CompositionLocalProvider(
            LocalTiggidyColors provides extra,
            LocalNunito provides thickness.family,
            content = content,
        )
    }
}
