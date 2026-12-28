package ng.tshia.tiggidytaggidy.shell.parts

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How long an opened screen may take to say where its part is before the flight is given up. */
internal const val LANDING_WAIT_MS = 300L

/** How near its end, as a share of the way, the flight's spring comes to rest. */
internal const val SETTLED = 0.001f

/**
 * [spec] coming to rest within [SETTLED] of the way when it is a spring: Material's springs stop a
 * hundredth before the target, which on a cover's way would be a jump of some 10 px at the end.
 */
internal fun settling(spec: AnimationSpec<Float>): AnimationSpec<Float> =
    if (spec is SpringSpec<Float>) spring(spec.dampingRatio, spec.stiffness, SETTLED) else spec

/**
 * Where a flight is: at rest on the lower screen, on its way, resting on the opened screen, on its
 * way back.
 */
enum class FlightPhase {
    IDLE,
    OPENING,
    REST,
    RETURNING,
}

/**
 * A part of one screen that becomes a part of the screen opened from it, and goes back: a song's
 * cover ([CoverFlight]) or a tile of the settings. [K] names the part, [F] is what it looks like at
 * one moment, and [between] mixes two of those.
 *
 * The lower screen says where the part starts, the opened one where it lands, and the shell draws
 * it on its way over both while neither shows its own. Everything that changes during a flight is
 * read in draw and layer lambdas only.
 */
@Stable
abstract class Flight<K : Any, F : Any>(private val between: (from: F, to: F, share: Float) -> F) {
    /** Where the flight is. */
    var phase by mutableStateOf(FlightPhase.IDLE)
        private set

    /** What is on its way or has landed, from the tap until the opened screen is left. */
    protected var key: K? by mutableStateOf(null)
        private set

    /** Counts the taps; the shell starts [open] once for each. */
    var departures by mutableIntStateOf(0)
        private set

    private var stage: LayoutCoordinates? = null
    private var path: Pair<F, F>? by mutableStateOf(null)
    private var travel by mutableFloatStateOf(0f)
    private var reveal by mutableFloatStateOf(1f)

    /** True as soon as the opened screen has said where the part lands. */
    protected abstract val landed: Boolean

    /** The part where it starts, as it is now; null when that is not known. */
    protected abstract fun startFrame(): F?

    /** The part where it lands, as it is now; null when that is not known. */
    protected abstract fun landingFrame(): F?

    /** What of [frame] has to be on screen for a way back. */
    protected abstract fun placeOf(frame: F): Rect

    protected fun begin(part: K) {
        key = part
        path = null
        travel = 0f
        reveal = 0f
        phase = FlightPhase.OPENING
        departures++
    }

    /** The shell's overlay, in whose coordinates the part is drawn. */
    internal fun stage(coordinates: LayoutCoordinates) {
        stage = coordinates
    }

    /** True while [part] is on its way: neither screen draws it then. */
    fun hides(part: K): Boolean = path != null && part == key

    /** True while the opened screen comes in: the one under it is still drawn. */
    val opening: Boolean
        get() = phase == FlightPhase.OPENING

    /** The alpha of the opened screen: it comes in while the part is on its way to it. */
    val screenAlpha: Float
        get() = if (phase == FlightPhase.OPENING) reveal else 1f

    /** How far the part has come on its way in, 0 to 1; 1 when none is. */
    val arrival: Float
        get() = if (phase == FlightPhase.OPENING) travel.coerceIn(0f, 1f) else 1f

    /**
     * The part's frame now, or null when none is on its way. On the way back the back's own exit
     * animation drives it ([exit], 0 to 1), so the two are one movement. Call it from a draw
     * lambda: on the way back it reads where the start is at this moment.
     */
    fun frame(exit: Float): F? {
        val (from, to) = path ?: return null
        if (phase != FlightPhase.RETURNING) return between(from, to, travel)
        // During a back the lower screen is itself on its way to rest: the part flies to where its
        // start is now, so that it lands on it.
        return between(from, startFrame() ?: to, exit)
    }

    /**
     * Flies the part of the last tap to the opened screen: the place with [spatial], the screen's
     * alpha with [effects]. The screen has [LANDING_WAIT_MS] to say where the part lands; without
     * that, or without the start's place, the screen is simply there.
     */
    suspend fun open(spatial: AnimationSpec<Float>, effects: AnimationSpec<Float>) {
        if (phase != FlightPhase.OPENING) return
        val mine = departures
        withTimeoutOrNull(LANDING_WAIT_MS) { snapshotFlow { landed }.first { it } }
        val from = startFrame()
        val to = landingFrame()
        if (from != null && to != null && current(mine)) {
            path = from to to
            coroutineScope {
                launch {
                    animate(0f, 1f, animationSpec = effects) { value, _ ->
                        if (current(mine)) reveal = value
                    }
                }
                animate(0f, 1f, animationSpec = settling(spatial)) { value, _ ->
                    if (current(mine)) travel = value
                }
            }
        }
        if (current(mine)) settle()
    }

    private fun current(departure: Int) = departure == departures && phase == FlightPhase.OPENING

    /** Ends the way in at once: the screen is there, the overlay gone. A back starts with it. */
    fun settle() {
        if (phase != FlightPhase.OPENING) return
        path = null
        reveal = 1f
        phase = FlightPhase.REST
    }

    /**
     * The owner goes back from [leaving]: when it is what this flight brought, both places are
     * known and the part is still on screen, it flies back with the exit and this says true.
     * [allowed] is false when the system removes animations.
     */
    fun startReturn(leaving: K, allowed: Boolean): Boolean {
        if (phase != FlightPhase.REST || leaving != key || !allowed) return false
        val from = landingFrame()
        val to = startFrame()
        if (from == null || to == null || placeOf(from).bottom <= 0f) return false
        path = from to to
        phase = FlightPhase.RETURNING
        return true
    }

    /** The opened screen is left: nothing of the flight stays. */
    open fun clear() {
        phase = FlightPhase.IDLE
        key = null
        path = null
        travel = 0f
        reveal = 1f
    }

    /** Where [coordinates] are on the stage now, layers above them included. */
    protected fun place(coordinates: LayoutCoordinates?): Rect? {
        val on = stage?.takeIf { it.isAttached } ?: return null
        val of = coordinates?.takeIf { it.isAttached } ?: return null
        return on.localBoundingBoxOf(of, clipBounds = false)
    }
}
