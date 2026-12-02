package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/*
 * The five given colour schemes besides the violet one in Colors.kt (SPEC-app-shell, *Settings*,
 * "Colours"). Prepared once, outside the app, by a throwaway tool; nothing derives a scheme at
 * run time and no library is involved.
 *
 * Method: every colour of the violet scheme (Colors.kt, seed #5B4AB8, OKLCH hue 285.5), plus the
 * secondary and tertiary roles of Material's baseline scheme that Colors.kt leaves at their
 * defaults, was converted to OKLCH (Ottosson, 2020) and had its hue rotated by the difference
 * between the target hue and the seed's hue, keeping lightness and chroma. Target hues: blue 255,
 * teal 195, green 145, orange 50 and graphite 250 (with chroma scaled to 0.18, so the scheme is a
 * grey with a cool tint). A colour that falls outside sRGB loses chroma until it fits; the
 * error roles are not rotated. Last, every role with an on-role (primary, the containers, the
 * surfaces) was moved in lightness in steps of 0.004 until the pair reaches a WCAG contrast of
 * 4.6:1, a margin over the 4.5:1 that ThemeTest checks. Result: 8-bit sRGB hex.
 */

/** The blue scheme for the light theme. */
val BlueLightColorScheme: ColorScheme =
    lightColorScheme(
        primary = Color(0xFF005EB8),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD6E4FF),
        onPrimaryContainer = Color(0xFF01375F),
        secondary = Color(0xFF575F74),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFC5D5F3),
        onSecondaryContainer = Color(0xFF191C22),
        tertiary = Color(0xFF735472),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFF5DAF4),
        onTertiaryContainer = Color(0xFF2B132A),
        background = Color(0xFFF9F9FF),
        onBackground = Color(0xFF191C22),
        surface = Color(0xFFF9F9FF),
        onSurface = Color(0xFF191C22),
        onSurfaceVariant = Color(0xFF444850),
        surfaceContainer = Color(0xFFEAEEFB),
        surfaceContainerHigh = Color(0xFFDEE2F0),
        outline = Color(0xFF747880),
        outlineVariant = Color(0xFFC3C7D2),
        error = Color(0xFFBA1A1A),
    )

/** The blue scheme for the dark theme. */
val BlueDarkColorScheme: ColorScheme =
    darkColorScheme(
        primary = Color(0xFFA8CAFF),
        onPrimary = Color(0xFF013964),
        primaryContainer = Color(0xFF004E8D),
        onPrimaryContainer = Color(0xFFD6E4FF),
        secondary = Color(0xFFBFC6E1),
        onSecondary = Color(0xFF293044),
        secondaryContainer = Color(0xFF444850),
        onSecondaryContainer = Color(0xFFE1E2EB),
        tertiary = Color(0xFFE3BBDF),
        onTertiary = Color(0xFF412741),
        tertiaryContainer = Color(0xFF5B3D59),
        onTertiaryContainer = Color(0xFFF5DAF4),
        background = Color(0xFF121418),
        onBackground = Color(0xFFE1E2EB),
        surface = Color(0xFF121418),
        onSurface = Color(0xFFE1E2EB),
        onSurfaceVariant = Color(0xFFC3C7D2),
        surfaceContainer = Color(0xFF1D2026),
        surfaceContainerHigh = Color(0xFF282A30),
        outline = Color(0xFF8E919B),
        outlineVariant = Color(0xFF444850),
        error = Color(0xFFFFB4AB),
    )

/** The teal scheme for the light theme. */
val TealLightColorScheme: ColorScheme =
    lightColorScheme(
        primary = Color(0xFF036E6E),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFC3EDF0),
        onPrimaryContainer = Color(0xFF013E3A),
        secondary = Color(0xFF47656A),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFB2DEE2),
        onSecondaryContainer = Color(0xFF161E1E),
        tertiary = Color(0xFF525F83),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFD9E4FE),
        onTertiaryContainer = Color(0xFF131C37),
        background = Color(0xFFF3FCFF),
        onBackground = Color(0xFF161E1E),
        surface = Color(0xFFF3FCFF),
        onSurface = Color(0xFF161E1E),
        onSurfaceVariant = Color(0xFF3E4A4B),
        surfaceContainer = Color(0xFFE2F2F5),
        surfaceContainerHigh = Color(0xFFD5E7EA),
        outline = Color(0xFF6F7A7C),
        outlineVariant = Color(0xFFBCCACD),
        error = Color(0xFFBA1A1A),
    )

