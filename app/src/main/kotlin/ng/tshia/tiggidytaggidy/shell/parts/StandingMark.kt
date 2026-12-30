package ng.tshia.tiggidytaggidy.shell.parts

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.R

/** The tag of the cookie with the tick: the song, or every song of the group, meets the bar. */
const val DONE_MARK = "done-mark"

/** The tag of the grey cookie with the hourglass: only the measurement is left. */
const val MEASURING_MARK = "measuring-mark"

private val MarkSize = 28.dp

/**
 * The cookie with a tick of a song that meets the bar; [description] is what a screen reader says,
 * null where the words stand beside it. With [morphIn] (the song just became done) it grows out of
 * a circle; else it is simply there.
 */
@Composable
internal fun DoneMark(description: String?, morphIn: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val progress = remember { Animatable(if (morphIn) 0f else 1f) }
    LaunchedEffect(Unit) { if (progress.value < 1f) progress.animateTo(1f, spec) }
    Box(
        Modifier.size(MarkSize)
            .testTag(DONE_MARK)
            .background(colors.primary, CookieShape(progress.value.coerceIn(0f, 1f))),
        Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_check),
            contentDescription = description,
            Modifier.size(16.dp),
            tint = colors.onPrimary,
        )
    }
}

/**
 * The empty grey cookie with an hourglass: nothing is missing but the measurement of the quality
 * (SPEC-song-status 5). The outline and the sign tell it from [DoneMark] without any colour. The
 * words always stand beside it, so a screen reader passes over it.
 */
@Composable
internal fun MeasuringMark() {
    val outline = MaterialTheme.colorScheme.outline
    Box(
        Modifier.size(MarkSize).testTag(MEASURING_MARK).border(1.5.dp, outline, CookieShape()),
        Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_hourglass),
            contentDescription = null,
            Modifier.size(14.dp),
            tint = outline,
        )
    }
}
