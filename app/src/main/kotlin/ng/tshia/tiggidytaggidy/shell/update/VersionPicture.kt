package ng.tshia.tiggidytaggidy.shell.update

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.RECORD_REACH
import ng.tshia.tiggidytaggidy.shell.parts.ROUND_MS
import ng.tshia.tiggidytaggidy.shell.parts.Record
import ng.tshia.tiggidytaggidy.shell.parts.motionAllowed
import ng.tshia.tiggidytaggidy.shell.parts.screenLocale

/** The picture of the sheet: which records it shows and how far the new one is. */
internal data class VersionScene(
    val step: SheetStep,
    val installed: String,
    val next: String,
    /** How much of the download is here, 0 to 1; null while nobody has said it. */
    val share: Float? = null,
)

private const val WAVES = 12
private const val WAVE_ROUND_MS = 60_000
private const val SPARKS = 10

/**
 * The moving picture at the top of the sheet (SPEC-update-sheet 8): the installed version's record,
 * the new one in front of it, how the download fills it, and the tick. It says nothing the words
 * under it do not say, so a screen reader passes over it.
 */
@Composable
internal fun VersionPicture(scene: VersionScene, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val moves = motionAllowed(LocalContext.current)
    Box(
        modifier
            .fillMaxWidth()
            .height(212.dp)
            .background(colors.primaryContainer)
            .clipToBounds()
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Wave(colors.primary.copy(alpha = 0.14f), moves)
        if (scene.step == SheetStep.OFFER || scene.step == SheetStep.STOPPED) {
            TwoVersions(scene, moves)
        } else {
            OneVersion(scene, moves)
        }
    }
}

/** The installed version's record, and the new one dropping in front of it. */
@Composable
private fun TwoVersions(scene: VersionScene, moves: Boolean) {
    val colors = MaterialTheme.colorScheme
    val dropped = arrival(moves)
    Box(Modifier.offset((-54).dp, 4.dp)) {
        Record({ 0f }, 100.dp, colors.primary.copy(alpha = 0.5f))
        Tag(scene.installed, Modifier.align(Alignment.BottomCenter), quiet = true)
    }
    Box(
        Modifier.offset(36.dp, (-2).dp).graphicsLayer {
            translationY = (dropped() - 1) * 120.dp.toPx()
            alpha = dropped().coerceIn(0f, 1f)
        },
    ) {
        // The ground around the record cuts it out of the one behind.
        Spacer(Modifier.size(140.dp).background(colors.primaryContainer, CircleShape))
        Record({ dropped() / 4 }, 140.dp, colors.primary)
        Tag(scene.next, Modifier.align(Alignment.BottomCenter))
    }
}

/** The new record alone: filling while it comes, with a tick when it is here, turning at work. */
@Composable
private fun OneVersion(scene: VersionScene, moves: Boolean) {
    val colors = MaterialTheme.colorScheme
    val loading = scene.step == SheetStep.LOADING
    val ready = scene.step == SheetStep.READY
    val turn = turning(moves && !ready, ROUND_MS)
    val done = arrival(moves && ready, again = ready)
    if (ready && moves) Sparks(colors.primary, done)
    Box(
        Modifier.graphicsLayer {
            val hop = if (ready) 0.9f + 0.1f * done() else 1f
            scaleX = hop
            scaleY = hop
        },
    ) {
        if (loading) Record(turn, 156.dp, colors.primary.copy(alpha = 0.3f))
        Record(
            turn,
            156.dp,
            colors.primary,
            if (loading) Modifier.fromTheRim(scene.share ?: 0f) else Modifier,
        )
        if (loading) {
            val percent = NumberFormat.getPercentInstance(screenLocale)
            scene.share?.let {
                Tag(percent.format(it), Modifier.align(Alignment.BottomCenter))
            }
        } else if (ready) {
            Box(
                Modifier.align(Alignment.BottomCenter)
                    .size(44.dp)
                    .background(colors.primaryContainer, CircleShape)
                    .padding(4.dp)
                    .background(colors.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    Modifier.size(22.dp),
                    tint = colors.onPrimary,
                )
            }
        }
    }
}

