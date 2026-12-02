package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/**
 * One song as the app shows it: [controller]'s state drawn by [SongScreen]; it is read again each
 * time the screen comes to the front, and the cover is sampled to the width of the screen.
 */
@Composable
fun SongRoute(controller: SongController, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val widthPx = LocalResources.current.displayMetrics.widthPixels
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { controller.show(widthPx) }
    val state by controller.state.collectAsState()
    val cover by controller.cover.collectAsState()
    state?.let { shown ->
        SongScreen(
            shown,
            cover,
            onBack = onBack,
            onRetry = { controller.retry(widthPx) },
            modifier = modifier,
        )
    }
}
