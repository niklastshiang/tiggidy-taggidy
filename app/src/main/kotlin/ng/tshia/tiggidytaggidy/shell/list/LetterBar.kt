package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import ng.tshia.tiggidytaggidy.R

/** The large letter beside the finger, for tests: it is hidden from a screen reader. */
internal const val LETTER_BUBBLE = "letter-bubble"

/** The width the bar takes at the right edge, all of it touchable. */
internal val LetterBarWidth = 48.dp

/**
 * The place of each letter's header in the list, whose first item is what stands above the songs.
 */
internal fun headerPositions(letters: List<LetterGroup>): List<Int> =
    letters.runningFold(1) { at, group -> at + 1 + group.rows.size }.dropLast(1)

/** Which letter the item at [position] belongs to; above the first header it is the first. */
internal fun letterAt(position: Int, headers: List<Int>): Int =
    headers.indexOfLast { it <= position }.coerceAtLeast(0)

/** How one entry of the bar is drawn. */
internal enum class Entry {
    LETTER,
    DOT,
    NOTHING,
}

/** How far apart letters are drawn when one [needed] high gets a [slot]: 1 is every letter. */
internal fun letterStep(needed: Dp, slot: Dp): Int =
    if (needed <= slot) 1 else 2 * ceil(needed / slot / 2).toInt()

/**
 * How letter [index] of [count] is drawn when only every [step]th has room: with one dot halfway
 * between two letters, and the last letter written. The [current] one is always written, with
 * nothing else close to it.
 */
internal fun entryAt(index: Int, count: Int, step: Int, current: Int): Entry {
    val last = count - 1
    return when {
        index == current -> Entry.LETTER
        abs(index - current) < step -> Entry.NOTHING
        index == last -> Entry.LETTER
        index % step == 0 && last - index >= step -> Entry.LETTER
        step > 1 && index % step == step / 2 && last - index >= step / 2 -> Entry.DOT
        else -> Entry.NOTHING
    }
}

/**
 * The bar of letters over the right edge of the list in A–Z (SPEC-long-list 12): a tap or a drag
 * goes to a letter's header, a drag shows the letter large beside the finger. For a screen reader
 * it is one control that goes to the next or the previous letter.
 */
@Composable
internal fun LetterBar(letters: List<LetterGroup>, list: LazyListState, modifier: Modifier) {
    if (letters.isEmpty()) return
    val headers = remember(letters) { headerPositions(letters) }
    val top by
        remember(headers, list) {
            derivedStateOf { letterAt(list.firstVisibleItemIndex, headers) }
        }
    // The letter gone to last. Near the end of the list its header cannot reach the top, so the
    // top does not tell; once the owner scrolls the list itself, the top tells again.
    var chosen by remember(headers, list) { mutableStateOf<Int?>(null) }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) chosen = null }
    val goTo by rememberUpdatedState { index: Int ->
        chosen = index
        list.requestScrollToItem(headers[index])
    }
    var dragged by remember { mutableStateOf(false) }
    val current = chosen ?: top
    BoxWithConstraints(modifier.fillMaxSize()) {
        val slot = minOf(maxHeight / letters.size, MaxSlot)
        val barTop = (maxHeight - slot * letters.size) / 2
        Letters(
            letters,
            current,
            slot,
            Modifier.align(Alignment.CenterEnd)
                .letterSemantics(letters, current) { goTo(it) }
                .pointerInput(letters.size) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        var last = -1
                        fun at(y: Float) {
                            val index =
                                (y / size.height * letters.size).toInt().coerceIn(letters.indices)
                            if (index != last) goTo(index)
                            last = index
                        }
                        down.consume()
                        at(down.position.y)
                        try {
                            do {
                                val change = awaitPointerEvent().changes.first { it.id == down.id }
                                val moved = abs(change.position.y - down.position.y)
                                if (moved > viewConfiguration.touchSlop) dragged = true
                                if (dragged) at(change.position.y)
                                change.consume()
                            } while (change.pressed)
                        } finally {
                            dragged = false
                        }
                    }
                },
        )
        if (dragged) {
            val middle = barTop + slot * current + slot / 2
            Bubble(
                letters[current].letter,
                Modifier.align(Alignment.TopEnd)
                    .padding(end = 64.dp)
                    // Its pointed corner is at the finger; near the top it stays on the screen.
                    .padding(top = (middle - BubbleSize + 12.dp).coerceAtLeast(0.dp)),
            )
        }
    }
}

/** The bar's letters, each in a [slot]; where there is no room for all, a dot stands for some. */
@Composable
private fun Letters(letters: List<LetterGroup>, current: Int, slot: Dp, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val needed = with(LocalDensity.current) { LetterLine.toDp() }
    val step = letterStep(needed, slot)
    Column(modifier.width(LetterBarWidth)) {
        letters.forEachIndexed { index, group ->
            val here = index == current
            Box(Modifier.fillMaxWidth().height(slot), Alignment.Center) {
                when (entryAt(index, letters.size, step, current)) {
                    Entry.LETTER -> LetterEntry(group.letter, here, needed)
                    Entry.DOT ->
                        Box(Modifier.requiredSize(3.dp).background(colors.outline, CircleShape))
                    Entry.NOTHING -> Unit
                }
            }
        }
    }
}

@Composable
private fun LetterEntry(letter: Char, here: Boolean, needed: Dp) {
    val colors = MaterialTheme.colorScheme
    if (here) {
        Box(Modifier.requiredSize(needed + 4.dp).background(colors.primary, CircleShape))
    }
    Text(
        "$letter",
        Modifier.requiredSize(LetterBarWidth, needed),
        color = if (here) colors.onPrimary else colors.onSurfaceVariant,
        fontSize = 14.sp,
        lineHeight = LetterLine,
        fontWeight = FontWeight(if (here) 800 else 650),
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun Modifier.letterSemantics(
    letters: List<LetterGroup>,
    current: Int,
    onLetter: (Int) -> Unit,
): Modifier {
    val description = stringResource(R.string.letter_bar)
    val letter = letters[current].letter.spoken()
    return clearAndSetSemantics {
        contentDescription = description
        stateDescription = letter
        if (letters.size > 1) {
            val last = letters.lastIndex
            progressBarRangeInfo =
                ProgressBarRangeInfo(current.toFloat(), 0f..last.toFloat(), last - 1)
            setProgress { target ->
                // A screen reader may ask for less than a whole letter; it still goes to the next.
                val index =
                    when {
                        target > current -> maxOf(current + 1, target.roundToInt())
                        target < current -> minOf(current - 1, target.roundToInt())
                        else -> current
                    }
                val possible = index in letters.indices && index != current
                if (possible) onLetter(index)
                possible
            }
        }
    }
}

/** How a screen reader says the letter. */
@Composable
internal fun Char.spoken(): String =
    if (this == OTHER) stringResource(R.string.letter_other) else toString()

@Composable
private fun Bubble(letter: Char, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val round = BubbleSize / 2
    Box(
        modifier
            .size(BubbleSize)
            .testTag(LETTER_BUBBLE)
            .background(colors.primary, RoundedCornerShape(round, round, 20.dp, round)),
        Alignment.Center,
    ) {
        Text(
            "$letter",
            Modifier.clearAndSetSemantics {},
            color = colors.onPrimary,
            fontSize = 64.sp,
            lineHeight = 64.sp,
            fontWeight = FontWeight(820),
        )
    }
}

private val BubbleSize = 112.dp

/** With few letters the bar does not spread over the whole height. */
private val MaxSlot = 32.dp

private val LetterLine = 18.sp
