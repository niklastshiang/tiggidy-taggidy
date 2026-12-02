package ng.tshia.tiggidytaggidy.shell.theme

/** Where the app's colours come from (SPEC-app-shell, *Settings*, "Colours"). */
enum class ColourSource {
    /** The fixed scheme of the approved drawings ([LightColorScheme], [DarkColorScheme]). */
    APP,

    /** The system's Material You colours, taken from the wallpaper. */
    MATERIAL_YOU;

    companion object {
        /** The source before the owner chooses one. */
        val DEFAULT = APP
    }
}
