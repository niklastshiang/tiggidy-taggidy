package ng.tshia.tiggidytaggidy.shell.parts

import android.net.Uri
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt
import ng.tshia.tiggidytaggidy.R

/** The test tag of a cover in the list, the place a flight starts from. */
const val COVER_START = "cover-start"

/** The cover on its way at one moment: its place and its [top] and [bottom] corner radii, in px. */
data class CoverFrame(val rect: Rect, val top: Float, val bottom: Float)

/**
 * The frame at [share] of the way from [from] to [to]. A spring may pass 1 and come back: the place
 * follows it, the corners never go below zero.
 */
internal fun between(from: CoverFrame, to: CoverFrame, share: Float): CoverFrame =
    CoverFrame(
        lerp(from.rect, to.rect, share),
        lerp(from.top, to.top, share).coerceAtLeast(0f),
        lerp(from.bottom, to.bottom, share).coerceAtLeast(0f),
    )

/** The largest square in the middle of a picture [width] by [height], what `Crop` shows of it. */
internal fun centreSquare(width: Int, height: Int): IntRect {
    val side = minOf(width, height)
    return IntRect(IntOffset((width - side) / 2, (height - side) / 2), IntSize(side, side))
}

/** What a row of the list knows about its cover: where it is, its corners and what it shows. */
class CoverStart {
    internal var coordinates: LayoutCoordinates? = null
    internal var corner: Float = 0f
    internal var picture: ImageBitmap? = null
}

/**
 * A song's cover growing from its row into the song view and back (SPEC-expressive-look, 21), built
 * by hand: the row says where its cover is ([depart]), the song view where its own is ([landing]),
 * and the shell draws the cover on its way between the two over both screens while neither shows
 * its own.
 *
 * Who can start a flight: the owner's tap on a row (through [depart]) and the owner's back from
 * that song ([startReturn]); nothing from the background does. With "remove animations" on, the tap
 * never calls [depart] and the back is told so.
 */
@Stable
class CoverFlight : Flight<Uri, CoverFrame>(::between) {
    /** The song whose cover it is, from the tap until that song is left. */
    val uri: Uri?
        get() = key

    private var start: CoverStart? = null
    private var landing: LayoutCoordinates? by mutableStateOf(null)
    private var landingCorner = 0f
    private var sharp: ImageBitmap? by mutableStateOf(null)

    /** The owner tapped the row of [song]; its cover is at [from]. */
    fun depart(song: Uri, from: CoverStart) {
        start = from
        landing = null
        sharp = null
        begin(song)
    }

    /** The song view of [song] says where its cover is; its bottom corners are [corner] px. */
    internal fun landing(song: Uri, coordinates: LayoutCoordinates, corner: Float) {
        if (song != uri) return
        landingCorner = corner
        landing = coordinates
    }

    /** The song view of [song] has its cover decoded: the flight draws that one from now on. */
    internal fun sharp(song: Uri, picture: ImageBitmap?) {
        if (song == uri) sharp = picture
    }

    /** The row's small cover of [song], for the song view to show until its own is decoded. */
    fun standIn(song: Uri): ImageBitmap? = if (song == uri) start?.picture else null

    /** The picture on its way: the decoded cover once there is one, else the row's; null: none. */
    internal val picture: ImageBitmap?
        get() = sharp ?: start?.picture

    override fun clear() {
        super.clear()
        start = null
        landing = null
        sharp = null
    }

    override val landed: Boolean
        get() = landing != null

    override fun startFrame(): CoverFrame? {
        val from = start ?: return null
        return place(from.coordinates)?.let { CoverFrame(it, from.corner, from.corner) }
    }

    override fun landingFrame(): CoverFrame? =
        place(landing)?.let { CoverFrame(it, 0f, landingCorner) }

    override fun placeOf(frame: CoverFrame): Rect = frame.rect
}

/** The shell's flight, for the rows of the list and the song view; null outside the shell. */
val LocalCoverFlight = staticCompositionLocalOf<CoverFlight?> { null }

/** A row's side of the flight: its cover's [start], and what its tap and its cover do with it. */
class CoverDeparture
internal constructor(
    internal val start: CoverStart,
    /** Called by the row's tap, before the song is opened. */
    val depart: () -> Unit,
    internal val hidden: () -> Boolean,
)

