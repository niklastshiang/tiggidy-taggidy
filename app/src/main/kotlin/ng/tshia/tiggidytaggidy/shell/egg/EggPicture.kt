package ng.tshia.tiggidytaggidy.shell.egg

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin
import ng.tshia.tiggidytaggidy.shell.settings.Drawing

/** The Easter egg's own colours; it looks the same in light and dark. */
internal object EggInk {
    val Night = Color(0xFF0A0206)
    val Red = Color(0xFFFF2E4D)
    val Rose = Color(0xFFFF8A9B)
    val Cyan = Color(0xFF00C2D1)
    val Chalk = Color(0xFFD9D3DE)
    val Violet = Color(0xFF5B4AB8)
    val Wine = Color(0xFFA3142C)
}

/** The screen as it was when the egg began: whole, and split into its red and its other light. */
internal class Torn(val whole: GraphicsLayer, val red: GraphicsLayer, val rest: GraphicsLayer) {
    init {
        // Multiplied with each other, the two halves are the picture again; apart, they are not.
        red.colorFilter = ColorFilter.lighting(Color(0xFFFF0000), Color(0xFF00FFFF))
        rest.colorFilter = ColorFilter.lighting(Color(0xFF00FFFF), Color(0xFFFF0000))
        red.blendMode = BlendMode.Multiply
    }
}

/** The egg's texts, measured once. */
internal class EggTexts(
    val log: List<TextLayoutResult>,
    val title: TextLayoutResult,
    val hack: List<TextLayoutResult>,
    val notes: List<TextLayoutResult>,
    val fooled: TextLayoutResult,
    val line: TextLayoutResult,
)

/** The colours of the theme, for the ending. */
internal class EggColours(val ground: Color, val name: Color, val text: Color)

/** Draws the egg as it is [ms] after its start; the same moment always looks the same. */
internal fun DrawScope.egg(
    ms: Int,
    torn: Torn,
    texts: EggTexts,
    sign: Drawing,
    colours: EggColours,
) {
    when {
        ms < EggTimes.CRASH -> tear(ms, torn)
        ms < EggTimes.HACK -> crash(ms - EggTimes.CRASH, texts.log)
        ms < EggTimes.FOOLED -> hacked(ms, texts)
        else -> fooled(ms, texts, sign, colours)
    }
    if (ms >= EggTimes.COLLAPSE) return
    strips(ms)
    val flash = EggTimes.flash(ms)
    if (flash > 0f) {
        val dark = ms < EggTimes.CRASH
        drawRect(if (dark) EggInk.Night else EggInk.Chalk, alpha = flash)
    }
}

/** The egg without movement: the skull and its lines, then the ending (SPEC-lively-look 17). */
internal fun DrawScope.stillEgg(
    ms: Int,
    texts: EggTexts,
    sign: Drawing,
    colours: EggColours,
) {
    if (ms < EggTimes.STILL_HACK) {
        drawRect(EggInk.Night)
        intruder(1f, texts.hack.size.toFloat(), 0.99f, 0f, texts)
    } else {
        fooled(EggTimes.FOOLED + SETTLED_MS, texts, sign, colours)
    }
}

/** A number between -1 and 1 that looks like chance and is the same each time. */
private fun chance(a: Int, b: Int): Float = sin(a * 12.9898 + b * 78.233).toFloat()

/** The screen in bands that jump to the side, each with its colours apart, and blocks over it. */
private fun DrawScope.tear(ms: Int, torn: Torn) {
    val gone = ms.toFloat() / EggTimes.CRASH
    val step = ms / 70
    drawRect(EggInk.Night)
    translate(chance(step, 1) * 9.dp.toPx() * gone, chance(step, 2) * 9.dp.toPx() * gone) {
        for ((index, band) in Cuts.zipWithNext().withIndex()) {
            val top = size.height * band.first
            val bottom = size.height * band.second
            val calm = chance(index, step / 2) * gone * gone
            val shift = calm * size.width * 0.5f
            val apart = (2f + 20f * gone) * density * (0.5f + 0.5f * abs(chance(index, step)))
            clipRect(top = top, bottom = bottom) {
                translate(shift + apart / 2, 0f) { drawLayer(torn.rest) }
                translate(shift - apart / 2, 0f) { drawLayer(torn.red) }
            }
        }
        for (index in 0 until BLOCKS) {
            if (ms < 500 + index * 85) break
            val left = size.width * ((index * 0.33f) % 1f) - 20.dp.toPx()
            val top = size.height * ((index * 0.25f + index * 0.013f) % 1f)
            val block = Size((40 + index * 53 % 190).dp.toPx(), (8 + index * 31 % 46).dp.toPx())
            drawRect(BlockInk[index % BlockInk.size], Offset(left, top), block)
        }
    }
}