/** The teal scheme for the dark theme. */
val TealDarkColorScheme: ColorScheme =
    darkColorScheme(
        primary = Color(0xFF7DDADE),
        onPrimary = Color(0xFF00413D),
        primaryContainer = Color(0xFF015957),
        onPrimaryContainer = Color(0xFFC3EDF0),
        secondary = Color(0xFFADCED6),
        onSecondary = Color(0xFF19363A),
        secondaryContainer = Color(0xFF3E4A4B),
        onSecondaryContainer = Color(0xFFDBE5E8),
        tertiary = Color(0xFFB8C8F6),
        onTertiary = Color(0xFF25314F),
        tertiaryContainer = Color(0xFF3B4769),
        onTertiaryContainer = Color(0xFFD9E4FE),
        background = Color(0xFF0F1516),
        onBackground = Color(0xFFDBE5E8),
        surface = Color(0xFF0F1516),
        onSurface = Color(0xFFDBE5E8),
        onSurfaceVariant = Color(0xFFBCCACD),
        surfaceContainer = Color(0xFF1A2222),
        surfaceContainerHigh = Color(0xFF242C2D),
        outline = Color(0xFF879497),
        outlineVariant = Color(0xFF3E4A4B),
        error = Color(0xFFFFB4AB),
    )

/** The green scheme for the light theme. */
val GreenLightColorScheme: ColorScheme =
    lightColorScheme(
        primary = Color(0xFF02751D),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFCFEDD6),
        onPrimaryContainer = Color(0xFF154000),
        secondary = Color(0xFF4E6658),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFBEDDC6),
        onSecondaryContainer = Color(0xFF181E19),
        tertiary = Color(0xFF346977),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFC3ECF8),
        onTertiaryContainer = Color(0xFF00222A),
        background = Color(0xFFF4FCF9),
        onBackground = Color(0xFF181E19),
        surface = Color(0xFFF4FCF9),
        onSurface = Color(0xFF181E19),
        onSurfaceVariant = Color(0xFF414A44),
        surfaceContainer = Color(0xFFE5F2EA),
        surfaceContainerHigh = Color(0xFFD8E7DF),
        outline = Color(0xFF717A75),
        outlineVariant = Color(0xFFBFCBC4),
        error = Color(0xFFBA1A1A),
    )

/** The green scheme for the dark theme. */
val GreenDarkColorScheme: ColorScheme =
    darkColorScheme(
        primary = Color(0xFFA0D9A8),
        onPrimary = Color(0xFF154300),
        primaryContainer = Color(0xFF0D5E01),
        onPrimaryContainer = Color(0xFFCFEDD6),
        secondary = Color(0xFFB3CFC0),
        onSecondary = Color(0xFF21372A),
        secondaryContainer = Color(0xFF414A44),
        onSecondaryContainer = Color(0xFFDCE6E1),
        tertiary = Color(0xFF98D4E7),
        onTertiary = Color(0xFF013945),
        tertiaryContainer = Color(0xFF1C505E),
        onTertiaryContainer = Color(0xFFC3ECF8),
        background = Color(0xFF101512),
        onBackground = Color(0xFFDCE6E1),
        surface = Color(0xFF101512),
        onSurface = Color(0xFFDCE6E1),
        onSurfaceVariant = Color(0xFFBFCBC4),
        surfaceContainer = Color(0xFF1C221D),
        surfaceContainerHigh = Color(0xFF262C28),
        outline = Color(0xFF89948E),
        outlineVariant = Color(0xFF414A44),
        error = Color(0xFFFFB4AB),
    )

