package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.identify.KeyStanding
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.parts.CookieShape
import ng.tshia.tiggidytaggidy.shell.status.StatusDetails
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.LocalTiggidyColors
import ng.tshia.tiggidytaggidy.shell.theme.schemeFor

/** What a tile and the head of its page show; it is drawn as large as there is room. */
typealias Drawing = DrawScope.() -> Unit

/** Shows [drawing]. The line beside it says the same, so a screen reader is not told. */
@Composable
internal fun Picture(drawing: Drawing, modifier: Modifier = Modifier) {
    Canvas(modifier.clearAndSetSemantics {}, drawing)
}

/**
 * The picture of "Leave out": beside the folder a dashed one as soon as [some]thing is left out.
 */
@Composable
internal fun leaveOutDrawing(some: Boolean, beat: () -> Beat = { Beat.Rest }): Drawing {
    val ink = Ink(MaterialTheme.colorScheme, LocalTiggidyColors.current.good)
    val out by level(some)
    return { fit(158f, 66f) { folders(share(out), beat(), ink) } }
}

/** The picture of "Backup": what one phone knows goes to the other. */
@Composable
internal fun backupDrawing(beat: () -> Beat = { Beat.Rest }): Drawing {
    val ink = Ink(MaterialTheme.colorScheme, LocalTiggidyColors.current.good)
    return { fit(162f, 82f) { twoPhones(beat(), ink) } }
}

/**
 * The picture of [place] as it is set now (SPEC-settings-tiles 2 and 3): the tile and the head of
 * its page draw the same one. What the owner changes moves to its new state (SPEC-lively-look 3).
 * [beat] is the time the picture moves by (4).
 */
@Composable
internal fun placeDrawing(
    place: SettingsPlace,
    state: SettingsState,
    details: StatusDetails?,
    beat: () -> Beat = { Beat.Rest },
): Drawing {
    val ink = Ink(MaterialTheme.colorScheme, LocalTiggidyColors.current.good)
    return when (place) {
        SettingsPlace.BAR -> {
            val on = state.bar.map { key(it.item) { level(it.on) } }
            return { segments(on, beat(), ink.main) }
        }
        SettingsPlace.COVER -> {
            val side by level(state.coverQuality.side)
            val measured by level(state.coverImprove)
            return { fit(130f, 90f) { cover(side, share(measured), beat(), ink) } }
        }
        SettingsPlace.LYRICS -> {
            val ready by level(readiness(state.models))
            return { fit(140f, 66f) { lyrics(share(ready), beat(), ink) } }
        }
        SettingsPlace.WORK -> {
            val asks by level(state.writeMode == WriteMode.MANUAL)
            return { fit(162f, 86f) { modes(asks, beat(), ink) } }
        }
        SettingsPlace.LEAVE_OUT ->
            leaveOutDrawing(state.leftOutFolders + state.leftOutSongs > 0, beat)
        SettingsPlace.GENRE_MOOD -> {
            val ready by level(readiness(state.genreMood.rows))
            return { fit(129f, 76f) { sound(ready, beat(), ink) } }
        }
        SettingsPlace.ACOUSTID -> {
            val standing = state.acoustId?.standing
            val connected = standing is KeyStanding.Connected
            val outer by level(connected)
            val inner by level(connected || standing is KeyStanding.Waiting)
            return { fit(96f, 76f) { fingerprint(share(inner), share(outer), beat(), ink) } }
        }
        SettingsPlace.LOOK -> lookDrawing(state, ink, beat)
        SettingsPlace.BACKUP -> backupDrawing(beat)
        SettingsPlace.UNDO -> {
            val some by level(state.hasUndoData)
            return { fit(76f, 76f) { turnBack(share(some), beat(), ink) } }
        }
        SettingsPlace.RUNNING -> {
            val busy by level(details?.atWork == true)
            return { fit(146f, 60f) { wave(share(busy), beat(), ink) } }
        }
        SettingsPlace.SETUP -> {
            val met = state.requirements.map { it.met }.sorted().take(TickLines.size)
            return { fit(132f, 84f) { ticks(met, beat(), ink) } }
        }
        SettingsPlace.ABOUT -> signDrawing(beat)
    }
}

/** [target], reached with the theme's spring; at once when the system removes animations. */
@Composable
private fun level(target: Float): State<Float> =
    animateFloatAsState(target, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "picture")