/** The log of the crash; its lines come one after the other. */
private fun DrawScope.crash(ms: Int, log: List<TextLayoutResult>) {
    drawRect(EggInk.Night)
    var y = 56.dp.toPx()
    log.forEachIndexed { index, line ->
        val at = if (index < 3) index * 150 else 450 + (index - 3) * 95
        if (ms < at) return
        val ink = if (index in LoudLines) EggInk.Red else EggInk.Chalk
        drawText(line, ink, Offset(18.dp.toPx(), y))
        y += line.size.height
    }
}

/** The intruder among falling notes; at its end the picture falls together to a line and a dot. */
private fun DrawScope.hacked(ms: Int, texts: EggTexts) {
    drawRect(EggInk.Night)
    val falls = (ms - EggTimes.COLLAPSE).toFloat() / (EggTimes.COLLAPSED - EggTimes.COLLAPSE)
    if (falls >= 1f) return
    val high = if (falls <= 0f) 1f else maxOf(0.006f, 1f - eased(falls / 0.6f))
    val wide = if (falls <= 0.6f) 1f else 1f - eased((falls - 0.6f) / 0.4f)
    withTransform({ scale(wide, high) }) {
        if (falls > 0f) drawRect(EggInk.Chalk, alpha = min(1f, falls * 1.6f))
        rain(ms, texts.notes)
        val since = ms - EggTimes.HACK
        val comes = since / 420f
        val typed = since.toFloat() / EggTimes.TYPED_LINE
        val fills = (ms - EggTimes.FILL) / 1_500f
        val filled =
            when {
                fills <= 0f -> 0f
                fills < 0.35f -> 0.61f * eased(fills / 0.35f)
                fills < 0.6f -> 0.61f + 0.03f * (fills - 0.35f) / 0.25f
                else -> 0.64f + 0.35f * eased((fills - 0.6f) / 0.4f)
            }
        val shakes = if (since in 260..780 || fills > 0f) 1f else 0f
        translate(
            chance(since / 60, 3) * 6.dp.toPx() * shakes,
            chance(since / 60, 4) * 4.dp.toPx() * shakes,
        ) {
            intruder(comes, typed, filled, chance(since / 60, 5) * shakes, texts)
        }
    }
}

/** Notes that fall in columns, each with a tail that gets darker. */
private fun DrawScope.rain(ms: Int, notes: List<TextLayoutResult>) {
    val side = 20.dp.toPx()
    val rows = (size.height / side).toInt() + TAIL
    val step = ms / 55
    for (column in 0..(size.width / side).toInt()) {
        val head = (step + column * 37) % (rows + column * 13 % 20)
        for (back in 0 until TAIL) {
            val row = head - back
            if (row < 0) break
            drawText(
                notes[(row * 7 + column * 5) % notes.size],
                if (column % 5 == 0) EggInk.Red else EggInk.Wine,
                Offset(column * side, row * side),
                alpha = 1f - back.toFloat() / TAIL,
            )
        }
    }
}

/**
 * The skull as far as it has come in ([comes]), the title with its colours apart, askew by [lean],
 * the lines as far as they are [typed], and the bar as far as it is [filled].
 */
private fun DrawScope.intruder(
    comes: Float,
    typed: Float,
    filled: Float,
    lean: Float,
    texts: EggTexts,
) {
    val skull = 132.dp.toPx()
    val gap = 22.dp.toPx()
    val pad = 14.dp.toPx()
    val left = 20.dp.toPx()
    val wide = size.width - 2 * left
    val lines = texts.hack.sumOf { it.size.height } + 2 * pad
    val bar = 22.dp.toPx()
    val all = skull + gap + texts.title.size.height + gap + lines + pad + bar
    var y = maxOf(12.dp.toPx(), (size.height - all) / 2)
    val centre = Offset(size.width / 2, y + skull / 2)
    scale(3f - 2f * eased(comes), centre) {
        translate(centre.x - skull / 2, y) {
            scale(skull / 100f, Offset.Zero) { skull(comes.coerceIn(0f, 1f)) }
        }
    }
    y += skull + gap
    val apart = (5f + 4f * lean) * density
    val at = Offset((size.width - texts.title.size.width) / 2, y)
    rotate(2f * lean) {
        drawText(texts.title, EggInk.Red, at + Offset(apart, 0f))
        drawText(texts.title, EggInk.Cyan, at - Offset(apart, 0f))
        drawText(texts.title, Color.White, at)
    }
    y += texts.title.size.height + gap
    drawRect(EggInk.Night, Offset(left, y), Size(wide, lines), alpha = 0.9f)
    drawRect(EggInk.Red, Offset(left, y), Size(wide, lines), style = Stroke(density))
    var line = y + pad
    texts.hack.forEachIndexed { index, text ->
        val shown = ((typed - index) * TYPE_SPEED).coerceIn(0f, 1f)
        clipRect(right = left + pad + text.size.width * shown) {
            drawText(text, EggInk.Rose, Offset(left + pad, line))
        }
        line += text.size.height
    }
    y += lines + pad
    val stroke = 2.dp.toPx()
    drawRect(EggInk.Night, Offset(left, y), Size(wide, bar))
    drawRect(EggInk.Red, Offset(left, y), Size(wide, bar), style = Stroke(stroke))
    val room = wide - 4 * stroke
    drawRect(
        EggInk.Red,
        Offset(left + 2 * stroke, y + 2 * stroke),
        Size(room * filled, bar - 4 * stroke),
    )
}