/** The orange scheme for the light theme. */
val OrangeLightColorScheme: ColorScheme =
    lightColorScheme(
        primary = Color(0xFF974501),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFBDDC8),
        onPrimaryContainer = Color(0xFF5B1F01),
        secondary = Color(0xFF6E5B4A),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFECCDB7),
        onSecondaryContainer = Color(0xFF201B17),
        tertiary = Color(0xFF5A663F),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFDEE9C8),
        onTertiaryContainer = Color(0xFF192101),
        background = Color(0xFFFEF9F2),
        onBackground = Color(0xFF201B17),
        surface = Color(0xFFFEF9F2),
        onSurface = Color(0xFF201B17),
        onSurfaceVariant = Color(0xFF4E463F),
        surfaceContainer = Color(0xFFF7ECE2),
        surfaceContainerHigh = Color(0xFFECE1D6),
        outline = Color(0xFF7E766F),
        outlineVariant = Color(0xFFCFC6BD),
        error = Color(0xFFBA1A1A),
    )

/** The orange scheme for the dark theme. */
val OrangeDarkColorScheme: ColorScheme =
    darkColorScheme(
        primary = Color(0xFFF7B991),
        onPrimary = Color(0xFF5F2101),
        primaryContainer = Color(0xFF7E3300),
        onPrimaryContainer = Color(0xFFFBDDC8),
        secondary = Color(0xFFD8C3AE),
        onSecondary = Color(0xFF3E2D1D),
        secondaryContainer = Color(0xFF4E463F),
        onSecondaryContainer = Color(0xFFE8E2DB),
        tertiary = Color(0xFFC0D1A2),
        onTertiary = Color(0xFF2D3713),
        tertiaryContainer = Color(0xFF424E29),
        onTertiaryContainer = Color(0xFFDEE9C8),
        background = Color(0xFF17130F),
        onBackground = Color(0xFFE8E2DB),
        surface = Color(0xFF17130F),
        onSurface = Color(0xFFE8E2DB),
        onSurfaceVariant = Color(0xFFCFC6BD),
        surfaceContainer = Color(0xFF241F1B),
        surfaceContainerHigh = Color(0xFF2E2925),
        outline = Color(0xFF989087),
        outlineVariant = Color(0xFF4E463F),
        error = Color(0xFFFFB4AB),
    )

/** The graphite scheme for the light theme. */
val GraphiteLightColorScheme: ColorScheme =
    lightColorScheme(
        primary = Color(0xFF536271),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE0E4E9),
        onPrimaryContainer = Color(0xFF283743),
        secondary = Color(0xFF5D5F63),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD1D4DA),
        onSecondaryContainer = Color(0xFF1B1C1D),
        tertiary = Color(0xFF645F64),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFE7E2E7),
        onTertiaryContainer = Color(0xFF201C20),
        background = Color(0xFFF9FAFB),
        onBackground = Color(0xFF1B1C1D),
        surface = Color(0xFFF9FAFB),
        onSurface = Color(0xFF1B1C1D),
        onSurfaceVariant = Color(0xFF474749),
        surfaceContainer = Color(0xFFEDEEF1),
        surfaceContainerHigh = Color(0xFFE2E3E5),
        outline = Color(0xFF777879),
        outlineVariant = Color(0xFFC6C7C9),
        error = Color(0xFFBA1A1A),
    )

/** The graphite scheme for the dark theme. */
val GraphiteDarkColorScheme: ColorScheme =
    darkColorScheme(
        primary = Color(0xFFC1C9D3),
        onPrimary = Color(0xFF2A3946),
        primaryContainer = Color(0xFF414F5C),
        onPrimaryContainer = Color(0xFFE0E4E9),
        secondary = Color(0xFFC5C7CC),
        onSecondary = Color(0xFF2F3134),
        secondaryContainer = Color(0xFF474749),
        onSecondaryContainer = Color(0xFFE2E3E4),
        tertiary = Color(0xFFCDC7CE),
        onTertiary = Color(0xFF353035),
        tertiaryContainer = Color(0xFF4C474C),
        onTertiaryContainer = Color(0xFFE7E2E7),
        background = Color(0xFF131415),
        onBackground = Color(0xFFE2E3E4),
        surface = Color(0xFF131415),
        onSurface = Color(0xFFE2E3E4),
        onSurfaceVariant = Color(0xFFC6C7C9),
        surfaceContainer = Color(0xFF1F2021),
        surfaceContainerHigh = Color(0xFF2A2A2B),
        outline = Color(0xFF909193),
        outlineVariant = Color(0xFF474749),
        error = Color(0xFFFFB4AB),
    )
