package ng.tshia.tiggidytaggidy.shell.settings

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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.shell.parts.CoverFrame
import ng.tshia.tiggidytaggidy.shell.parts.Flight
import ng.tshia.tiggidytaggidy.shell.parts.FlightPhase
import ng.tshia.tiggidytaggidy.shell.parts.between
import ng.tshia.tiggidytaggidy.shell.parts.motionAllowed

/** The corners of a tile and of the head of its page. */
internal val TileCorner = 28.dp
internal val HeadCorner = 32.dp

/** A tile on its way at one moment: its surface, and its [picture]'s place on it. */
data class TileFrame(val tile: CoverFrame, val picture: Rect)

private fun between(from: TileFrame, to: TileFrame, share: Float): TileFrame =
    TileFrame(between(from.tile, to.tile, share), lerp(from.picture, to.picture, share))

/** What a tile knows about itself for a flight: where it is, its corners and its texts. */
internal class TileStart {
    var coordinates: LayoutCoordinates? = null
    var picture: LayoutCoordinates? = null
    var texts: LayoutCoordinates? = null
    var corner = 0f
    /** The texts as they were drawn last. */
    var drawnTexts: GraphicsLayer? = null
}

/**
 * A tile of the settings growing into the head of its page and back (SPEC-lively-look 1, 2). Who
 * can start it: the owner's tap on a tile ([depart]) and the owner's back from that page
 * ([startReturn]). With "remove animations" on, the tap never calls [depart].
 */
@Stable
class TileFlight : Flight<SettingsPlace, TileFrame>(::between) {
    private var start: TileStart? = null
    private var head: LayoutCoordinates? by mutableStateOf(null)
    private var headPicture: LayoutCoordinates? by mutableStateOf(null)
    private var headCorner = 0f

    /** The picture on its way: the tile's, and the head's as soon as there is one. */
    internal var drawing: Drawing? by mutableStateOf(null)
        private set

    /** The place on its way. */
    internal val moving: SettingsPlace?
        get() = key

    /** The owner tapped the tile of [place], which is at [from] and shows [picture]. */
    internal fun depart(place: SettingsPlace, from: TileStart, picture: Drawing) {
        start = from
        head = null
        headPicture = null
        drawing = picture
        begin(place)
    }

    /** The page of [place] says where its head is, with [corner] px round corners. */
    internal fun head(place: SettingsPlace, coordinates: LayoutCoordinates, corner: Float) {
        if (place != key) return
        headCorner = corner
        head = coordinates
    }

    /** The page of [place] says where the picture in its head is. */
    internal fun headPicture(place: SettingsPlace, coordinates: LayoutCoordinates) {
        if (place == key) headPicture = coordinates
    }

    /** The head of [place] shows [picture] now, which is as the owner set it last. */
    internal fun shows(place: SettingsPlace, picture: Drawing) {
        if (place == key) drawing = picture
    }

    /** The tile's texts and where they lie on the tile; null when they were never drawn. */
    internal fun texts(): Pair<GraphicsLayer, Offset>? {
        val from = start ?: return null
        val on = from.coordinates?.takeIf { it.isAttached } ?: return null
        val of = from.texts?.takeIf { it.isAttached } ?: return null
        return from.drawnTexts?.let { it to on.localPositionOf(of, Offset.Zero) }
    }

    /** How near the part is to the tile, 0 to 1, at [exit] of the back. */
    internal fun nearTile(exit: Float): Float =
        if (phase == FlightPhase.RETURNING) exit else 1f - arrival

    override fun clear() {
        super.clear()
        start = null
        head = null
        headPicture = null
        drawing = null
    }

    override val landed: Boolean
        get() = head != null && headPicture != null

    override fun startFrame(): TileFrame? {
        val from = start ?: return null
        return frame(from.coordinates, from.picture, from.corner)
    }

    override fun landingFrame(): TileFrame? = frame(head, headPicture, headCorner)

    override fun placeOf(frame: TileFrame): Rect = frame.tile.rect

    private fun frame(
        surface: LayoutCoordinates?,
        picture: LayoutCoordinates?,
        corner: Float,
    ): TileFrame? {
        val on = place(surface) ?: return null
        val of = place(picture) ?: return null
        return TileFrame(CoverFrame(on, corner, corner), of)
    }
}

/** The shell's flight of the tiles; null outside the shell. */
val LocalTileFlight = staticCompositionLocalOf<TileFlight?> { null }

/** A tile's side of the flight: its [start], and what its tap and its surface do with it. */
internal class TileDeparture(
    val start: TileStart,
    /** Called by the tile's tap, before its page is opened. */
    val depart: () -> Unit,
    val hidden: () -> Boolean,
)

/**
 * The flight's side of the tile of [place], which shows [picture]. Outside the shell, and when the
 * system removes animations at the moment of the tap, the tap starts nothing.
 */