/**
 * The flight's side of the row of [uri], whose cover has [corner] corners. Outside the shell, and
 * when the system removes animations at the moment of the tap, the tap starts nothing.
 */
@Composable
fun rememberCoverDeparture(uri: Uri, corner: Dp): CoverDeparture {
    val flight = LocalCoverFlight.current
    val context = LocalContext.current
    val px = with(LocalDensity.current) { corner.toPx() }
    return remember(flight, uri, px) {
        val start = CoverStart().apply { this.corner = px }
        CoverDeparture(
            start,
            depart = { if (motionAllowed(context)) flight?.depart(uri, start) },
            hidden = { flight?.hides(uri) == true },
        )
    }
}

/**
 * On a row's cover showing [picture]: remembers where it is and what it shows for [departure], and
 * does not draw it while it is on its way.
 */
@Composable
fun Modifier.coverStart(departure: CoverDeparture, picture: ImageBitmap?): Modifier {
    SideEffect { departure.start.picture = picture }
    return testTag(COVER_START)
        .onPlaced { departure.start.coordinates = it }
        .graphicsLayer { alpha = if (departure.hidden()) 0f else 1f }
}

/**
 * On the song view's cover of [uri], showing [picture] with [corner] bottom corners: tells the
 * flight where it is and what it shows, and does not draw it while it is on its way.
 */
@Composable
fun Modifier.coverLanding(uri: Uri, picture: ImageBitmap?, corner: Dp): Modifier {
    val flight = LocalCoverFlight.current ?: return this
    val px = with(LocalDensity.current) { corner.toPx() }
    SideEffect { flight.sharp(uri, picture) }
    return onPlaced { flight.landing(uri, it, px) }
        .graphicsLayer { alpha = if (flight.hides(uri)) 0f else 1f }
}

/** The share of the cover's width the placeholder's cookie and its note take. */
private const val COOKIE_SHARE = 0.49f
private const val NOTE_SHARE = 0.2f

/**
 * The cover on its way, drawn over the shell's screens: the picture cut square as the screens show
 * it, or the placeholder of a song without a cover. [exit] is the back's exit animation.
 */
@Composable
internal fun CoverFlightOverlay(flight: CoverFlight, exit: () -> Float) {
    val colors = MaterialTheme.colorScheme
    val note = painterResource(R.drawable.ic_setup_music)
    val cookie = remember { CookieShape() }
    Spacer(
        Modifier.fillMaxSize()
            .onPlaced { flight.stage(it) }
            .drawBehind {
                val frame = flight.frame(exit()) ?: return@drawBehind
                val rect = frame.rect
                val top = CornerRadius(frame.top)
                val bottom = CornerRadius(frame.bottom)
                val outline =
                    Path().apply { addRoundRect(RoundRect(rect, top, top, bottom, bottom)) }
                clipPath(outline) {
                    val picture = flight.picture
                    if (picture != null) {
                        val cut = centreSquare(picture.width, picture.height)
                        drawImage(
                            picture,
                            srcOffset = cut.topLeft,
                            srcSize = cut.size,
                            dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
                            dstSize = IntSize(rect.width.roundToInt(), rect.height.roundToInt()),
                        )
                    } else {
                        drawRect(colors.surfaceContainerHigh, rect.topLeft, rect.size)
                        centred(rect, COOKIE_SHARE) { side ->
                            val shape =
                                cookie.createOutline(Size(side, side), layoutDirection, this)
                            drawOutline(shape, colors.primaryContainer)
                        }
                        centred(rect, NOTE_SHARE) { side ->
                            drawNote(note, side, colors.onPrimaryContainer)
                        }
                    }
                }
            },
    )
}

/** Draws [content] in a square of [share] of [rect]'s width, in the middle of [rect]. */
private fun DrawScope.centred(rect: Rect, share: Float, content: DrawScope.(Float) -> Unit) {
    val side = rect.width * share
    translate(rect.center.x - side / 2f, rect.center.y - side / 2f) { content(side) }
}

private fun DrawScope.drawNote(note: Painter, side: Float, tint: Color) {
    with(note) { draw(Size(side, side), colorFilter = ColorFilter.tint(tint)) }
}