@Composable private fun level(on: Boolean): State<Float> = level(if (on) 1f else 0f)

/** A spring passes its end for a moment; a share of a colour or a length must not. */
private fun share(level: Float): Float = level.coerceIn(0f, 1f)

private fun eased(progress: Float): Float = FastOutSlowInEasing.transform(share(progress))

/** The colours the pictures are drawn in. */
private class Ink(scheme: ColorScheme, val good: Color) {
    val main = scheme.primary
    val onMain = scheme.onPrimary
    val soft = scheme.primaryContainer
    val faint = scheme.outlineVariant
    val line = scheme.outline
    val ground = scheme.surface
    val bad = scheme.error
}

/** How much of the models of [rows] is on the phone, 0 to 1. */
private fun readiness(rows: List<ModelRow>): Float {
    val total = rows.sumOf { it.bytes }
    if (total == 0L) return 0f
    val here = rows.sumOf { row ->
        when (val condition = row.condition) {
            ModelCondition.Ready -> row.bytes
            is ModelCondition.Partial -> condition.done
            else -> 0L
        }
    }
    return here.toFloat() / total
}

/** Draws in a space of [width] by [height] units, as large as fits, in the middle. */
private fun DrawScope.fit(width: Float, height: Float, draw: DrawScope.() -> Unit) {
    val scale = minOf(size.width / width, size.height / height)
    withTransform(
        {
            translate((size.width - width * scale) / 2, (size.height - height * scale) / 2)
            scale(scale, scale, Offset.Zero)
        },
        draw,
    )
}

/** A bar with fully round ends. */
private fun DrawScope.pill(color: Color, x: Float, y: Float, width: Float, height: Float) =
    drawRoundRect(
        color,
        Offset(x, y),
        Size(width, height),
        CornerRadius(minOf(width, height) / 2),
    )

internal fun DrawScope.cookie(centre: Offset, radius: Float, color: Color) {
    val outline = CookieShape().createOutline(Size(radius * 2, radius * 2), layoutDirection, this)
    translate(centre.x - radius, centre.y - radius) { drawOutline(outline, color) }
}

private fun round(width: Float) = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)

/**
 * One segment for each item of the bar, as in a song's strip; outlined where it does not count. A
 * wave runs through the ones that do.
 */
private fun DrawScope.segments(on: List<State<Float>>, beat: Beat, color: Color) {
    if (on.isEmpty()) return
    val gap = 5.dp.toPx()
    val line = 2.dp.toPx()
    val width = (size.width - gap * (on.size - 1)) / on.size
    on.forEachIndexed { index, level ->
        val x = index * (width + gap)
        val counts = share(level.value)
        if (counts < 1f) {
            drawRoundRect(
                color,
                Offset(x + line / 2, line / 2),
                Size(width - line, size.height - line),
                CornerRadius((width - line) / 2),
                Stroke(line),
                alpha = 0.6f,
            )
        }
        val lift = size.height * 0.2f * hump(beat.at(3_400, later = index * 100), 0f, 0.26f)
        pill(color.copy(alpha = counts), x, -lift * counts, width, size.height)
    }
}

/** How large the cover is drawn that this quality asks for. */
private val CoverQuality.side: Float
    get() =
        when (this) {
            CoverQuality.OKAY -> 58f
            CoverQuality.NICE -> 74f
            CoverQuality.HUGE -> 90f
        }

/** A cover as large as it has to be, with its measure; without one where covers are left alone. */
private fun DrawScope.cover(full: Float, measured: Float, beat: Beat, ink: Ink) {
    val breath = hump(beat.at(3_200), 0f, 1f)
    val side = full * (1f - 0.07f * breath)
    val left = 55f - side / 2
    val top = 45f - side / 2
    drawRoundRect(ink.soft, Offset(left, top), Size(side, side), CornerRadius(side * 0.22f))
    rotate(360f * beat.at(14_000), Offset(55f, 45f)) {
        cookie(Offset(55f, 45f), side * 0.3f, lerp(ink.line, ink.main, measured))
    }
    val x = 55f + side / 2 + 7f
    val bracket =
        Path().apply {
            moveTo(x, top + 1)
            lineTo(x + 8, top + 1)
            lineTo(x + 8, top + side - 1)
            lineTo(x, top + side - 1)
            moveTo(x + 8, 45f)
            lineTo(x + 14, 45f)
        }
    drawPath(bracket, ink.line, alpha = measured, style = Stroke(2f))
}

