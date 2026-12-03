package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The colour schemes of the approved drawings (`docs/drawings`, the `pal(d)` objects of every
 * screen), a fixed scheme from the seed `#5B4AB8`, not dynamic colour. Roles the drawings do not
 * use keep Material's defaults.
 */
val LightColorScheme: ColorScheme =
    lightColorScheme(
        primary = Color(0xFF5B4AB8),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE4DFFF),
        onPrimaryContainer = Color(0xFF2A1C85),
        // The progress track of the scan and the settings.
        secondaryContainer = Color(0xFFD5CFF0),
        onSecondaryContainer = Color(0xFF1C1B21),
        background = Color(0xFFFCF8FF),
        onBackground = Color(0xFF1C1B21),
        surface = Color(0xFFFCF8FF),
        onSurface = Color(0xFF1C1B21),
        onSurfaceVariant = Color(0xFF48464F),
        surfaceContainer = Color(0xFFF0ECF9),
        surfaceContainerHigh = Color(0xFFE5E0EE),
        outline = Color(0xFF79767F),
        outlineVariant = Color(0xFFC9C5D0),
        error = Color(0xFFBA1A1A),
    )

/** The dark counterpart of [LightColorScheme]. */
val DarkColorScheme: ColorScheme =
    darkColorScheme(
        primary = Color(0xFFC6BFFF),
        onPrimary = Color(0xFF2D1F88),
        primaryContainer = Color(0xFF44399F),
        onPrimaryContainer = Color(0xFFE4DFFF),
        secondaryContainer = Color(0xFF48464F),
        onSecondaryContainer = Color(0xFFE5E1E9),
        background = Color(0xFF141318),
        onBackground = Color(0xFFE5E1E9),
        surface = Color(0xFF141318),
        onSurface = Color(0xFFE5E1E9),
        onSurfaceVariant = Color(0xFFC9C5D0),
        surfaceContainer = Color(0xFF201F25),
        surfaceContainerHigh = Color(0xFF2B292F),
        outline = Color(0xFF938F99),
        outlineVariant = Color(0xFF48464F),
        error = Color(0xFFFFB4AB),
    )

/**
 * The colours the drawings use that Material has no role for: the notice's amber container, the
 * quality card's three soft tints with their text colours, the "good" green, and the track of the
 * progress card on the list.
 */
data class TiggidyColors(
    /** The notice's container and the text on it. */
    val noticeContainer: Color,
    val onNoticeContainer: Color,
    /** The quality card when the song is good, with the colour of its word. */
    val goodContainer: Color,
    val onGoodContainer: Color,
    /** The quality card when the song is acceptable (yellow). */
    val okContainer: Color,
    val onOkContainer: Color,
    /** The quality card when the song is low (red). */
    val lowContainer: Color,
    val onLowContainer: Color,
    /** A requirement or an item that is fine: the green of a met step. */
    val good: Color,
    /** The track of the progress bar inside the list's progress card. */
    val cardTrack: Color,
    /** A missing item of the bar among a song's tags (SPEC-expressive-look, 19). */
    val gapContainer: Color,
    val onGapContainer: Color,
)

/** The extra colours for the light theme. */
val LightTiggidyColors =
    TiggidyColors(
        noticeContainer = Color(0xFFFFDFA0),
        onNoticeContainer = Color(0xFF3F2E00),
        goodContainer = Color(0xFFDDF1E2),
        onGoodContainer = Color(0xFF1B6E3C),
        okContainer = Color(0xFFFBEFC9),
        onOkContainer = Color(0xFF6B4F00),
        lowContainer = Color(0xFFFBE3DF),
        onLowContainer = Color(0xFFA3261C),
        good = Color(0xFF1B6E3C),
        cardTrack = Color(0xFFBDB4F2),
        gapContainer = Color(0xFFF8E7BE),
        onGapContainer = Color(0xFF3C2F00),
    )

/** The extra colours for the dark theme. */
val DarkTiggidyColors =
    TiggidyColors(
        noticeContainer = Color(0xFF5A4300),
        onNoticeContainer = Color(0xFFFFDFA0),
        goodContainer = Color(0xFF1E3527),
        onGoodContainer = Color(0xFF86D6A0),
        okContainer = Color(0xFF3A3015),
        onOkContainer = Color(0xFFEBC76A),
        lowContainer = Color(0xFF40221F),
        onLowContainer = Color(0xFFFFB4AB),
        good = Color(0xFF86D6A0),
        cardTrack = Color(0xFF6A60C0),
        gapContainer = Color(0xFF4A3A1C),
        onGapContainer = Color(0xFFF5DFA6),
    )

/** The extra colours of the current theme; read them as `LocalTiggidyColors.current`. */
val LocalTiggidyColors = staticCompositionLocalOf { LightTiggidyColors }
