package ng.tshia.tiggidytaggidy.shell.theme

import androidx.compose.material3.ColorScheme

/** Where the app's colours come from (SPEC-app-shell, *Settings*, "Colours"). */
enum class ColourSource {
    /**
     * Violet, the scheme of the approved drawings ([LightColorScheme], [DarkColorScheme]). The name
     * is the value earlier builds stored when the choice was "the app's colours", so it keeps
     * meaning violet.
     */
    APP,

    /** Blue ([BlueLightColorScheme], [BlueDarkColorScheme]). */
    BLUE,

    /** Teal ([TealLightColorScheme], [TealDarkColorScheme]). */
    TEAL,

    /** Green ([GreenLightColorScheme], [GreenDarkColorScheme]). */
    GREEN,

    /** Orange ([OrangeLightColorScheme], [OrangeDarkColorScheme]). */
    ORANGE,

    /** Graphite, a neutral grey-blue ([GraphiteLightColorScheme], [GraphiteDarkColorScheme]). */
    GRAPHITE,

    /** The system's Material You colours, taken from the wallpaper. */
    MATERIAL_YOU;

    /** The prepared scheme of a given colour for the light or dark theme; null for Material You. */
    fun scheme(dark: Boolean): ColorScheme? =
        when (this) {
            APP -> if (dark) DarkColorScheme else LightColorScheme
            BLUE -> if (dark) BlueDarkColorScheme else BlueLightColorScheme
            TEAL -> if (dark) TealDarkColorScheme else TealLightColorScheme
            GREEN -> if (dark) GreenDarkColorScheme else GreenLightColorScheme
            ORANGE -> if (dark) OrangeDarkColorScheme else OrangeLightColorScheme
            GRAPHITE -> if (dark) GraphiteDarkColorScheme else GraphiteLightColorScheme
            MATERIAL_YOU -> null
        }

    companion object {
        /** The source before the owner chooses one: violet. */
        val DEFAULT = APP

        /** The six given colours, in the order the settings show them. */
        val GIVEN = listOf(APP, BLUE, TEAL, GREEN, ORANGE, GRAPHITE)
    }
}