/**
 * Lines of lyrics, the sung one large in the middle, filled as far as the models are [ready]. While
 * they move, the line is sung to its end and the next one takes its place.
 */
private fun DrawScope.lyrics(ready: Float, beat: Beat, ink: Ink) {
    val moves = beat.moves && ready > 0f
    val sung = if (moves) beat.at(LINE_MS) else 0f
    val first = if (moves) beat.round(LINE_MS) else 0
    val up = eased((sung - 0.72f) / 0.14f)
    for (slot in 0..3) {
        val at = slot - up
        val near = (1f - abs(at - 1f)).coerceAtLeast(0f)
        val seen = (at + 1f).coerceAtMost(3f - at).coerceIn(0f, 1f)
        val height = lerp(9f, 15f, near)
        val y = lineY(at)
        val width = lerp(LyricLines[(first + slot) % LyricLines.size], 140f, near)
        pill(lerp(ink.faint, ink.soft, near).copy(alpha = seen), 0f, y, width, height)
        if (slot == 1 && ready > 0f) {
            val full = if (moves) lerp(15f, 118f, share(sung / 0.66f)) else SUNG
            pill(ink.main.copy(alpha = near), 0f, y, maxOf(height, full * ready), height)
        }
    }
}

/** Where the line in slot [at] is; the slots 0 to 2 are on the picture. */
private fun lineY(at: Float): Float {
    val from = at.toInt().coerceIn(0, LineTops.size - 2)
    return lerp(LineTops[from], LineTops[from + 1], at - from)
}

/** The two ways to work, "Just do it" above "Ask first"; the pill is on the chosen one ([asks]). */
private fun DrawScope.modes(asks: Float, beat: Beat, ink: Ink) {
    val now = beat.at(2_800)
    val rock = -16f * sin(2 * PI * share((now - 0.55f) / 0.45f)).toFloat()
    val typed = 1f - 0.38f * hump(now, 0f, 1f)
    for (y in listOf(0f, LOWER)) {
        drawRoundRect(ink.faint, Offset(1f, y + 1), Size(160f, 36f), CornerRadius(18f), Stroke(2f))
    }
    pill(ink.main, 0f, LOWER * asks, 162f, 38f)
    for (second in listOf(false, true)) {
        val y = if (second) LOWER else 0f
        val chosen = share(if (second) asks else 1f - asks)
        val mark = lerp(ink.line, ink.onMain, chosen)
        val sign = Path()
        if (second) {
            sign.moveTo(17f, y + 15)
            sign.cubicTo(17f, y + 8, 28f, y + 8, 28f, y + 15)
            sign.cubicTo(28f, y + 19, 22.5f, y + 19, 22.5f, y + 23)
        } else {
            sign.moveTo(16f, y + 19)
            sign.lineTo(22f, y + 25)
            sign.lineTo(33f, y + 13)
        }
        rotate(rock * chosen, Offset(23f, y + 19)) {
            drawPath(sign, mark, style = round(3f))
            if (second) drawCircle(mark, 2f, Offset(22.5f, y + 28.5f))
        }
        val line = lerp(ink.faint, ink.onMain, chosen)
        pill(line, 44f, y + 14.5f, (if (second) 70f else 92f) * lerp(1f, typed, chosen), 9f)
    }
}

/**
 * A folder, and beside it one that turns into a dashed one as soon as something is [out]; then a
 * song hops over from time to time.
 */
private fun DrawScope.folders(out: Float, beat: Beat, ink: Ink) {
    val hop = beat.at(4_000)
    if (out > 0f && hop > 0f) {
        val over = eased((hop - 0.2f) / 0.3f)
        val rise = 32f * eased(hop / 0.2f) + 12f * hump(over, 0f, 1f)
        val fall = 40f * eased((hop - 0.45f) / 0.2f)
        val gone = 1f - share((hop - 0.62f) / 0.08f)
        drawCircle(ink.main, 7f, Offset(42f + 84f * over, 26f - rise + fall), alpha = gone * out)
    }
    drawPath(folder(0f, 0f, 84f, 64f), ink.main)
    val other = folder(96f, 2f, 60f, 60f)
    val dashes = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), -11f * beat.at(800))
    drawPath(other, ink.faint, alpha = 1f - out)
    drawPath(other, ink.line, alpha = out, style = Stroke(2.5f, pathEffect = dashes))
}

