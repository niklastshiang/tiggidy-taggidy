package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.identify.KeyStanding
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.parts.CookieShape
import ng.tshia.tiggidytaggidy.shell.status.StatusDetails
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.LocalTiggidyColors
import ng.tshia.tiggidytaggidy.shell.theme.schemeFor

/**
 * The picture of "Leave out": beside the folder a dashed one as soon as [some]thing is left out.
 */
@Composable
internal fun LeaveOutPicture(some: Boolean, modifier: Modifier = Modifier) {
    val ink = Ink(MaterialTheme.colorScheme, LocalTiggidyColors.current.good)
    Canvas(modifier.clearAndSetSemantics {}) { fit(158f, 66f) { folders(some, ink) } }
}

/** The picture of "Backup": what one phone knows goes to the other. */
@Composable
internal fun BackupPicture(modifier: Modifier = Modifier) {
    val ink = Ink(MaterialTheme.colorScheme, LocalTiggidyColors.current.good)
    Canvas(modifier.clearAndSetSemantics {}) { fit(162f, 82f) { twoPhones(ink) } }
}

/**
 * The picture of [place] as it is set now (SPEC-settings-tiles 2 and 3): the tile and the head of
 * its page draw the same one. The line beside it says the same, so a screen reader is not told.
 */
@Composable
internal fun PlacePicture(
    place: SettingsPlace,
    state: SettingsState,
    details: StatusDetails?,
    modifier: Modifier = Modifier,
) {
    val ink = Ink(MaterialTheme.colorScheme, LocalTiggidyColors.current.good)
    val silent = modifier.clearAndSetSemantics {}
    when (place) {
        SettingsPlace.BAR -> Canvas(silent) { segments(state.bar.map { it.on }, ink.main) }
        SettingsPlace.COVER ->
            Canvas(silent) { fit(130f, 90f) { cover(state.coverQuality, state.coverImprove, ink) } }
        SettingsPlace.LYRICS ->
            Canvas(silent) { fit(140f, 66f) { lyrics(readiness(state.models), ink) } }
        SettingsPlace.WORK ->
            Canvas(silent) { fit(162f, 86f) { modes(state.writeMode == WriteMode.MANUAL, ink) } }
        SettingsPlace.LEAVE_OUT ->
            LeaveOutPicture(state.leftOutFolders + state.leftOutSongs > 0, modifier)
        SettingsPlace.GENRE_MOOD ->
            Canvas(silent) { fit(129f, 76f) { sound(readiness(state.genreMood.rows), ink) } }
        SettingsPlace.ACOUSTID ->
            Canvas(silent) { fit(96f, 76f) { fingerprint(state.acoustId?.standing, ink) } }
        SettingsPlace.LOOK -> LookPicture(state, ink, silent)
        SettingsPlace.BACKUP -> BackupPicture(modifier)
        SettingsPlace.UNDO ->
            Canvas(silent) {
                fit(76f, 76f) { turnBack(if (state.hasUndoData) ink.main else ink.faint) }
            }
        SettingsPlace.RUNNING ->
            Canvas(silent) { fit(146f, 60f) { wave(details?.atWork == true, ink) } }
        SettingsPlace.SETUP ->
            Canvas(silent) { fit(132f, 84f) { ticks(state.requirements.map { it.met }, ink) } }
        SettingsPlace.ABOUT ->
            Box(silent, Alignment.Center) {
                Canvas(Modifier.matchParentSize()) {
                    fit(84f, 84f) { cookie(Offset(42f, 42f), 42f, ink.main) }
                }
                Text(
                    BuildConfig.VERSION_NAME,
                    color = ink.onMain,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
            }
    }
}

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

private fun DrawScope.cookie(centre: Offset, radius: Float, color: Color) {
    val outline = CookieShape().createOutline(Size(radius * 2, radius * 2), layoutDirection, this)
    translate(centre.x - radius, centre.y - radius) { drawOutline(outline, color) }
}

private fun round(width: Float) = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)

