package ng.tshia.tiggidytaggidy.shell.wrapup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.WrapKind
import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber
import ng.tshia.tiggidytaggidy.shell.parts.asLabel
import ng.tshia.tiggidytaggidy.shell.parts.screenLocale

/** What every page draws with. */
internal class WrapScene(
    val clock: StoryClock,
    val words: WrapWords,
    val look: WrapLook,
    /** The page is a picture to share: nothing on it can be tapped (SPEC-wrap-up 16). */
    val still: Boolean = false,
)

/** A release of the tour: its number and its catcher. */
data class TourStop(val release: ReleaseNumber, val catcher: String)

private val Side = 28.dp

/** The room of a page: its texts at the top and the bottom, its picture between them. */
@Composable
private fun PageRoom(scene: WrapScene, content: @Composable ColumnScope.() -> Unit) =
    Column(
        Modifier.fillMaxSize()
            .padding(
                // A picture has no buttons at its top, and the app's name at its foot.
                top = if (scene.still) 12.dp else 60.dp,
                bottom = if (scene.still) 48.dp else 32.dp,
            ),
        content = content,
    )

/** Drawn, and said elsewhere or of no use to a screen reader. */
private fun Modifier.hidden(): Modifier = clearAndSetSemantics {}

private val Texts = Modifier.padding(horizontal = Side)

/** The kick line stays clear of the buttons at the top. */
private val KickRoom = Modifier.padding(start = Side, end = 112.dp)

@Composable
internal fun OpeningPage(up: WrapUp, scene: WrapScene) {
    val (clock, words, look) = Triple(scene.clock, scene.words, scene.look)
    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val side = maxWidth * 1.22f
            // It stays below the texts, however low the page is.
            val down = maxOf(side * 0.36f, side - maxHeight * 0.42f)
            Vinyl(
                clock,
                Modifier.align(Alignment.BottomCenter).offset(y = down).requiredSize(side),
            )
        }
        PageRoom(scene) {
            Kick(
                if (up.span.finished) {
                    stringResource(R.string.wrap_opening_day, words.date(up.span.day))
                } else {
                    stringResource(R.string.wrap_opening_so_far)
                },
                look,
                KickRoom.padding(top = 40.dp).comesIn(clock, 0),
            )
            Title(
                stringResource(R.string.wrap_opening_title),
                look,
                Texts.padding(top = 10.dp, bottom = 14.dp).comesIn(clock, 1),
                sizes = listOf(84.sp, 72.sp, 60.sp, 48.sp),
                weight = 1000,
            )
            Body(
                stringResource(R.string.wrap_opening_text, words.monthAndYear(up.since)),
                look,
                Texts.comesIn(clock, 2),
            )
            if (scene.still) Signature(up, look, Texts.padding(top = 4.dp))
        }
    }
}

/** A record that turns; its shine makes the turning seen. */
@Composable
private fun Vinyl(clock: StoryClock, modifier: Modifier) {
    val black = Color(0xFF1B1026)
    val shine = Color(0xFF4B3A63)
    Canvas(modifier.graphicsLayer { rotationZ = clock.round(6_000) * 360 }) {
        val r = size.minDimension / 2
        drawCircle(black, r)
        drawCircle(
            Brush.sweepGradient(
                0f to black,
                0.05f to shine,
                0.14f to black,
                0.5f to black,
                0.57f to shine,
                0.66f to black,
                1f to black,
            ),
            r,
        )
        var groove = r * 0.42f
        while (groove < r) {
            drawCircle(Color(0x66000000), groove, style = Stroke(1.dp.toPx()))
            groove += 8.dp.toPx()
        }
        drawCircle(Color(0xFFFF3D81), r * 0.38f)
        drawCircle(Color(0xFFFFD36B), r * 0.18f)
        drawCircle(Color(0xFF12063B), r * 0.06f)
    }
}

