package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/**
 * The app's theme (SPEC-app-shell, *Look*): Material 3 Expressive with the expressive motion
 * scheme, light or dark as the system says ([darkTheme]), the colours of the approved drawings and
 * the platform's default font and type scale (the drawings' Roboto Flex is not bundled).
 */
@Composable
fun TiggidyTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialExpressiveTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        motionScheme = MotionScheme.expressive(),
    ) {
        CompositionLocalProvider(
            LocalTiggidyColors provides if (darkTheme) DarkTiggidyColors else LightTiggidyColors,
            content = content,
        )
    }
}