/** Keeps the outer [share] of what is drawn; the rest stays as pale as it is beneath. */
private fun Modifier.fromTheRim(share: Float): Modifier = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
}
    .drawWithCache {
        val hole = size.minDimension / 2 * holeAt(share)
        onDrawWithContent {
            drawContent()
            drawCircle(Color.Black, hole, blendMode = BlendMode.Clear)
        }
    }

/**
 * How much of half the picture's side is still empty when [share] is here: the filled part is that
 * share of the record's face, or half a download would look nearly done. It begins at the record's
 * own rim, which lies inside the picture.
 */
internal fun holeAt(share: Float): Float = RECORD_REACH * sqrt(1 - share.coerceIn(0f, 1f))

/** A number under a record. Its letters keep their size: the words below say the same. */
@Composable
private fun Tag(text: String, modifier: Modifier = Modifier, quiet: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val ground = if (quiet) colors.surfaceContainerHighest else colors.onPrimaryContainer
    val size = with(LocalDensity.current) { (if (quiet) 13.dp else 16.dp).toSp() }
    Text(
        text,
        modifier
            .offset(y = 8.dp)
            .background(colors.primaryContainer, CircleShape)
            .padding(3.dp)
            .background(ground, CircleShape)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        color = if (quiet) colors.onSurface else colors.primaryContainer,
        fontSize = size,
        lineHeight = size * 1.3f,
        fontWeight = FontWeight(750),
        maxLines = 1,
    )
}

/** The soft shape behind the records, one slow round a minute. */
@Composable
private fun Wave(color: Color, moves: Boolean) {
    val turn = turning(moves, WAVE_ROUND_MS)
    Spacer(
        Modifier.size(208.dp)
            .graphicsLayer { rotationZ = turn() * 360 }
            .drawWithCache {
                val path = wavePath(size.minDimension)
                onDrawBehind { drawPath(path, color) }
            },
    )
}

/** A circle whose edge goes in and out [WAVES] times. */
private fun wavePath(side: Float): Path =
    Path().apply {
        val middle = side / 2
        for (degree in 0 until 360) {
            val angle = degree * PI / 180
            val radius = middle * (0.95f + 0.05f * cos(angle * WAVES).toFloat())
            val x = middle + radius * cos(angle).toFloat()
            val y = middle + radius * sin(angle).toFloat()
            if (degree == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

/** Short lines that fly outwards once when the download is done. */
@Composable
private fun Sparks(color: Color, gone: () -> Float) =
    Spacer(
        Modifier.size(208.dp).drawWithCache {
            val middle = Offset(size.width / 2, size.height / 2)
            onDrawBehind {
                val way = gone().coerceIn(0f, 1f)
                for (spark in 0 until SPARKS) {
                    val angle = spark * 2 * PI / SPARKS
                    val out = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                    val from = middle.x * (0.72f + 0.2f * way)
                    drawLine(
                        color,
                        middle + out * from,
                        middle + out * (from + 8.dp.toPx()),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                        alpha = 1 - way,
                    )
                }
            }
        },
    )

/** Rounds since the beginning, one in [millis]; it stands still when it does not [move]. */
@Composable
private fun turning(move: Boolean, millis: Int): () -> Float {
    if (!move) return { 0f }
    val turn by
        rememberInfiniteTransition(label = "picture")
            .animateFloat(
                0f,
                1f,
                infiniteRepeatable(tween(millis, easing = LinearEasing)),
                label = "picture",
            )
    return { turn }
}

/** From 0 to 1 with a little bounce, once and for each new [again]; 1 at once without motion. */
@Composable
private fun arrival(move: Boolean, again: Any = Unit): () -> Float {
    val way = remember(again) { Animatable(if (move) 0f else 1f) }
    val moves by rememberUpdatedState(move)
    LaunchedEffect(way) {
        if (moves) way.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
    }
    return { way.value }
}