/** One segment for each item of the bar, as in a song's strip; outlined where it does not count. */
private fun DrawScope.segments(on: List<Boolean>, color: Color) {
    if (on.isEmpty()) return
    val gap = 5.dp.toPx()
    val line = 2.dp.toPx()
    val width = (size.width - gap * (on.size - 1)) / on.size
    on.forEachIndexed { index, counts ->
        val x = index * (width + gap)
        if (counts) {
            pill(color, x, 0f, width, size.height)
        } else {
            drawRoundRect(
                color,
                Offset(x + line / 2, line / 2),
                Size(width - line, size.height - line),
                CornerRadius((width - line) / 2),
                Stroke(line),
                alpha = 0.6f,
            )
        }
    }
}

/** A cover as large as it has to be, with its measure; without one where covers are left alone. */
private fun DrawScope.cover(quality: CoverQuality, measured: Boolean, ink: Ink) {
    val side =
        when (quality) {
            CoverQuality.OKAY -> 58f
            CoverQuality.NICE -> 74f
            CoverQuality.HUGE -> 90f
        }
    val left = 55f - side / 2
    val top = 45f - side / 2
    drawRoundRect(ink.soft, Offset(left, top), Size(side, side), CornerRadius(side * 0.22f))
    cookie(Offset(55f, 45f), side * 0.3f, if (measured) ink.main else ink.line)
    if (measured) {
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
        drawPath(bracket, ink.line, style = Stroke(2f))
    }
}

/** Three lines of lyrics; the sung one is filled as far as the models are [ready]. */
private fun DrawScope.lyrics(ready: Float, ink: Ink) {
    pill(ink.faint, 0f, 2f, 92f, 9f)
    pill(ink.soft, 0f, 25f, 140f, 15f)
    if (ready > 0f) pill(ink.main, 0f, 25f, maxOf(15f, SUNG * ready), 15f)
    pill(ink.faint, 0f, 54f, 112f, 9f)
}

/** The two ways to work, "Just do it" above "Ask first"; the chosen one is filled. */
private fun DrawScope.modes(asks: Boolean, ink: Ink) {
    for (second in listOf(false, true)) {
        val y = if (second) 48f else 0f
        val chosen = second == asks
        val mark = if (chosen) ink.onMain else ink.line
        if (chosen) {
            pill(ink.main, 0f, y, 162f, 38f)
        } else {
            drawRoundRect(
                ink.faint,
                Offset(1f, y + 1),
                Size(160f, 36f),
                CornerRadius(18f),
                Stroke(2f),
            )
        }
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
        drawPath(sign, mark, style = round(3f))
        if (second) drawCircle(mark, 2f, Offset(22.5f, y + 28.5f))
        pill(if (chosen) ink.onMain else ink.faint, 44f, y + 14.5f, if (second) 70f else 92f, 9f)
    }
}

/** A folder, and beside it a dashed one as soon as something [isOut]. */
private fun DrawScope.folders(isOut: Boolean, ink: Ink) {
    drawPath(folder(0f, 0f, 84f, 64f), ink.main)
    if (isOut) {
        val dashes = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))
        drawPath(folder(96f, 2f, 60f, 60f), ink.line, style = Stroke(2.5f, pathEffect = dashes))
    } else {
        drawPath(folder(96f, 2f, 60f, 60f), ink.faint)
    }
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

/** The old phone with its notes, an arrow, and the new one with a tick. */
private fun DrawScope.twoPhones(ink: Ink) {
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
    drawPath(arrow, ink.main, style = round(4f))
    drawRoundRect(ink.main, Offset(112f, 0f), Size(50f, 82f), CornerRadius(11f))
    val tick =
        Path().apply {
            moveTo(126f, 42f)
            lineTo(134f, 50f)
            lineTo(148f, 34f)
        }
    drawPath(tick, ink.onMain, style = round(4f))
}

/** A sound's bars, coloured as far as the models that hear it are [ready]. */
private fun DrawScope.sound(ready: Float, ink: Ink) {
    val coloured = ready * SoundBars.size
    SoundBars.forEachIndexed { index, height ->
        val color = if (index + 0.5f < coloured) ink.main else ink.faint
        pill(color, index * 17f, 38f - height / 2, 10f, height)
    }
}

