package ng.tshia.tiggidytaggidy.shell.wrapup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.max
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.WrapKind
import ng.tshia.tiggidytaggidy.shell.parts.asLabel
import ng.tshia.tiggidytaggidy.shell.parts.screenLocale

@Composable
internal fun StudioPage(studio: StudioWork, scene: WrapScene) {
    val (clock, words, look) = Triple(scene.clock, scene.words, scene.look)
    val phrase = pluralStringResource(R.plurals.wrap_improvements, studio.total, studio.total)
    PageRoom(scene) {
        Kick(stringResource(R.string.wrap_studio_kick), look, KickRoom.comesIn(clock, 0))
        Work(studio, phrase, scene, Modifier.weight(1f).fillMaxWidth().padding(vertical = 18.dp))
        Column(
            Texts.fillMaxWidth().comesIn(clock, 5),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The number of a single kind is in the ring already.
            studio.kinds.singleOrNull()?.let { StudioKind(it.first, null, look, Modifier) }
            for (row in studio.kinds.takeIf { it.size > 1 }.orEmpty().chunked(2)) {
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
private fun StudioKind(kind: WrapKind, n: String?, look: WrapLook, modifier: Modifier) {
    Row(
        modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(14.dp).background(kind.colour, CircleShape))
        n?.let { Text(it, color = look.ink, style = wrapStyle(15.sp, 1000), maxLines = 1) }
        FitText(
            asLabel(stringResource(kind.title), screenLocale),
            look.ink,
            listOf(15.sp, 13.5.sp, 12.sp, 11.sp),
            800,
            2,
            Modifier.weight(1f, fill = false),
        )
    }
}

/** The number and its word in the ring, or without it where it has no room (SPEC-wrap-up 17). */
@Composable
private fun Work(studio: StudioWork, phrase: String, scene: WrapScene, modifier: Modifier) =
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth - 40.dp, maxHeight, 300.dp)
        val hole = side - RingWidth * 2
        val word = asLabel(besideTheNumber(phrase), screenLocale)
        if (hole >= 130.dp) {
            Ring(studio, scene.clock, Modifier.size(side).testTag(WRAP_UP_RING_TAG))
            val high =
                with(LocalDensity.current) { NumberInRing.filter { it.toDp() <= hole * 0.5f } }
            Column(
                Modifier.width(hole * 0.8f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BigNumber(studio.total, phrase, scene.look, scene.clock, scene.words, sizes = high)
                FitText(
                    word,
                    scene.look.ink,
                    listOf(24.sp, 21.sp, 18.sp, 15.sp, 12.sp),
                    900,
                    1,
                    Modifier.widthIn(max = hole * 0.64f)
                        .comesIn(scene.clock, 1)
                        .clearAndSetSemantics {
                            testTag = WRAP_UP_WORD_TAG
                        },
                )
            }
        } else {
            Row(Texts, verticalAlignment = Alignment.CenterVertically) {
                val sizes = listOf(40.sp, 32.sp)
                BigNumber(studio.total, phrase, scene.look, scene.clock, scene.words, sizes = sizes)
                FitText(
                    word,
                    scene.look.ink,
                    listOf(26.sp, 22.sp, 18.sp),
                    900,
                    1,
                    Modifier.padding(start = 10.dp).hidden(),
                )
            }
        }
    }

const val WRAP_UP_RING_TAG = "wrap-up-ring"
const val WRAP_UP_WORD_TAG = "wrap-up-word"

private val RingWidth = 34.dp
private val NumberInRing = listOf(96.sp, 80.sp, 64.sp, 52.sp, 40.sp, 32.sp)

/** The improvements as a ring that closes: each a piece of its own while they are few. */
@Composable
private fun Ring(studio: StudioWork, clock: StoryClock, modifier: Modifier) {
    val pieces = remember(studio) { studio.ring() }
    val singly = studio.total <= SINGLY
    Canvas(modifier) {
        val wide = RingWidth.toPx()
        val side = size.minDimension - wide
        // Round ends reach beyond the piece by half its width, so it begins later and ends earlier.
        val end = if (singly) (wide / side * 180 / PI).toFloat() else 0f
        val space = if (pieces.size > 1 || singly) 2f else 0f
        for ((i, one) in pieces.withIndex()) {
            val grown = clock.since(i * 140, 1_100).let { 1 - (1 - it) * (1 - it) }
            drawArc(
                Brush.linearGradient(
                    listOf(lerp(one.kind.colour, Color.White, 0.3f), one.kind.colour),
                ),
                one.from - 90 + end + space / 2,
                max(0.5f, one.sweep - space - 2 * end) * grown,
                useCenter = false,
                topLeft = Offset(wide / 2, wide / 2),
                size = Size(side, side),
                alpha = if (grown > 0) 1f else 0f,
                style = Stroke(wide, cap = if (singly) StrokeCap.Round else StrokeCap.Butt),
            )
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