@Composable
internal fun NewSongsPage(new: NewSongs, scene: WrapScene) {
    val (clock, words, look) = Triple(scene.clock, scene.words, scene.look)
    val phrase = pluralStringResource(R.plurals.wrap_new_songs, new.songs, new.songs)
    PageRoom(scene) {
        Kick(stringResource(R.string.wrap_new_kick), look, KickRoom.comesIn(clock, 0))
        BigNumber(new.songs, phrase, look, clock, words, Texts)
        FitText(
            besideTheNumber(phrase),
            look.ink,
            listOf(32.sp, 26.sp),
            900,
            1,
            Texts.comesIn(clock, 1).hidden(),
        )
        new.best?.let {
            Body(
                stringResource(
                    R.string.wrap_new_best,
                    words.monthFirst(it.month),
                    pluralStringResource(R.plurals.wrap_songs, it.songs, it.songs),
                ),
                look,
                Texts.padding(top = 14.dp).comesIn(clock, 3),
            )
        }
        Spacer(Modifier.height(20.dp))
        if (new.months.size > 1) {
            MonthWave(new, clock, Modifier.weight(1f).fillMaxWidth())
            Row(Modifier.fillMaxWidth().padding(top = 8.dp).hidden()) {
                for (month in new.months) {
                    Text(
                        words.monthLetter(month.month),
                        Modifier.weight(1f),
                        color = look.ink,
                        style = wrapStyle(15.sp, 900),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/** The new songs as a wave over the months, with a dot on the strongest one. */
@Composable
private fun MonthWave(new: NewSongs, clock: StoryClock, modifier: Modifier) {
    Canvas(modifier) {
        val most = max(1, new.months.maxOf { it.songs })
        val grown = clock.entered(2, duration = 1_000).coerceAtLeast(0f)
        val step = size.width / new.months.size
        val top = 14.dp.toPx()
        val points =
            new.months.mapIndexed { i, month ->
                val high = 0.06f + 0.86f * month.songs / most
                Offset(step * (i + 0.5f), size.height - (size.height - top) * high * grown)
            }
        val wave = Path()
        wave.moveTo(0f, size.height)
        wave.lineTo(0f, points.first().y)
        wave.lineTo(points.first().x, points.first().y)
        for ((from, to) in points.zipWithNext()) {
            val x = (from.x + to.x) / 2
            wave.cubicTo(x, from.y, x, to.y, to.x, to.y)
        }
        wave.lineTo(size.width, points.last().y)
        wave.lineTo(size.width, size.height)
        wave.close()
        drawPath(wave, Brush.verticalGradient(listOf(Violet, Magenta)))
        val best = new.months.indexOfFirst { it == new.best }
        if (best >= 0) {
            val dot = clock.entered(9).coerceAtLeast(0f)
            drawCircle(Color.White, 9.dp.toPx() * dot, points[best])
        }
    }
}

@Composable
internal fun HoursPage(hours: Hours, scene: WrapScene) {
    val (clock, words, look) = Triple(scene.clock, scene.words, scene.look)
    PageRoom(scene) {
        Kick(stringResource(R.string.wrap_hours_kick), look, KickRoom.comesIn(clock, 0))
        Title(stringResource(hours.part.title), look, Texts.comesIn(clock, 1))
        Body(
            stringResource(
                R.string.wrap_hours_share,
                words.percent(hours.percent),
                words.hour(hours.from),
                words.hour(hours.from + STRONG_HOURS),
            ),
            look,
            Texts.padding(top = 10.dp).comesIn(clock, 2),
        )
        HourClock(hours, clock, look, Modifier.weight(1f).fillMaxWidth().padding(24.dp))
        Column(Texts.comesIn(clock, 10)) {
            Body(
                stringResource(
                    R.string.wrap_hours_best,
                    words.hour(hours.best),
                    hours.perHour[hours.best].let {
                        pluralStringResource(R.plurals.wrap_songs, it, it)
                    },
                ),
                look,
            )
            hours.quiet?.let { (from, length) ->
                Body(
                    stringResource(
                        R.string.wrap_hours_quiet,
                        words.hour(from),
                        words.hour(from + length),
                    ),
                    look,
                )
            }
        }
    }
}

/** A clock of 24 hours with a ray for each, as long as there are songs in it. */
@Composable
private fun HourClock(hours: Hours, clock: StoryClock, look: WrapLook, modifier: Modifier) {
    Box(modifier.hidden(), contentAlignment = Alignment.Center) {
        val most = max(1, hours.perHour.max())
        BoxWithConstraints(contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth, maxHeight)
            Canvas(Modifier.size(side)) {
                val inner = size.minDimension * 0.24f
                val longest = size.minDimension * 0.5f - inner - 8.dp.toPx()
                val wide = size.minDimension * 0.05f
                for ((hour, songs) in hours.perHour.withIndex()) {
                    val came = clock.entered(hour, step = 35, duration = 900)
                    // At rest every ray keeps still; the strong ones breathe.
                    val breath =
                        if (hours.strong(hour)) 0.05f * clock.sway(2_600, hour * 90) else 0f
                    val angle = (hour * 15 - 90) * PI / 180
                    val towards = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                    val length = longest * (songs.toFloat() / most) * (came - breath)
                    drawLine(
                        (if (hours.strong(hour)) Gold else Pink).copy(
                            alpha = came.coerceIn(0f, 1f),
                        ),
                        center + towards * inner,
                        center + towards * (inner + max(0f, length)),
                        wide,
                        StrokeCap.Round,
                    )
                }
            }
            for ((hour, at) in
                listOf(
                    0 to Alignment.TopCenter,
                    6 to Alignment.CenterEnd,
                    12 to Alignment.BottomCenter,
                    18 to Alignment.CenterStart,
                )) {
                Box(Modifier.size(side * 0.38f), contentAlignment = at) {
                    Text("$hour", color = look.ink, style = wrapStyle(15.sp, 800))
                }
            }
        }
    }
}

/** Where a circle's middle is on a field of 412 by [FIELD] and how large it is at most. */
private class Spot(val x: Int, val y: Int, val size: Int)

private const val FIELD_WIDE = 412f
private const val FIELD = 440f

private val ActSpots =
    listOf(
        Spot(112, 126, 184),
        Spot(300, 88, 150),
        Spot(304, 246, 138),
        Spot(110, 306, 128),
        Spot(238, 376, 118),
    )

private val GenreSpots =
    listOf(
        Spot(122, 130, 206),
        Spot(306, 196, 164),
        Spot(118, 310, 140),
        Spot(262, 356, 122),
        Spot(322, 58, 104),
    )

/** Circles that float, the first the largest; [circle] draws the [Spot]'s inside. */
@Composable
private fun Circles(
    counted: List<Counted>,
    spots: List<Spot>,
    clock: StoryClock,
    modifier: Modifier,
    circle: @Composable (index: Int, side: Dp) -> Unit,
) {
    BoxWithConstraints(modifier) {
        val scale = min(maxWidth.value / FIELD_WIDE, maxHeight.value / FIELD)
        val left = (maxWidth.value - FIELD_WIDE * scale) / 2
        val top = (maxHeight.value - FIELD * scale) / 2
        val most = max(1, counted.first().songs)
        for ((i, one) in counted.withIndex()) {
            val spot = spots[i]
            val side = spot.size * (0.78f + 0.22f * one.songs / most) * scale
            Box(
                Modifier.offset(
                        (left + spot.x * scale - side / 2).dp,
                        (top + spot.y * scale - side / 2).dp,
                    )
                    .floats(clock, i)
                    .popsUp(clock, i + 1),
            ) {
                circle(i, side.dp)
            }
        }
    }
}

@Composable
private fun CircleText(
    name: String,
    below: String,
    ink: Color,
    side: Dp,
    ground: Brush,
    shine: Boolean,
) {
    Column(
        Modifier.size(side)
            .clip(CircleShape)
            .background(ground)
            .drawBehind {
                if (shine) {
                    val at = Offset(size.width * 0.32f, size.height * 0.28f)
                    drawCircle(
                        Brush.radialGradient(
                            listOf(Color(0x88FFFFFF), Color(0x00FFFFFF)),
                            at,
                            size.width * 0.5f,
                        ),
                    )
                }
            }
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = side * 0.09f),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // A circle does not grow with the letters of the phone, so neither does what is in it.
        val letters = LocalDensity.current.fontScale
        val large = side.value / 7.5f
        FitText(
            name,
            ink,
            listOf(large, large * 0.85f, large * 0.7f, large * 0.6f).map { (it / letters).sp },
            900,
            2,
            align = TextAlign.Center,
        )
        Text(
            below,
            Modifier.padding(top = 2.dp),
            color = ink,
            style = wrapStyle((13 / letters).sp, 800),
            maxLines = 1,
        )
    }
}

@Composable
internal fun ActsPage(acts: Acts, scene: WrapScene) {
    val (clock, words, look) = Triple(scene.clock, scene.words, scene.look)
    val first = acts.acts.first()
    PageRoom(scene) {
        Kick(stringResource(R.string.wrap_acts_kick), look, KickRoom.comesIn(clock, 0))
        Title(stringResource(R.string.wrap_acts_title), look, Texts.comesIn(clock, 1))
        Body(
            stringResource(
                R.string.wrap_acts_text,
                first.name,
                pluralStringResource(R.plurals.wrap_songs, first.songs, first.songs),
            ),
            look,
            Texts.padding(top = 10.dp).comesIn(clock, 2),
        )
        Circles(acts.acts, ActSpots, clock, Modifier.weight(1f).fillMaxWidth()) { i, side ->
            CircleText(
                acts.acts[i].name,
                acts.acts[i].songs.let { pluralStringResource(R.plurals.wrap_songs, it, it) },
                Color.White,
                side,
                diagonal(ActColours[i]),
                shine = false,
            )
        }
        Body(
            stringResource(R.string.wrap_acts_share, words.percent(acts.percent)),
            look,
            Texts.comesIn(clock, 9),
        )
    }
}

@Composable
internal fun SoundPage(sound: Sound, scene: WrapScene, moodWord: @Composable (String) -> String) {
    val (clock, words, look) = Triple(scene.clock, scene.words, scene.look)
    val moods = sound.moods.map { moodWord(it) }
    PageRoom(scene) {
        Kick(stringResource(R.string.wrap_sound_kick), look, KickRoom.comesIn(clock, 0))
        Title(
            if (moods.isEmpty()) sound.genres.first().name else moods.joinToString(" · "),
            look,
            Texts.comesIn(clock, 1),
        )
        Circles(sound.genres, GenreSpots, clock, Modifier.weight(1f).fillMaxWidth()) { i, side ->
            CircleText(
                sound.genres[i].name,
                words.percent(sound.genres[i].songs),
                Color(0xFF2A0640),
                side,
                diagonal(GenreColours[i]),
                shine = true,
            )
        }
        sound.new?.let { new ->
            Column(Texts.comesIn(clock, 7)) {
                FitText(
                    stringResource(R.string.wrap_sound_new, new.name),
                    look.ink,
                    listOf(24.sp, 20.sp, 17.sp),
                    900,
                    2,
                )
                Body(
                    stringResource(
                        R.string.wrap_sound_new_text,
                        words.month(new.since),
                        pluralStringResource(R.plurals.wrap_songs, new.songs, new.songs),
                    ),
                    look,
                    Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
internal fun PulsePage(pulse: Pulse, scene: WrapScene) {
    val (clock, words, look) = Triple(scene.clock, scene.words, scene.look)
    PageRoom(scene) {
        Kick(stringResource(R.string.wrap_pulse_kick), look, KickRoom.comesIn(clock, 0))
        Row(Texts, verticalAlignment = Alignment.Bottom) {
            BigNumber(
                pulse.median,
                "${pulse.median} $BPM",
                look,
                clock,
                words,
                Modifier.weight(1f, fill = false),
            )
            Text(
                BPM,
                Modifier.padding(start = 10.dp, bottom = 14.dp).hidden(),
                color = look.ink,
                style = wrapStyle(30.sp, 900),
                maxLines = 1,
                softWrap = false,
            )
        }
        Body(
            stringResource(R.string.wrap_pulse_text),
            look,
            Texts.padding(top = 4.dp).comesIn(clock, 2),
        )
        Column(Modifier.weight(1f).then(Texts).padding(vertical = 22.dp).hidden()) {
            Equaliser(pulse, clock, Modifier.weight(1f).fillMaxWidth())
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                for (step in pulse.spread.indices) {
                    Box(
                        Modifier.weight(1f).wrapContentWidth(unbounded = true),
                        contentAlignment = Alignment.Center,
                    ) {
                        val bpm = SPREAD_FIRST + step * SPREAD_WIDTH
                        if (bpm % SPREAD_FIRST == 0) {
                            Text("$bpm", color = look.ink, style = wrapStyle(16.sp, 900))
                        }
                    }
                }
            }
        }
        Column(Texts.comesIn(clock, 5)) {
            val (fast, fastest) = pulse.fastest
            val (calm, calmest) = pulse.calmest
            Body(stringResource(R.string.wrap_pulse_fastest, fast, "$fastest"), look)
            Body(stringResource(R.string.wrap_pulse_calmest, calm, "$calmest"), look)
        }
    }
}

/** The spread of the tempo as bars that bounce once per beat of the median. */
@Composable
private fun Equaliser(pulse: Pulse, clock: StoryClock, modifier: Modifier) {
    Canvas(modifier) {
        val most = max(1, pulse.spread.max())
        val gap = 5.dp.toPx()
        val wide = (size.width - gap * (pulse.spread.size - 1)) / pulse.spread.size
        val beat = MINUTE_MS / pulse.median
        for ((i, songs) in pulse.spread.withIndex()) {
            val bounce = if (clock.moves) 0.86f + 0.14f * clock.sway(beat, i * 70) else 1f
            val high =
                max(wide, size.height * songs / most) *
                    bounce *
                    clock.entered(i, step = 40).coerceIn(0f, 1f)
            drawRoundRect(
                Brush.verticalGradient(listOf(Magenta, Violet)),
                Offset(i * (wide + gap), size.height - high),
                Size(wide, high),
                CornerRadius(wide / 2),
            )
        }
    }
}

@Composable
internal fun DecadesPage(decades: Decades, scene: WrapScene) {
    val (clock, words, look) = Triple(scene.clock, scene.words, scene.look)
    val count = decades.decades.size
    PageRoom(scene) {
        Kick(stringResource(R.string.wrap_decades_kick), look, KickRoom.comesIn(clock, 0))
        Title(
            pluralStringResource(R.plurals.wrap_decades_title, count, count),
            look,
            Texts.comesIn(clock, 1),
        )
        val most = decades.decades.maxOf { it.second }
        Column(
            Modifier.weight(1f).then(Texts).padding(vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            for ((i, decade) in decades.decades.withIndex()) {
                DecadeBar(decade, most, i, scene, Modifier.weight(1f, fill = false).height(56.dp))
            }
        }
        Column(Texts.comesIn(clock, 8)) {
            val (title, year) = decades.oldest
            Body(stringResource(R.string.wrap_decades_oldest, title, "$year"), look)
            decades.percentNow?.let {
                Body(stringResource(R.string.wrap_decades_now, words.percent(it)), look)
            }
        }
    }
}

@Composable
private fun DecadeBar(
    decade: Pair<Int, Int>,
    most: Int,
    index: Int,
    scene: WrapScene,
    modifier: Modifier,
) {
    val (start, songs) = decade
    Row(
        modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$start",
            Modifier.widthIn(min = 56.dp),
            color = scene.look.ink,
            style = wrapStyle(18.sp, 900),
            maxLines = 1,
        )
        val colours = DecadeColours[index % DecadeColours.size]
        Box(
            Modifier.weight(1f).fillMaxHeight().padding(start = 4.dp).drawBehind {
                val whole = max(size.height * 1.2f, size.width * songs / most)
                val wide = whole * scene.clock.entered(index, duration = 900).coerceIn(0.12f, 1.02f)
                drawRoundRect(
                    Brush.horizontalGradient(colours),
                    size = Size(min(wide, size.width), size.height),
                    cornerRadius = CornerRadius(size.height / 2),
                )
            },
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                scene.words.number(songs),
                Modifier.padding(start = 18.dp),
                color = Color(0xFF04122E),
                style = wrapStyle(18.sp, 900),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
internal fun StudioPage(studio: StudioWork, scene: WrapScene) {
    val (clock, words, look) = Triple(scene.clock, scene.words, scene.look)
    val phrase = pluralStringResource(R.plurals.wrap_improvements, studio.total, studio.total)
    PageRoom(scene) {
        Kick(stringResource(R.string.wrap_studio_kick), look, KickRoom.comesIn(clock, 0))
        FitText(
            asLabel(besideTheNumber(phrase), screenLocale),
            look.ink,
            listOf(32.sp, 26.sp, 22.sp),
            900,
            1,
            Texts.comesIn(clock, 1).hidden(),
        )
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(vertical = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Ring(studio, clock, Modifier.fillMaxSize())
            BigNumber(
                studio.total,
                phrase,
                look,
                clock,
                words,
                sizes = listOf(52.sp, 40.sp, 32.sp),
                modifier = Modifier.widthIn(max = 170.dp),
            )
        }
        Column(
            Texts.comesIn(clock, 5),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (row in studio.kinds.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    for ((kind, n) in row) {
                        StudioKind(kind, words.number(n), look, Modifier.weight(1f))
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        studio.complete?.let { (then, now) ->
            Column(Texts.padding(top = 22.dp).comesIn(clock, 7)) {
                Body(
                    stringResource(
                        R.string.wrap_studio_complete,
                        words.percent(then),
                        words.percent(now),
                    ),
                    look,
                )
                CompleteBar(then, now, clock, look)
            }
        }
    }
}

@Composable
private fun StudioKind(kind: WrapKind, n: String, look: WrapLook, modifier: Modifier) {
    Row(
        modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(14.dp).background(kind.colour, CircleShape))
        Text(
            asLabel(stringResource(kind.title), screenLocale),
            Modifier.weight(1f),
            color = look.ink,
            style = wrapStyle(15.sp, 800).copy(lineHeight = 18.sp),
        )
        Text(n, color = look.ink, style = wrapStyle(15.sp, 900), maxLines = 1)
    }
}

/** The improvements by kind as a ring that closes. */
@Composable
private fun Ring(studio: StudioWork, clock: StoryClock, modifier: Modifier) {
    Canvas(modifier) {
        val wide = 34.dp.toPx()
        val side = min(size.minDimension, 262.dp.toPx()) - wide
        val corner = Offset((size.width - side) / 2, (size.height - side) / 2)
        val space = if (studio.kinds.size > 1) 2f else 0f
        var from = -90f
        for ((i, one) in studio.kinds.withIndex()) {
            val whole = 360f * one.second / studio.total
            val grown = clock.since(i * 140, 1_100).let { 1 - (1 - it) * (1 - it) }
            drawArc(
                one.first.colour,
                from,
                max(0.5f, whole - space) * grown,
                useCenter = false,
                topLeft = corner,
                size = Size(side, side),
                style = Stroke(wide),
            )
            from += whole
        }
    }
}

@Composable
private fun CompleteBar(then: Int, now: Int, clock: StoryClock, look: WrapLook) {
    Canvas(Modifier.padding(top = 8.dp).fillMaxWidth().height(26.dp)) {
        val round = CornerRadius(size.height / 2)
        drawRoundRect(look.ink.copy(alpha = 0.2f), cornerRadius = round)
        val far = clock.since(500, 1_600).let { 1 - (1 - it) * (1 - it) }
        val share = (then + (now - then) * far) / 100f
        drawRoundRect(
            Brush.horizontalGradient(listOf(Violet, Magenta)),
            size = Size(max(size.height, size.width * share), size.height),
            cornerRadius = round,
        )
    }
}

@Composable
internal fun TourPage(stops: List<TourStop>, scene: WrapScene, onRelease: (ReleaseNumber) -> Unit) {
    val (clock, look) = scene.clock to scene.look
    PageRoom(scene) {
        Kick(stringResource(R.string.wrap_tour_kick), look, KickRoom.comesIn(clock, 0))
        Title(
            stringResource(R.string.wrap_tour_title),
            look,
            Texts.padding(top = 4.dp, bottom = 16.dp).comesIn(clock, 1),
            sizes = listOf(46.sp, 40.sp, 34.sp, 28.sp),
            weight = 1000,
        )
        for ((i, stop) in stops.takeLast(TOUR_SHOWN).withIndex()) {
            Row(
                Texts.fillMaxWidth()
                    .comesIn(clock, i + 2)
                    .drawBehind {
                        drawLine(
                            look.ink.copy(alpha = 0.22f),
                            Offset.Zero,
                            Offset(size.width, 0f),
                            2.dp.toPx(),
                        )
                    }
                    .then(
                        if (scene.still) Modifier
                        else Modifier.clickable(role = Role.Button) { onRelease(stop.release) },
                    )
                    .heightIn(min = 48.dp)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${stop.release}",
                    Modifier.width(64.dp),
                    color = look.ink,
                    style = wrapStyle(19.sp, 1000),
                    maxLines = 1,
                )
                Text(
                    stop.catcher,
                    Modifier.weight(1f),
                    color = look.ink,
                    style = wrapStyle(17.sp, 800).copy(lineHeight = 21.sp),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        if (!scene.still) {
            Body(stringResource(R.string.wrap_tour_hint), look, Texts.comesIn(clock, 10))
        }
    }
}

/** The card of the last page. */
@Composable
internal fun FinaleCard(up: WrapUp, scene: WrapScene, modifier: Modifier = Modifier) {
    val ink = Color(0xFF1C0633)
    val words = scene.words
    Column(
        modifier
            .clip(RoundedCornerShape(36.dp))
            .drawBehind {
                val move = scene.clock.sway(14_000) * size.width * 0.5f
                drawRect(
                    Brush.linearGradient(
                        0f to Color(0xFFFFE07A),
                        0.55f to Color(0xFFFF9EC7),
                        1f to Color(0xFFA9B8FF),
                        start = Offset(-move, -move),
                        end = Offset(size.width * 1.4f - move, size.height * 1.3f - move),
                    ),
                )
            }
            .padding(24.dp),
    ) {
        FitText(
            stringResource(
                R.string.wrap_type,
                stringResource(up.dayPart.title),
                stringResource(up.taste.words),
            ),
            ink,
            listOf(40.sp, 34.sp, 29.sp, 25.sp),
            1000,
            4,
            Modifier.padding(bottom = 14.dp),
        )
        val rows = buildList {
            if (up.songs > 0) add(R.string.wrap_row_songs to words.number(up.songs))
            up.acts?.let { add(R.string.wrap_row_act to it.acts.first().name) }
            up.sound?.let { add(R.string.wrap_row_sound to it.genres.first().name) }
            up.pulse?.let { add(R.string.wrap_row_pulse to "${it.median} $BPM") }
            up.hours?.let { add(R.string.wrap_row_hour to words.hour(it.best)) }
            if (up.improvements > 0) {
                add(R.string.wrap_row_improvements to words.number(up.improvements))
            }
        }
        for ((name, value) in rows) {
            Row(
                Modifier.fillMaxWidth()
                    .drawBehind {
                        drawLine(
                            ink.copy(alpha = 0.13f),
                            Offset.Zero,
                            Offset(size.width, 0f),
                            2.dp.toPx(),
                        )
                    }
                    .semantics(mergeDescendants = true) {}
                    .padding(vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(name), color = ink, style = wrapStyle(17.sp, 800))
                Text(
                    value,
                    Modifier.weight(1f),
                    color = ink,
                    style = wrapStyle(17.sp, 1000),
                    textAlign = TextAlign.End,
                )
            }
        }
        Text(
            signature(up),
            Modifier.padding(top = 8.dp),
            color = ink,
            style = wrapStyle(14.sp, 900),
        )
    }
}

@Composable
internal fun FinalePage(
    up: WrapUp,
    scene: WrapScene,
    onDone: () -> Unit,
    onShare: () -> Unit,
) {
    val (clock, look) = scene.clock to scene.look
    Box(Modifier.fillMaxSize()) {
        if (clock.moves) Confetti(clock)
        PageRoom(scene) {
            Kick(stringResource(R.string.wrap_finale_kick), look, KickRoom.comesIn(clock, 0))
            Box(Texts.padding(top = 12.dp).weight(1f), contentAlignment = Alignment.Center) {
                FinaleCard(up, scene, Modifier.fillMaxWidth().comesIn(clock, 1))
            }
            if (scene.still) return@PageRoom
            Row(
                Texts.padding(top = 16.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PageButton(
                    stringResource(R.string.dialog_close),
                    Color.White,
                    Color.Transparent,
                    Modifier.weight(1f),
                    onDone,
                )
                PageButton(
                    stringResource(R.string.wrap_share),
                    Color(0xFF2B0A57),
                    Color.White,
                    Modifier.weight(1f),
                    onShare,
                )
            }
        }
    }
}

/** Whose numbers these are, on the card and on every picture that is shared. */
@Composable
private fun signature(up: WrapUp): String =
    "${stringResource(R.string.channel_wrap_up)} ${up.span.year} · " +
        stringResource(R.string.app_name)

@Composable
internal fun Signature(up: WrapUp, look: WrapLook, modifier: Modifier = Modifier) =
    Text(signature(up), modifier, color = look.ink, style = wrapStyle(15.sp, 900))

@Composable
private fun PageButton(
    text: String,
    ink: Color,
    ground: Color,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier
            .clip(shape)
            .background(ground)
            .drawBehind {
                val line = 2.dp.toPx()
                drawRoundRect(
                    Color.White,
                    Offset(line / 2, line / 2),
                    Size(size.width - line, size.height - line),
                    CornerRadius(size.height / 2),
                    Stroke(line),
                )
            }
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        FitText(text, ink, listOf(17.sp, 15.sp, 13.sp), 900, 2, align = TextAlign.Center)
    }
}

@Composable
private fun Confetti(clock: StoryClock) {
    Canvas(Modifier.fillMaxSize()) {
        repeat(PIECES) { i ->
            val fall = clock.round(4_500, i * 370)
            val x = (i * 61 % 400) / 400f * size.width + fall * 40.dp.toPx()
            val y = -20.dp.toPx() + fall * (size.height + 60.dp.toPx())
            confetto(ConfettiColours[i % ConfettiColours.size], Offset(x, y), fall * 720f)
        }
    }
}

private fun DrawScope.confetto(colour: Color, at: Offset, turned: Float) =
    rotate(turned, at) {
        drawRoundRect(
            colour,
            at,
            Size(10.dp.toPx(), 18.dp.toPx()),
            CornerRadius(4.dp.toPx()),
        )
    }

private fun diagonal(colours: List<Color>) =
    Brush.linearGradient(colours, Offset.Zero, Offset.Infinite)

private fun pair(from: Long, to: Long) = listOf(Color(from), Color(to))

private val Violet = Color(0xFF5B1FD1)
private val Magenta = Color(0xFFE0106A)
private val Gold = Color(0xFFFFD36B)
private val Pink = Color(0xFFFF7FB0)

private val ActColours =
    listOf(
        pair(0xFFD81B7A, 0xFFC94A17),
        pair(0xFF5B1FD1, 0xFFA626B4),
        pair(0xFF0B57C9, 0xFF0F6F94),
        pair(0xFFA3154F, 0xFFC73A24),
        pair(0xFF13695A, 0xFF146D7B),
    )

private val GenreColours =
    listOf(
        pair(0xFFFFD36B, 0xFFFF8F5A),
        pair(0xFFFFA3D1, 0xFFFF6FAE),
        pair(0xFF8FF0D0, 0xFF4FC9E8),
        pair(0xFFC9B6FF, 0xFF9D8BFF),
        pair(0xFFFFF2A8, 0xFFFFD36B),
    )

private val DecadeColours =
    listOf(
        pair(0xFFFFD36B, 0xFFFFB03B),
        pair(0xFFFFB27A, 0xFFFF8A5C),
        pair(0xFFFF9EC7, 0xFFFF7FB0),
        pair(0xFFD9B3FF, 0xFFB79BFF),
        pair(0xFF9FD0FF, 0xFF7FE0F5),
        pair(0xFF9DFFD0, 0xFFD8FF8A),
    )

private val ConfettiColours = listOf(Gold, Pink, Color(0xFF7FE0F5), Color(0xFF9DFFD0))

private val WrapKind.colour: Color
    get() =
        when (this) {
            WrapKind.LYRICS -> Violet
            WrapKind.COVER -> Magenta
            WrapKind.GENRE_MOOD -> Color(0xFF0B57C9)
            WrapKind.TAGS -> Color(0xFFB23C00)
            WrapKind.BPM -> Color(0xFF00664A)
            WrapKind.LOUDNESS -> Color(0xFF6B5200)
        }

private val WrapKind.title: Int
    get() =
        when (this) {
            WrapKind.LYRICS -> R.string.wrap_kind_lyrics
            WrapKind.COVER -> R.string.bar_item_cover
            WrapKind.GENRE_MOOD -> R.string.wrap_kind_genre_mood
            WrapKind.TAGS -> R.string.wrap_kind_tags
            WrapKind.BPM -> R.string.bar_item_bpm
            WrapKind.LOUDNESS -> R.string.bar_item_loudness
        }

private val DayPart.title: Int
    get() =
        when (this) {
            DayPart.NIGHT -> R.string.wrap_part_night
            DayPart.MORNING -> R.string.wrap_part_morning
            DayPart.DAY -> R.string.wrap_part_day
            DayPart.EVENING -> R.string.wrap_part_evening
            DayPart.ANY -> R.string.wrap_part_any
        }

private val Taste.words: Int
    get() =
        when (this) {
            Taste.DREAMY -> R.string.wrap_taste_dreamy
            Taste.LIVELY -> R.string.wrap_taste_lively
            Taste.SUNNY -> R.string.wrap_taste_sunny
            Taste.TENDER -> R.string.wrap_taste_tender
            Taste.DARK -> R.string.wrap_taste_dark
            Taste.OPEN -> R.string.wrap_taste_open
        }

private const val BPM = "BPM"
private const val MINUTE_MS = 60_000
private const val PIECES = 14
private const val TOUR_SHOWN = 7
