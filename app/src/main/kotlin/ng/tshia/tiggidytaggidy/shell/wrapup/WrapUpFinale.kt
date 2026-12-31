package ng.tshia.tiggidytaggidy.shell.wrapup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min
import ng.tshia.tiggidytaggidy.R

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

private val ConfettiColours = listOf(Gold, Pink, Color(0xFF7FE0F5), Color(0xFF9DFFD0))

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

private const val PIECES = 14