/** A folder's outline of [width] and [height] with its tab, its corner at ([x], [y]). */
private fun folder(x: Float, y: Float, width: Float, height: Float): Path =
    Path().apply {
        val tab = Rect(x, y, x + width * TAB, y + height / 2)
        val body = Rect(x, y + height * TAB_HEIGHT, x + width, y + height)
        addRoundRect(RoundRect(tab, CornerRadius(8f)))
        op(
            this,
            Path().apply { addRoundRect(RoundRect(body, CornerRadius(8f))) },
            PathOperation.Union,
        )
    }

private const val TAB = 0.42f
private const val TAB_HEIGHT = 0.16f

/**
 * The old phone with its notes, an arrow, and the new one with a tick. The arrow goes over from
 * time to time, and the tick pops when it arrives.
 */
private fun DrawScope.twoPhones(beat: Beat, ink: Ink) {
    val now = beat.at(3_600)
    drawRoundRect(
        ink.faint,
        Offset(1.5f, 1.5f),
        Size(47f, 79f),
        CornerRadius(10f),
        Stroke(3f),
    )
    for ((y, width) in listOf(28f to 22f, 40f to 22f, 52f to 13f)) {
        pill(ink.faint, 14f, y - 2, width, 4f)
    }
    val arrow =
        Path().apply {
            moveTo(64f, 41f)
            lineTo(96f, 41f)
            moveTo(85f, 30f)
            lineTo(97f, 41f)
            lineTo(85f, 52f)
        }
    translate(8f * hump(now, 0f, 0.5f), 0f) { drawPath(arrow, ink.main, style = round(4f)) }
    drawRoundRect(ink.main, Offset(112f, 0f), Size(50f, 82f), CornerRadius(11f))
    val tick =
        Path().apply {
            moveTo(126f, 42f)
            lineTo(134f, 50f)
            lineTo(148f, 34f)
        }
    scale(1f + 0.3f * hump(now, 0.25f, 0.6f), Offset(137f, 42f)) {
        drawPath(tick, ink.onMain, style = round(4f))
    }
}

/** A sound's bars, coloured as far as the models that hear it are [ready]; those ones move. */
private fun DrawScope.sound(ready: Float, beat: Beat, ink: Ink) {
    val coloured = ready * SoundBars.size
    SoundBars.forEachIndexed { index, height ->
        val on = share(coloured - index)
        val low = 0.65f * hump(beat.at(1_900 + index % 3 * 350, later = index * 470), 0f, 1f)
        val now = height * (1f - low * on)
        pill(lerp(ink.faint, ink.main, on), index * 17f, 38f - now / 2, 10f, now)
    }
}

/** The arches of a fingerprint: all coloured when connected, the inner ones while it waits. */
private fun DrawScope.fingerprint(innerOn: Float, outerOn: Float, beat: Beat, ink: Ink) {
    val now = beat.at(3_000)
    val inner = lerp(ink.line, ink.main, innerOn)
    val outer = lerp(ink.faint, ink.main, outerOn)
    fun arch(radius: Float, down: Float, color: Color) {
        // The sound goes through the arches from the inside.
        val from = radius / 100f
        val pulse = 1f - 0.6f * hump(now, from, from + 0.3f) * innerOn
        val path =
            Path().apply {
                moveTo(48f - radius, 48f + down)
                lineTo(48f - radius, 48f)
                cubicTo(
                    48f - radius,
                    48f - radius * ARCH,
                    48f + radius,
                    48f - radius * ARCH,
                    48f + radius,
                    48f,
                )
                lineTo(48f + radius, 48f + down)
            }
        drawPath(path, color, alpha = pulse, style = round(5f))
    }
    drawLine(inner, Offset(48f, 50f), Offset(48f, 66f), 5f, StrokeCap.Round)
    arch(15f, 24f, inner)
    arch(30f, 14f, outer)
    arch(45f, 6f, outer)
}

/**
 * The app's colour in the middle of the twelve own ones (the chosen one larger) and, where there is
 * room, songs in groups as large as the grouping makes them.
 */
