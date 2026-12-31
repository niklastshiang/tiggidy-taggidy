package ng.tshia.tiggidytaggidy.shell.wrapup

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import kotlin.math.pow

/**
 * The time of the pages (SPEC-wrap-up 10): how long the page on screen has been there and how long
 * the Wrap-Up has been open, in ms, both standing still while the time is stopped. Without [moves]
 * everything is where its movement ends, and nothing goes on. It is read in draw and layer blocks,
 * so that a frame draws anew without composing anew.
 */
@Stable
internal class StoryClock(val moves: Boolean) {
    /** How long the page has been on screen. */
    var onPage by mutableLongStateOf(0L)
        private set

    /** How long the page on screen stays (SPEC-did-you-know 9). */
    var stays by mutableLongStateOf(PAGE_MS)

    private var ever by mutableLongStateOf(0L)

    /** [ms] have gone by; a long gap (the app was away) is not made up for. */
    fun tick(ms: Long) {
        val passed = ms.coerceIn(0, LONGEST_FRAME_MS)
        onPage += passed
        ever += passed
    }

    /** Another page is on screen. */
    fun turned() {
        onPage = 0
    }

    /** Whether the page has been there long enough for the next one. */
    val over: Boolean
        get() = onPage >= PAGE_MS

    /** How much of the page's time is over, 0 to 1. */
    val share: Float
        get() = (onPage.toFloat() / PAGE_MS).coerceIn(0f, 1f)

    /** How far a movement of [duration] ms is that begins [delay] ms after the page came. */
    fun since(delay: Int, duration: Int): Float =
        if (moves) ((onPage - delay).toFloat() / duration).coerceIn(0f, 1f) else 1f

    /** How far the [index]th thing on the page has come in, a little beyond 1 before it rests. */
    fun entered(index: Int, step: Int = STEP_MS, duration: Int = ENTER_MS): Float =
        overshoot(since(index * step, duration))

    /** Where a movement around in [period] ms is, 0 to 1; [later] ms behind others. */
    fun round(period: Int, later: Int = 0): Float =
        if (moves) Math.floorMod(ever - later, period.toLong()).toFloat() / period else 0f

    /** There and back in [period] ms, softly at both ends: 0 to 1; the middle at rest. */
    fun sway(period: Int, later: Int = 0): Float {
        if (!moves) return HALF
        val turn = round(period, later) * 2 * Math.PI
        return (HALF - HALF * kotlin.math.cos(turn)).toFloat()
    }

    /** The number [n] while it is counted up. */
    fun count(n: Int): Int = (n * (1 - (1 - since(0, COUNT_MS)).pow(FAST_FIRST))).toInt()

    companion object {
        /** How long a page stays. */
        const val PAGE_MS = 8_000L

        /** The same with a fact to read. */
        const val FACT_PAGE_MS = 12_000L
        private const val LONGEST_FRAME_MS = 100L
        private const val STEP_MS = 90
        private const val ENTER_MS = 700
        private const val COUNT_MS = 1_300
        private const val FAST_FIRST = 4
        private const val HALF = 0.5f
    }
}

/** From 0 to 1, quick at first, a little too far and back. */
internal fun overshoot(t: Float): Float {
    val left = t - 1
    return 1 + BEYOND * left * left * left + (BEYOND - 1) * left * left
}

private const val BEYOND = 2.2f
