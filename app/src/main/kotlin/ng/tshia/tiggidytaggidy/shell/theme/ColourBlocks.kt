package ng.tshia.tiggidytaggidy.shell.theme

/**
 * The twelve fixed hues of the own colour (SPEC-app-shell, *Settings*, "Colours"): every 30 degrees
 * around the OKLCH colour circle, starting at 15.5 so that the app's violet (hue 285.5) is block 9
 * exactly. In order they are red, orange, amber, olive, green, mint, teal, cyan, blue, violet,
 * purple and pink (the names are in `SettingsTexts`).
 */
object ColourBlocks {
    /** How many blocks there are. */
    const val COUNT = 12

    /** The distance between two neighbouring blocks, in degrees. */
    const val STEP = 30.0

    /** The hue of block 0. */
    const val FIRST_HUE = 15.5

    /** The block of the app's violet. */
    const val VIOLET = 9

    /**
     * The block shown before the owner picks one: violet, so "Own colour" starts at the original.
     */
    const val DEFAULT = VIOLET

    /** The OKLCH hue of [block] in degrees. */
    fun hue(block: Int): Double = (FIRST_HUE + STEP * block).mod(360.0)

    /**
     * The block nearest to [hue] on the colour circle; the earlier one when two are equally near.
     */
    fun nearest(hue: Double): Int = (0 until COUNT).minBy { hueDistance(hue(it), hue.mod(360.0)) }

    /** [block] brought into the range of the blocks. */
    fun valid(block: Int): Int = block.coerceIn(0, COUNT - 1)
}
