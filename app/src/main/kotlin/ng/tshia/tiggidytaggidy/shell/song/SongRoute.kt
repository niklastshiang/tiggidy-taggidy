package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import ng.tshia.tiggidytaggidy.shell.ComesToFrontEffect
import ng.tshia.tiggidytaggidy.shell.parts.LocalCoverFlight
import ng.tshia.tiggidytaggidy.shell.theme.CoverTheme

/**
 * One song as the app shows it: [controller]'s state drawn by [SongScreen]; it is read again each
 * time the screen comes to the front, the cover is sampled to the width of the screen, and the
 * screen takes its colours from the cover ([CoverTheme]). [onTop] says whether the screen is the
 * one on top: the shell keeps the previous screen composed under it, and a screen only comes to the
 * front when it is on top.
 */
@Composable
fun SongRoute(
    controller: SongController,
    onBack: () -> Unit,
    onTop: Boolean,
    modifier: Modifier = Modifier,
) {
    val widthPx = LocalResources.current.displayMetrics.widthPixels
    // Opened from the list, the row's small cover is at hand: the view's colours come from it.
    val flight = LocalCoverFlight.current
    ComesToFrontEffect(onTop) { controller.show(widthPx, flight?.standIn(controller.uri)) }
    val state by controller.state.collectAsState()
    val cover by controller.cover.collectAsState()
    val hue by controller.coverHue.collectAsState()
    val undoResult by controller.undoResult.collectAsState()
    val beingAligned by controller.beingAligned.collectAsState()
    // The shell leaves the top and the bottom of this screen to it (the cover goes under the
    // status bar, the cover's colours behind the navigation bar); what it has consumed elsewhere
    // reads as zero here.
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    state?.let { shown ->
        CoverTheme(hue) {
            SongScreen(
                shown,
                cover,
                onBack = onBack,
                onRetry = { controller.retry(widthPx) },
                modifier = modifier,
                undoResult = undoResult,
                onTakeBack = { controller.takeBack(widthPx) },
                topInset = insets.calculateTopPadding(),
                bottomInset = insets.calculateBottomPadding(),
                beingAligned = beingAligned,
            )
        }
    }
}
