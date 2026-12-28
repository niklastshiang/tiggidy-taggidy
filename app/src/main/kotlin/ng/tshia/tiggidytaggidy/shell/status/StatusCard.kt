package ng.tshia.tiggidytaggidy.shell.status

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Date
import ng.tshia.tiggidytaggidy.R

/**
 * The status card's place at the top of the list (SPEC-status 1): [timingCard], the list's progress
 * card with its Cancel and its live numbers, for the timing state, nothing for state 10, "Done",
 * and for no state at all, else the card with its words, in state 2 a bar, and at most one button.
 */
@Composable
fun StatusSlot(
    state: StatusCardState?,
    onWorkNow: () -> Unit,
    onLookThrough: () -> Unit,
    onTryAgain: () -> Unit,
    timingCard: @Composable () -> Unit,
) {
    when (state) {
        null,
        is StatusCardState.Done -> Unit
        StatusCardState.Timing,
        StatusCardState.Listening -> timingCard()
        else -> StatusCard(state, onWorkNow, onLookThrough, onTryAgain)
    }
}

/** The card for every state but the timing one and "Done". */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StatusCard(
    state: StatusCardState,
    onWorkNow: () -> Unit,
    onLookThrough: () -> Unit = {},
    onTryAgain: () -> Unit = {},
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val text =
        statusText(resources, state) { DateFormat.getTimeFormat(context).format(Date(it)) }
            ?: return
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
            .fillMaxWidth()
            .background(colors.secondaryContainer, RoundedCornerShape(20.dp))
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column {
            Text(
                text.title,
                Modifier.semantics { heading() },
                color = colors.onSecondaryContainer,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight(700),
            )
            Text(
                text.sentence,
                color = colors.onSecondaryContainer,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        }
        if (state is StatusCardState.Working) WorkingBar(state)
        text.button?.let { button ->
            Button(
                onClick =
                    when (button) {
                        StatusButton.WORK_NOW -> onWorkNow
                        StatusButton.LOOK_THROUGH -> onLookThrough
                        StatusButton.TRY_AGAIN -> onTryAgain
                    },
                Modifier.heightIn(min = 48.dp).align(Alignment.End),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.onSecondaryContainer,
                        contentColor = colors.secondaryContainer,
                    ),
                contentPadding = PaddingValues(horizontal = 18.dp),
            ) {
                Text(
                    stringResource(
                        when (button) {
                            StatusButton.WORK_NOW -> R.string.status_work_now
                            StatusButton.LOOK_THROUGH -> R.string.list_sugg_look
                            StatusButton.TRY_AGAIN -> R.string.list_grants_try_again
                        },
                    ),
                    fontSize = 14.sp,
                    fontWeight = FontWeight(650),
                )
            }
        }
    }
}

/** State 2's bar: determinate with a total, without a value before it is known. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WorkingBar(state: StatusCardState.Working) {
    val colors = MaterialTheme.colorScheme
    val total = state.total
    val percent = if (total != null && total > 0) state.done * 100 / total else 0
    val description = stringResource(R.string.list_progress_description, percent)
    // A bar without a value says no percentage: it would say 0 % for a run that has not counted.
    val bar =
        if (total != null) Modifier.fillMaxWidth().semantics { contentDescription = description }
        else Modifier.fillMaxWidth()
    if (total != null) {
        LinearWavyProgressIndicator(
            progress = { state.done.toFloat() / total },
            modifier = bar,
            color = colors.onSecondaryContainer,
            trackColor = colors.onSecondaryContainer.copy(alpha = TRACK_ALPHA),
        )
    } else {
        LinearWavyProgressIndicator(
            modifier = bar,
            color = colors.onSecondaryContainer,
            trackColor = colors.onSecondaryContainer.copy(alpha = TRACK_ALPHA),
        )
    }
}

private const val TRACK_ALPHA = 0.25f
