package ng.tshia.tiggidytaggidy.shell.theme

/** Where the app's colours come from (SPEC-app-shell, *Settings*, "Colours"). */
enum class ColourSource {
    /** The original style: the app's violet scheme ([LightColorScheme], [DarkColorScheme]). */
    ORIGINAL,

    /** The system's Material You colours, taken from the wallpaper. */
    MATERIAL_YOU,

    /** An own colour: one of the twelve [ColourBlocks], its scheme from [schemeFor]. */
    OWN;

    companion object {
        /** The source before the owner chooses one: the original style. */
        val DEFAULT = ORIGINAL
    }
}

/**
 * What the theme needs of the colour setting: the [source] and, for [ColourSource.OWN], the [block]
 * (kept while another source is chosen, so switching back remembers it).
 */
data class ColourChoice(
    val source: ColourSource = ColourSource.DEFAULT,
    val block: Int = ColourBlocks.DEFAULT,
) {
    companion object {
        /** The choice before the owner makes one. */
        val DEFAULT = ColourChoice()
    }
}