/** The arches of a fingerprint: all coloured when connected, the inner ones while it waits. */
private fun DrawScope.fingerprint(standing: KeyStanding?, ink: Ink) {
    val inner =
        if (standing is KeyStanding.Connected || standing is KeyStanding.Waiting) ink.main
        else ink.line
    val outer = if (standing is KeyStanding.Connected) ink.main else ink.faint
    fun arch(radius: Float, down: Float, color: Color) {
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
        drawPath(path, color, style = round(5f))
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
private fun LookPicture(state: SettingsState, ink: Ink, modifier: Modifier) {
    val dark = MaterialTheme.colorScheme.surface.let { (it.red + it.green + it.blue) / 3 < 0.5f }
    val hues =
        remember(dark) {
            List(ColourBlocks.COUNT) { schemeFor(ColourBlocks.hue(it), dark).primary }
        }
    val own = state.colourBlock.takeIf { state.colours == ColourSource.OWN }
    Canvas(modifier) {
        if (size.width < size.height * ROOM_FOR_SONGS) {
            fit(100f, 100f) { colours(hues, own, ink) }
        } else {
            fit(250f, 125f) {
                groups(state.grouping, ink)
                withTransform({
                    translate(130f, 2.5f)
                    scale(1.2f, 1.2f, Offset.Zero)
                }) {
                    colours(hues, own, ink)
                }
            }
        }
    }
}

private fun DrawScope.colours(hues: List<Color>, own: Int?, ink: Ink) {
    hues.forEachIndexed { index, color ->
        val turn = 2 * PI * index / hues.size - PI / 2
        val at = Offset(50f + 41f * cos(turn).toFloat(), 50f + 41f * sin(turn).toFloat())
        drawCircle(color, if (index == own) 9f else 6.5f, at)
    }
    cookie(Offset(50f, 50f), 20f, ink.main)
}

private fun DrawScope.groups(grouping: Grouping, ink: Ink) {
    val perGroup =
        when (grouping) {
            Grouping.DAY -> 1
            Grouping.WEEK -> 2
            Grouping.MONTH -> 4
        }
    drawRoundRect(ink.ground, Offset(0f, 0f), Size(110f, 125f), CornerRadius(18f))
    var y = 10f
    var row = 0
    while (y < 104f) {
        if (row % perGroup == 0) {
            pill(ink.main, 10f, y, 44f, 7f)
            y += 12f
        }
        drawRoundRect(ink.soft, Offset(10f, y), Size(16f, 16f), CornerRadius(5f))
        pill(ink.faint, 32f, y + 3, 50f, 4f)
        pill(ink.faint, 32f, y + 10, 66f, 4f)
        y += 21f
        row++
    }
}

private fun DrawScope.turnBack(color: Color) {
    val path =
        Path().apply {
            moveTo(4f, 22f)
            lineTo(48f, 22f)
            cubicTo(80f, 22f, 80f, 70f, 48f, 70f)
            lineTo(12f, 70f)
            moveTo(21f, 5f)
            lineTo(4f, 22f)
            lineTo(21f, 39f)
        }
    drawPath(path, color, style = round(7f))
}

/** The wave of a progress bar while the app is at work, else a line at rest. */
private fun DrawScope.wave(atWork: Boolean, ink: Ink) {
    if (!atWork) {
        drawLine(ink.faint, Offset(3f, 30f), Offset(143f, 30f), 6f, StrokeCap.Round)
        return
    }
    val path =
        Path().apply {
            moveTo(3f, 30f)
            for (step in 0 until 4) {
                val x = 3f + step * 19f
                val up = if (step % 2 == 0) -17f else 17f
                quadraticTo(x + 9.5f, 30f + up, x + 19f, 30f)
            }
        }
    drawPath(path, ink.main, style = round(6f))
    drawLine(ink.faint, Offset(92f, 30f), Offset(143f, 30f), 6f, StrokeCap.Round)
}

/** Three requirements, the ones that are not met first. */
private fun DrawScope.ticks(met: List<Boolean>, ink: Ink) {
    met.sorted().take(3).forEachIndexed { index, done ->
        val y = 12f + index * 30f
        drawCircle(if (done) ink.good else ink.bad, 11f, Offset(12f, y))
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
        drawPath(sign, ink.ground, style = round(2.6f))
        pill(ink.faint, 34f, y - 4.5f, TickLines[index], 9f)
    }
}

/** How far the sung line is filled when every model is there. */
private const val SUNG = 84f
private const val ARCH = 4f / 3f
private const val ROOM_FOR_SONGS = 1.7f
private val SoundBars = listOf(26f, 52f, 74f, 44f, 64f, 34f, 54f, 22f)
private val TickLines = listOf(92f, 68f, 82f)