@Composable
internal fun rememberTileDeparture(place: SettingsPlace, picture: Drawing): TileDeparture {
    val flight = LocalTileFlight.current
    val context = LocalContext.current
    val corner = with(LocalDensity.current) { TileCorner.toPx() }
    val start = remember { TileStart() }
    start.corner = corner
    return TileDeparture(
        start,
        depart = { if (motionAllowed(context)) flight?.depart(place, start, picture) },
        hidden = { flight?.hides(place) == true },
    )
}

/** On a tile's surface: says where it is, and does not draw it while it is on its way. */
internal fun Modifier.tileStart(departure: TileDeparture): Modifier {
    val placed = onPlaced { departure.start.coordinates = it }
    return placed.graphicsLayer { alpha = if (departure.hidden()) 0f else 1f }
}

/** On a tile's picture: says where it is. */
internal fun Modifier.tilePicture(departure: TileDeparture): Modifier = onPlaced {
    departure.start.picture = it
}

/** On a tile's texts: says where they are, and keeps what they look like for the way. */
@Composable
internal fun Modifier.tileTexts(departure: TileDeparture): Modifier {
    val layer = rememberGraphicsLayer()
    SideEffect { departure.start.drawnTexts = layer }
    return onPlaced { departure.start.texts = it }
        .drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }
}

/** On the head of the page of [place], showing [picture]: where the tile lands. */
@Composable
internal fun Modifier.tileLanding(place: SettingsPlace, picture: Drawing): Modifier {
    val flight = LocalTileFlight.current ?: return this
    val corner = with(LocalDensity.current) { HeadCorner.toPx() }
    SideEffect { flight.shows(place, picture) }
    return onPlaced { flight.head(place, it, corner) }
        .graphicsLayer { alpha = if (flight.hides(place)) 0f else 1f }
}

/** On the picture in the head of the page of [place]: where the tile's picture lands. */
@Composable
internal fun Modifier.tilePictureLanding(place: SettingsPlace): Modifier {
    val flight = LocalTileFlight.current ?: return this
    return onPlaced { flight.headPicture(place, it) }
}

/**
 * The tile on its way, drawn over the shell's screens: its surface, its picture, and near the tile
 * its texts. [exit] is the back's exit animation.
 */
@Composable
internal fun TileFlightOverlay(flight: TileFlight, exit: () -> Float) {
    val colors = MaterialTheme.colorScheme
    Spacer(
        Modifier.fillMaxSize()
            .onPlaced { flight.stage(it) }
            .drawBehind {
                val share = exit()
                val frame = flight.frame(share) ?: return@drawBehind
                val place = flight.moving ?: return@drawBehind
                val rect = frame.tile.rect
                val corner = CornerRadius(frame.tile.top)
                val outline = Path().apply { addRoundRect(RoundRect(rect, corner)) }
                clipPath(outline) {
                    drawRect(place.container(colors), rect.topLeft, rect.size)
                    texts(flight, rect, 1f - (1f - flight.nearTile(share)) * TEXT_FADE)
                    val picture = frame.picture
                    inset(
                        picture.left,
                        picture.top,
                        size.width - picture.right,
                        size.height - picture.bottom,
                    ) {
                        flight.drawing?.invoke(this)
                    }
                }
            },
    )
}

/** The tile's texts at their place on the tile, which is at [tile] now, as strong as [alpha]. */
private fun DrawScope.texts(flight: TileFlight, tile: Rect, alpha: Float) {
    if (alpha <= 0f) return
    val (layer, at) = flight.texts() ?: return
    val canvas = drawContext.canvas
    canvas.saveLayer(tile, Paint().apply { this.alpha = alpha })
    translate(tile.left + at.x, tile.top + at.y) { drawLayer(layer) }
    canvas.restore()
}

/**
 * The rows of a page below its head, one under the other: while the page comes in they rise to
 * their place, one after the other, as far as the tile has come ([arrival]).
 */
@Composable
internal fun Rising(arrival: () -> Float, content: @Composable () -> Unit) {
    Layout(content) { rows, constraints ->
        val placed = rows.map {
            it.measure(
                constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity),
            )
        }
        layout(constraints.maxWidth, placed.sumOf { it.height }) {
            var y = 0
            placed.forEachIndexed { index, row ->
                row.placeRelativeWithLayer(0, y) {
                    val up = risen(arrival(), index)
                    alpha = up
                    translationY = (1f - up) * RISE.toPx()
                }
                y += row.height
            }
        }
    }
}

/** How far row [index] has risen, 0 to 1, when the tile has come as far as [arrival]. */
internal fun risen(arrival: Float, index: Int): Float {
    val after = minOf(index, LAST_ALONE) * ROW_LATER
    return ((arrival - after) / (1f - LAST_ALONE * ROW_LATER)).coerceIn(0f, 1f)
}

private const val TEXT_FADE = 2.5f
private val RISE = 26.dp

/** Each row starts this share of the way after the one above it, up to the row [LAST_ALONE]. */
private const val ROW_LATER = 0.06f
private const val LAST_ALONE = 7