/** A skull on 100 by 100 units. */
private fun DrawScope.skull(alpha: Float) {
    val head =
        Path().apply {
            moveTo(50f, 6f)
            cubicTo(24f, 6f, 10f, 24f, 10f, 46f)
            cubicTo(10f, 60f, 16f, 69f, 25f, 74f)
            lineTo(25f, 86f)
            cubicTo(25f, 91f, 28f, 94f, 33f, 94f)
            lineTo(67f, 94f)
            cubicTo(72f, 94f, 75f, 91f, 75f, 86f)
            lineTo(75f, 74f)
            cubicTo(84f, 69f, 90f, 60f, 90f, 46f)
            cubicTo(90f, 24f, 76f, 6f, 50f, 6f)
            close()
        }
    val holes =
        Path().apply {
            moveTo(24f, 44f)
            lineTo(46f, 50f)
            cubicTo(46f, 59f, 41f, 63f, 35f, 63f)
            cubicTo(29f, 63f, 24f, 57f, 24f, 44f)
            moveTo(76f, 44f)
            lineTo(54f, 50f)
            cubicTo(54f, 59f, 59f, 63f, 65f, 63f)
            cubicTo(71f, 63f, 76f, 57f, 76f, 44f)
            moveTo(50f, 62f)
            lineTo(55f, 72f)
            lineTo(45f, 72f)
            close()
            for (x in listOf(36f, 48f, 60f)) {
                addRoundRect(RoundRect(Rect(x, 80f, x + 4f, 94f), CornerRadius(1f)))
            }
        }
    drawPath(head, EggInk.Red, alpha = alpha)
    drawPath(holes, EggInk.Night, alpha = alpha)
}

/** The ending: the app's sign springs up on the theme's own ground and says that it was a joke. */
private fun DrawScope.fooled(
    ms: Int,
    texts: EggTexts,
    sign: Drawing,
    colours: EggColours,
) {
    val since = ms - EggTimes.FOOLED
    val fade =
        1f - ((ms - EggTimes.FADE).toFloat() / (EggTimes.END - EggTimes.FADE)).coerceIn(0f, 1f)
    drawRect(EggInk.Night, alpha = fade)
    val light = (since / 450f).coerceIn(0f, 1f)
    drawRect(colours.ground, alpha = light * fade)
    val up = (since / 560f).coerceIn(0f, 1f)
    val grown = 0.4f + 0.6f * eased(up) + 0.08f * sin(PI * up).toFloat()
    val side = 170.dp.toPx()
    val gap = 10.dp.toPx()
    val all = side + 2 * gap + texts.fooled.size.height + texts.line.size.height
    var y = (size.height - all) / 2
    scale(grown) {
        // The sign has no alpha of its own: it goes when half the ending is gone.
        if (fade > 0.5f) {
            val left = (size.width - side) / 2
            inset(left, y, size.width - left - side, size.height - y - side) { sign() }
        }
        y += side + gap
        for ((text, ink) in listOf(texts.fooled to colours.name, texts.line to colours.text)) {
            val at = Offset((size.width - text.size.width) / 2, y)
            drawText(text, ink, at, alpha = up * fade)
            y += text.size.height + gap
        }
    }
}

/** Thin strips that flicker faster than the whole screen may (SPEC-lively-look 16). */
private fun DrawScope.strips(ms: Int) {
    val step = ms / 80
    val strip =
        Size(min(size.width, EggTimes.STRIP_WIDTH.dp.toPx()), EggTimes.STRIP_HEIGHT.dp.toPx())
    for (index in 0 until EggTimes.STRIPS) {
        if ((step * 7 + index * 3) % 5 >= 2) continue
        val y = size.height * ((index * 0.23f + 0.07f + step * index * 0.016f) % 1f)
        drawRect(StripInk[index % StripInk.size], Offset(0f, y), strip, alpha = 0.9f)
    }
}

private fun eased(progress: Float): Float = FastOutSlowInEasing.transform(progress.coerceIn(0f, 1f))

/** Where the bands of the torn screen begin and end, as shares of its height. */
private val Cuts =
    listOf(0f, .06f, .11f, .19f, .24f, .31f, .42f, .49f, .56f, .67f, .75f, .83f, .91f, 1f)
private const val BLOCKS = 16
private val BlockInk = listOf(EggInk.Red, EggInk.Cyan, EggInk.Night, EggInk.Violet)
private val StripInk = listOf(Color.White, EggInk.Cyan, EggInk.Chalk)

/** The lines of the log that are errors and warnings. */
private val LoudLines = setOf(2, 5, 6, 9)
private const val TAIL = 16

/** A line is typed in less than its time, and then waits for the next one. */
private const val TYPE_SPEED = 1.4f

/** Long enough after its beginning for the ending to stand still. */
private const val SETTLED_MS = 1_000
