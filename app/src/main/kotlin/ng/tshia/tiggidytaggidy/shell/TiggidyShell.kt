package ng.tshia.tiggidytaggidy.shell

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

/** How much smaller the leaving screen gets at the end of the gesture. */
private const val SHRINK = 0.1f

/**
 * How far, as a share of its width, the leaving screen moves towards the swiped edge's far side.
 */
private const val SHIFT = 0.08f

/**
 * The frame of the four destinations: the system's back gesture (predictive back) pops
 * [navigator]'s stack, and every destination sits inside the safe area, so nothing is drawn under
 * the status bar, the navigation bar, the display cutout or the keyboard. While the gesture is in
 * progress the leaving screen shrinks and moves with it and the previous screen shows behind it;
 * released, it finishes leaving and the stack is popped, cancelled, it settles back. [setup] draws
 * the setup, [list] the list, [song] a song and [settings] the settings.
 */
@Composable
fun TiggidyShell(
    navigator: Navigator,
    setup: @Composable () -> Unit,
    list: @Composable () -> Unit,
    song: @Composable (Destination.Song) -> Unit,
    settings: @Composable () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    var edge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    val scope = rememberCoroutineScope()
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    PredictiveBackHandler(enabled = navigator.canGoBack) { events ->
        try {
            events.collect {
                edge = it.swipeEdge
                progress.snapTo(it.progress)
            }
            progress.animateTo(1f, spec)
            navigator.back()
            progress.snapTo(0f)
        } catch (cancelled: CancellationException) {
            scope.launch { progress.animateTo(0f, spec) }
            throw cancelled
        }
    }

    @Composable
    fun Screen(destination: Destination) {
        when (destination) {
            Destination.Setup -> setup()
            Destination.List -> list()
            is Destination.Song -> song(destination)
            Destination.Settings -> settings()
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            val behind = navigator.previous
            if (behind != null && progress.value > 0f) {
                Box(Modifier.fillMaxSize().safeDrawingPadding()) { Screen(behind) }
            }
            val moving = progress.value > 0f
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        val p = progress.value
                        val side = if (edge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                        scaleX = 1f - SHRINK * p
                        scaleY = 1f - SHRINK * p
                        translationX = side * SHIFT * size.width * p
                    }
                    .then(
                        if (moving) {
                            Modifier.clip(RoundedCornerShape(28.dp))
                                .background(MaterialTheme.colorScheme.background)
                        } else {
                            Modifier
                        },
                    )
                    .safeDrawingPadding(),
            ) {
                Screen(navigator.current)
            }
        }
    }
}
