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

/**
 * One song as the app shows it: [controller]'s state drawn by [SongScreen]; it is read again each
 * time the screen comes to the front, and the cover is sampled to the width of the screen. [onTop]
 * says whether the screen is the one on top: the shell keeps the previous screen composed under it,
 * and a screen only comes to the front when it is on top.
 */
@Composable
fun SongRoute(
    controller: SongController,
    onBack: () -> Unit,
    onTop: Boolean,
    modifier: Modifier = Modifier,
) {
    val widthPx = LocalResources.current.displayMetrics.widthPixels
    ComesToFrontEffect(onTop) { controller.show(widthPx) }
    val state by controller.state.collectAsState()
    val cover by controller.cover.collectAsState()
    val undoResult by controller.undoResult.collectAsState()
    state?.let { shown ->
        SongScreen(
            shown,
            cover,
            onBack = onBack,
            onRetry = { controller.retry(widthPx) },
            modifier = modifier,
            undoResult = undoResult,
            onTakeBack = { controller.takeBack(widthPx) },
            // The shell leaves the top of this screen to it (the cover goes under the status
            // bar); what it has consumed elsewhere reads as zero here.
            topInset = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding(),
        )
    }
}