@Composable
private fun lookDrawing(state: SettingsState, ink: Ink, beat: () -> Beat): Drawing {
    val dark = MaterialTheme.colorScheme.surface.let { (it.red + it.green + it.blue) / 3 < 0.5f }
    val hues =
        remember(dark) {
            List(ColourBlocks.COUNT) { schemeFor(ColourBlocks.hue(it), dark).primary }
        }
    val own = state.colourBlock.takeIf { state.colours == ColourSource.OWN }
    val chosen = List(hues.size) { level(it == own) }
    val groupings = Grouping.entries.map { it to level(it == state.grouping) }
    return {
        // From a tile to its page the picture gets wider: the songs come in where they have room.
        val songs = share((size.width / size.height - ROOM_FROM) / (ROOM_FOR_SONGS - ROOM_FROM))
        val alone = minOf(size.width, size.height) / 100f
        val beside = minOf(size.width / 250f, size.height / 125f)
        val left = (size.width - 250f * beside) / 2
        val top = (size.height - 125f * beside) / 2
        for ((grouping, level) in groupings) {
            val seen = songs * share(level.value)
            if (seen == 0f) continue
            withTransform({
                translate(left, top)
                scale(beside, beside, Offset.Zero)
            }) {
                groups(grouping, seen, ink)
            }
        }
        withTransform({
            translate(
                lerp((size.width - 100f * alone) / 2, left + 130f * beside, songs),
                lerp((size.height - 100f * alone) / 2, top + 2.5f * beside, songs),
            )
            val scale = lerp(alone, 1.2f * beside, songs)
            scale(scale, scale, Offset.Zero)
        }) {
            colours(hues, chosen, beat(), ink)
        }
    }
}

private fun DrawScope.colours(hues: List<Color>, own: List<State<Float>>, beat: Beat, ink: Ink) {
    val turned = 2 * PI * beat.at(30_000)
    hues.forEachIndexed { index, color ->
        val turn = 2 * PI * index / hues.size - PI / 2 + turned
        val at = Offset(50f + 41f * cos(turn).toFloat(), 50f + 41f * sin(turn).toFloat())
        drawCircle(color, 6.5f + 2.5f * own[index].value, at)
    }
    rotate(-360f * beat.at(14_000), Offset(50f, 50f)) { cookie(Offset(50f, 50f), 20f, ink.main) }
}

private fun DrawScope.groups(grouping: Grouping, seen: Float, ink: Ink) {
    val perGroup =
        when (grouping) {
            Grouping.DAY -> 1
            Grouping.WEEK -> 2
            Grouping.MONTH -> 4
        }
    drawRoundRect(ink.ground.copy(alpha = seen), Offset.Zero, Size(110f, 125f), CornerRadius(18f))
    val title = ink.main.copy(alpha = seen)
    val soft = ink.soft.copy(alpha = seen)
    val faint = ink.faint.copy(alpha = seen)
    var y = 10f
    var row = 0
    while (y < 104f) {
        if (row % perGroup == 0) {
            pill(title, 10f, y, 44f, 7f)
            y += 12f
        }
        drawRoundRect(soft, Offset(10f, y), Size(16f, 16f), CornerRadius(5f))
        pill(faint, 32f, y + 3, 50f, 4f)
        pill(faint, 32f, y + 10, 66f, 4f)
        y += 21f
        row++
    }
}

/** The arrow back; when there is [some]thing to undo it is wiped away and drawn anew. */
private fun DrawScope.turnBack(some: Float, beat: Beat, ink: Ink) {
    val color = lerp(ink.faint, ink.main, some)
    val now = if (some < 1f) 0f else beat.at(4_400)
    val from = if (now < 0.62f) eased((now - 0.45f) / 0.17f) else 0f
    val to = if (now < 0.62f) 1f else eased((now - 0.62f) / 0.28f)
    val way =
        Path().apply {
            moveTo(12f, 70f)
            lineTo(48f, 70f)
            cubicTo(80f, 70f, 80f, 22f, 48f, 22f)
            lineTo(4f, 22f)
        }
    val measure = PathMeasure().apply { setPath(way, false) }
    val drawn = Path()
    if (measure.getSegment(measure.length * from, measure.length * to, drawn, true)) {
        drawPath(drawn, color, style = round(7f))
    }
    val head =
        Path().apply {
            moveTo(21f, 5f)
            lineTo(4f, 22f)
            lineTo(21f, 39f)
        }
    val seen = share((to - 0.7f) / 0.3f) * (1f - share((from - 0.7f) / 0.3f))
    drawPath(head, color, alpha = seen, style = round(7f))
}

