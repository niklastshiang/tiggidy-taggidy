package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.pow
import kotlin.math.roundToInt
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.tempoFits
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.label
import ng.tshia.tiggidytaggidy.shell.parts.AppButton
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.CardColours
import ng.tshia.tiggidytaggidy.shell.parts.WordsAndButton
import ng.tshia.tiggidytaggidy.shell.theme.LocalTiggidyColors
import ng.tshia.tiggidytaggidy.tempo.Heard
import ng.tshia.tiggidytaggidy.tempo.TempoRecalled

/** What was [heard] of the song, and the measurement to [offer] (null: the file's value stands). */
data class TempoView(val heard: Heard = Heard.NotYet, val offer: Int? = null)

/**
 * What the BPM row says of a file with the value [inFile] (SPEC-tempo 4 to 6): the measurement is
 * offered when the file has none, or one that neither fits it nor is the owner's own.
 */
internal fun tempoView(inFile: UInt?, recalled: TempoRecalled): TempoView {
    val measured = (recalled.heard as? Heard.Measured)?.bpm
    val stands =
        measured == null ||
            (inFile != null && (inFile == recalled.owners || tempoFits(inFile, measured)))
    return TempoView(recalled.heard, if (stands) null else measured.roundToInt())
}

/**
 * The tempo the owner chose in this visit: [base], doubled [steps] times (halved when negative).
 * Kept like this, ÷2 and then ×2 is the number it was, an odd one too (SPEC-tempo 6).
 */
data class TempoChoice(val base: Int, val steps: Int = 0) {
    /** The number it comes to. */
    val bpm: Int
        get() = (base * 2.0.pow(steps)).roundToInt()

    /** Twice as fast; null above 400. */
    fun doubled(): TempoChoice? = copy(steps = steps + 1).takeIf { it.bpm <= MAX_BPM }

    /** Half as fast; null below 20. */
    fun halved(): TempoChoice? = copy(steps = steps - 1).takeIf { it.bpm >= MIN_BPM }

    private companion object {
        const val MIN_BPM = 20
        const val MAX_BPM = 400
    }
}

/**
 * The row "BPM" (SPEC-tempo 5, 6 and 11; docs/drawings/release4/Song.dc.html and SongTags.dc.html):
 * the file's value or the owner's [choice] with ÷2 and ×2, below it the measurement when it is
 * offered; without a value, why there is none.
 */
@Composable
internal fun TempoRow(
    state: SongState,
    choice: TempoChoice?,
    onChoice: (TempoChoice) -> Unit,
    shape: Shape,
) {
    val colors = MaterialTheme.colorScheme
    val own = LocalTiggidyColors.current
    val inFile = state.tags.bpm
    val current = choice ?: inFile?.let { TempoChoice(it) }
    val changed = current != null && current.bpm != inFile
    val mark = state.marks.firstOrNull { it.item == BarItem.BPM }?.state
    val gap = current == null && mark != null && mark != MarkState.MET && mark != MarkState.DECLINED
    val soft = if (gap) own.onGapContainer else colors.onSurfaceVariant
    val text = if (gap) own.onGapContainer else colors.onSurface
    Column(
        Modifier.fillMaxWidth()
            .heightIn(min = 64.dp)
            .background(if (gap) own.gapContainer else colors.surfaceContainer, shape)
            .padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    BarItem.BPM.label(),
                    color = soft,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight(600),
                )
                if (current != null) {
                    Text(
                        current.bpm.toString(),
                        color = text,
                        fontSize = 24.sp,
                        lineHeight = 30.sp,
                        fontWeight = FontWeight(720),
                    )
                } else {
                    Text(
                        stringResource(state.tempo.heard.whyMissing()),
                        color = soft,
                        fontSize = 17.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight(550),
                    )
                }
                if (changed) {
                    Text(
                        stringResource(R.string.song_used_on_leaving),
                        color = colors.primary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight(650),
                    )
                }
            }
            if (current != null && state.writable) {
                StepButton(
                    "÷2",
                    R.string.song_tempo_half,
                    current.copy(steps = current.steps - 1).bpm,
                    current.halved(),
                    onChoice,
                    RoundedCornerShape(24.dp, 10.dp, 10.dp, 24.dp),
                )
                StepButton(
                    "×2",
                    R.string.song_tempo_double,
                    current.copy(steps = current.steps + 1).bpm,
                    current.doubled(),
                    onChoice,
                    RoundedCornerShape(10.dp, 24.dp, 24.dp, 10.dp),
                )
            } else if (gap) {
                // Filled while the app can still fill it: not when there is nothing to measure.
                val open = state.tempo.heard == Heard.NotYet || state.tempo.offer != null
                GapPill(
                    open && mark == MarkState.MISSING_FILLABLE,
                    Modifier.padding(end = 4.dp),
                    cannotAdd = mark == MarkState.MISSING_NOT_FILLABLE,
                )
            } else if (current == null && mark == MarkState.DECLINED) {
                MarkDot(mark)
            }
        }
        val offer = state.tempo.offer
        if (offer != null && !changed && state.writable) {
            val card = CardColours(own.gapContainer, own.onGapContainer).takeIf { gap }
            Offer(offer, text, card, onChoice)
        }
    }
}

/** "Measured: 98" with "Use 98", in the colours of the [card] when the row is a gap. */
@Composable
private fun Offer(
    offer: Int,
    text: Color,
    card: CardColours?,
    onChoice: (TempoChoice) -> Unit,
) {
    WordsAndButton(
        words = {
            Text(
                stringResource(R.string.song_tempo_measured, offer),
                it,
                color = text,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight(600),
            )
        },
        button = {
            AppButton(
                stringResource(R.string.song_tempo_use, offer),
                { onChoice(TempoChoice(offer)) },
                ButtonWeight.LEVEL,
                Modifier.widthIn(min = 134.dp),
                card = card,
            )
        },
    )
}

/** ÷2 or ×2 ([sign]); off when [to] is null. A screen reader hears the [result] too. */
@Composable
private fun StepButton(
    sign: String,
    said: Int,
    result: Int,
    to: TempoChoice?,
    onChoice: (TempoChoice) -> Unit,
    shape: Shape,
) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(said, result)
    Button(
        onClick = { to?.let(onChoice) },
        Modifier.widthIn(min = 64.dp).heightIn(min = 48.dp),
        enabled = to != null,
        shape = shape,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = colors.secondaryContainer,
                contentColor = colors.onSecondaryContainer,
            ),
        contentPadding = PaddingValues(0.dp),
    ) {
        Text(
            sign,
            Modifier.clearAndSetSemantics { contentDescription = description },
            fontSize = 17.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight(700),
        )
    }
}

private fun Heard.whyMissing(): Int =
    when (this) {
        Heard.NotYet,
        is Heard.Measured -> R.string.song_missing_value
        Heard.NoTempo -> R.string.song_tempo_none
        Heard.Unsupported -> R.string.song_tempo_unsupported
    }
