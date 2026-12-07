package ng.tshia.tiggidytaggidy.shell.parts

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ng.tshia.tiggidytaggidy.shell.FOLLOW_EVERY_MILLIS

/** The tag of the bar under a model download's text. */
const val DOWNLOAD_BAR = "download-bar"

/** How much of the bar is filled, 0 to 1. For tests only. */
val DownloadShare = SemanticsPropertyKey<Float>("DownloadShare")

/** Whether the bar waves, which says that bytes arrive. For tests only. */
val DownloadWaves = SemanticsPropertyKey<Boolean>("DownloadWaves")

/** This long after the last new byte, two of the screens' readings have brought none. */
private const val STILL_AFTER_MILLIS = 2 * FOLLOW_EVERY_MILLIS + FOLLOW_EVERY_MILLIS / 2

/**
 * How far a model download is (SPEC-download-progress): [done] of [total] bytes as the app's wavy
 * line. It waves only while bytes arrive and lies flat otherwise, or when the system removes
 * animations. A screen reader hears the text above it, which has the same numbers.
 */
@Composable
fun DownloadBar(done: Long, total: Long, modifier: Modifier = Modifier) {
    val share = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
    val waves = arriving(done) && motionAllowed(LocalContext.current)
    val stroke = with(LocalDensity.current) { Stroke(6.dp.toPx(), cap = StrokeCap.Round) }
    LinearWavyProgressIndicator(
        progress = { share },
        modifier =
            modifier.fillMaxWidth().clearAndSetSemantics {
                testTag = DOWNLOAD_BAR
                this[DownloadShare] = share
                this[DownloadWaves] = waves
            },
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.secondaryContainer,
        stroke = stroke,
        trackStroke = stroke,
        amplitude = { if (waves) WavyProgressIndicatorDefaults.indicatorAmplitude(it) else 0f },
    )
}

/**
 * Whether bytes arrive: from the reading that brings more of them than the one before until two
 * readings in a row have brought none. What was there when the bar appeared says nothing.
 */
@Composable
private fun arriving(done: Long): Boolean {
    var before by remember { mutableLongStateOf(done) }
    var arriving by remember { mutableStateOf(false) }
    LaunchedEffect(done) {
        arriving = done > before
        before = done
        if (arriving) {
            delay(STILL_AFTER_MILLIS)
            arriving = false
        }
    }
    return arriving
}