/**
 * A line with a dot that sleeps on it, which becomes the wave of a progress bar while the app is
 * [busy].
 */
private fun DrawScope.wave(busy: Float, beat: Beat, ink: Ink) {
    drawLine(ink.faint, Offset(lerp(3f, 92f, busy), 30f), Offset(143f, 30f), 6f, StrokeCap.Round)
    if (busy < 1f) {
        val breath = hump(beat.at(5_000), 0f, 1f)
        val dot = Offset(14f, 30f)
        drawCircle(ink.main, 9f - 4f * breath, dot, alpha = (1f - busy) * (1f - 0.5f * breath))
    }
    if (busy == 0f) return
    val on = beat.at(1_300)
    val path =
        Path().apply {
            for (x in 0..76) {
                val y = 30f - 8.5f * busy * sin(2 * PI * (x / 38f - on)).toFloat()
                if (x == 0) moveTo(3f, y) else lineTo(3f + x, y)
            }
        }
    drawPath(path, ink.main, alpha = busy, style = round(6f))
}

/** Three requirements, the ones that are not [met] first; they pop one after the other. */
private fun DrawScope.ticks(met: List<Boolean>, beat: Beat, ink: Ink) {
    met.forEachIndexed { index, done ->
        val y = 12f + index * 30f
        val now = beat.at(4_200, later = index * 280)
        val pop = 1f - 0.45f * hump(now, 0.58f, 0.74f) + 0.18f * hump(now, 0.72f, 0.9f)
        val sign =
            Path().apply {
                if (done) {
                    moveTo(7f, y)
                    lineTo(11f, y + 4)
                    lineTo(17.5f, y - 4)
                } else {
                    moveTo(12f, y - 5)
                    lineTo(12f, y + 1)
                    moveTo(12f, y + 5)
                    lineTo(12f, y + 5.1f)
                }
            }
        scale(pop, Offset(12f, y)) {
            drawCircle(if (done) ink.good else ink.bad, 11f, Offset(12f, y))
            drawPath(sign, ink.ground, style = round(2.6f))
        }
        pill(ink.faint, 34f, y - 4.5f, TickLines[index], 9f)
    }
}

/**
 * The app's sign on its cookie, both in the launcher icon's own colours, so the same in light and
 * dark; the cookie turns slowly, the sign rocks a little.
 */
@Composable
internal fun signDrawing(beat: () -> Beat = { Beat.Rest }): Drawing {
    val sign = painterResource(R.drawable.ic_launcher_foreground)
    return {
        fit(100f, 100f) {
            val now = beat()
            rotate(360f * now.at(30_000), Offset(50f, 50f)) {
                val outline = CookieShape().createOutline(Size(92f, 92f), layoutDirection, this)
                val ground = Brush.linearGradient(listOf(CookieLight, CookieDeep))
                translate(4f, 4f) { drawOutline(outline, ground) }
            }
            // The icon's drawing has a margin, which the cookie takes the place of.
            rotate(5f * sin(2 * PI * now.at(3_600)).toFloat(), Offset(50f, 50f)) {
                translate(-10f, -10f) { with(sign) { draw(Size(120f, 120f)) } }
            }
        }
    }
}

private val CookieLight = Color(0xFFFFF6EF)
private val CookieDeep = Color(0xFFDCD3FF)

/** How long a line of the lyrics is sung, until the next one stands in its place. */
private const val LINE_MS = 4_800
private val LyricLines = listOf(92f, 128f, 112f)
private val LineTops = listOf(2f, 25f, 54f, 80f)

/** How far "Ask first" is below "Just do it". */
private const val LOWER = 48f

/** How far the sung line is filled when every model is there. */
private const val SUNG = 84f
private const val ARCH = 4f / 3f
/** The songs come in between these two ratios of width to height; a tile is 1.53. */
private const val ROOM_FROM = 1.55f
private const val ROOM_FOR_SONGS = 1.95f
private val SoundBars = listOf(26f, 52f, 74f, 44f, 64f, 34f, 54f, 22f)
private val TickLines = listOf(92f, 68f, 82f)
