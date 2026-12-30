package ng.tshia.tiggidytaggidy.shell.egg

/** The acts of the Easter egg, in ms from its start (SPEC-lively-look 13). */
internal object EggTimes {
    /** The whole screen flashes at most this often: three times in a second (16). */
    const val FLASH_EVERY = 420
    const val FLASH_LASTS = 190

    const val CRASH = 1_930
    const val HACK = 3_700
    const val TYPED_LINE = 440
    const val FILL = HACK + 4 * TYPED_LINE
    const val COLLAPSE = FILL + 1_900
    const val COLLAPSED = COLLAPSE + 420
    const val FOOLED = COLLAPSED + 350
    const val FADE = FOOLED + 2_300
    const val END = FADE + 260

    /** With animations removed: how long the still picture stands, and then the ending. */
    const val STILL_HACK = 4_000
    const val STILL_END = STILL_HACK + 2_500

    /** An end by a tap counts from here on: the fifth tap is often not the last. */
    const val TAP_ENDS = 900

    /** When the whole screen flashes, and to which part it is covered at its brightest. */
    val flashes: List<Pair<Int, Float>> =
        (1..3).map { it * FLASH_EVERY to 0.92f } +
            (1..3).map { CRASH + it * FLASH_EVERY to 0.6f } +
            (1..3).map { HACK + it * FLASH_EVERY to 0.55f } +
            (1..3).map { FILL + it * FLASH_EVERY to 0.55f }

    /**
     * How far the screen is covered at [ms]: each flash comes quickly and goes, once, so that it is
     * one flash and not two.
     */
    fun flash(ms: Int): Float {
        val (start, most) = flashes.lastOrNull { it.first <= ms } ?: return 0f
        val now = (ms - start).toFloat() / FLASH_LASTS
        return when {
            now >= 1f -> 0f
            now < RISE -> most * now / RISE
            else -> most * (1f - now) / (1f - RISE)
        }
    }

    private const val RISE = 0.1f

    /** The strips that flicker faster than the screen: their number and size, in dp. */
    const val STRIPS = 6
    const val STRIP_HEIGHT = 7
    const val STRIP_WIDTH = 480
}
