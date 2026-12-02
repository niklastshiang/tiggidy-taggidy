package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext

/** How much of the primary colour the progress card's track takes on a dynamic scheme. */
private const val TRACK_STRENGTH = 0.35f

/**
 * The extra colours on a dynamic [scheme]: [base] with the progress card's track derived from the
 * scheme (the primary colour, [TRACK_STRENGTH] strong, over the card's container), because the
 * hand-picked track was tuned to the app's own scheme. The quality tints, the notice's amber and
 * "good" stay as they are.
 */
internal fun dynamicTiggidyColors(base: TiggidyColors, scheme: ColorScheme): TiggidyColors =
    base.copy(
        cardTrack =
            scheme.primary.copy(alpha = TRACK_STRENGTH).compositeOver(scheme.primaryContainer),
    )

/**
 * The app's theme (SPEC-app-shell, *Look*): Material 3 Expressive with the expressive motion
 * scheme, light or dark as the system says ([darkTheme]), the colours of the approved drawings or,
 * when [colours] says [ColourSource.MATERIAL_YOU], the system's dynamic colours, and the platform's
 * default font and type scale (the drawings' Roboto Flex is not bundled). minSdk 36 is above the
 * dynamic colours' API 31, so they need no check.
 */
@Composable
fun TiggidyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    colours: ColourSource = ColourSource.DEFAULT,
    content: @Composable () -> Unit,
) {
    val own = if (darkTheme) DarkTiggidyColors else LightTiggidyColors
    val scheme: ColorScheme
    val extra: TiggidyColors
    when (colours) {
        ColourSource.APP -> {
            scheme = if (darkTheme) DarkColorScheme else LightColorScheme
            extra = own
        }
        ColourSource.MATERIAL_YOU -> {
            val context = LocalContext.current
            scheme =
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            extra = dynamicTiggidyColors(own, scheme)
        }
    }
    MaterialExpressiveTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive()) {
        CompositionLocalProvider(LocalTiggidyColors provides extra, content = content)
    }
}
