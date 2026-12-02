package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.drop
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.schemeFor

/** The height of the picker's touch target. */
private val TARGET_HEIGHT = 48.dp

/** The height of the track's blocks. */
private val BLOCK_HEIGHT = 32.dp

private val BLOCK_GAP = 1.dp
private val OUTER_CORNER = 16.dp
private val INNER_CORNER = 4.dp
private val THUMB_CORNER = 10.dp
private val RING = 3.dp

/**
 * The own colour's picker: Material's [Slider] with a step for each of the twelve [ColourBlocks],
 * so it moves in fixed blocks and is one slider for accessibility (its state description names the
 * colour; the platform's increase and decrease step it by one block). The track is drawn as twelve
 * blocks, each in the primary colour its scheme has in the current mode; the thumb is as wide as a
 * block, sits over the chosen one with a ring and a check (so the choice is not carried by colour
 * alone) and is raised. Every move is reported at once through [onBlock]; [block] is where the
 * slider starts.
 */
@Composable
internal fun HuePicker(block: Int, onBlock: (Int) -> Unit, modifier: Modifier = Modifier) {
    val dark = isSystemInDarkTheme()
    val last = ColourBlocks.COUNT - 1
    val slider = remember { SliderState(block.toFloat(), last - 1, 0f..last.toFloat()) }
    fun chosen() = slider.value.roundToInt().coerceIn(0, last)
    val report by rememberUpdatedState(onBlock)
    LaunchedEffect(slider) { snapshotFlow { chosen() }.drop(1).collect { report(it) } }

    val title = stringResource(R.string.settings_colours_own)
    val name = stringResource(colourBlockNames[chosen()])
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            name,
            Modifier.padding(horizontal = 8.dp),
            fontSize = 16.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight(650),
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val blockWidth = maxWidth / ColourBlocks.COUNT
            Slider(
                state = slider,
                onValueChange = { slider.value = it },
                modifier =
                    Modifier.fillMaxWidth().heightIn(min = TARGET_HEIGHT).semantics {
                        contentDescription = title
                        stateDescription = name
                    },
                thumb = { Thumb(chosen(), dark, blockWidth) },
                track = { Track(dark) },
            )
        }
    }
}

/** The thumb: a raised block-wide pill in the chosen colour with a ring and a check. */
@Composable
private fun Thumb(block: Int, dark: Boolean, width: Dp) {
    val own = schemeFor(ColourBlocks.hue(block), dark)
    val shape = RoundedCornerShape(THUMB_CORNER)
    Box(
        Modifier.testTag("hue-thumb")
            .size(width, TARGET_HEIGHT)
            .shadow(4.dp, shape)
            .background(own.primary, shape)
            .border(RING, MaterialTheme.colorScheme.onSurface, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_check),
            contentDescription = null,
            Modifier.size(20.dp),
            tint = own.onPrimary,
        )
    }
}

/** The track: twelve blocks side by side, each in its own colour; the ends are rounded. */
@Composable
private fun Track(dark: Boolean) {
    Row(Modifier.fillMaxWidth().height(BLOCK_HEIGHT)) {
        for (block in 0 until ColourBlocks.COUNT) {
            val first = block == 0
            val last = block == ColourBlocks.COUNT - 1
            val shape =
                RoundedCornerShape(
                    topStart = if (first) OUTER_CORNER else INNER_CORNER,
                    bottomStart = if (first) OUTER_CORNER else INNER_CORNER,
                    topEnd = if (last) OUTER_CORNER else INNER_CORNER,
                    bottomEnd = if (last) OUTER_CORNER else INNER_CORNER,
                )
            Box(
                Modifier.testTag("hue-block")
                    .fillMaxHeight()
                    .weight(1f)
                    .padding(horizontal = BLOCK_GAP)
                    .background(schemeFor(ColourBlocks.hue(block), dark).primary, shape),
            )
        }
    }
}
