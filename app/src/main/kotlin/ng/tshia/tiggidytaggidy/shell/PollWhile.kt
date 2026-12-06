package ng.tshia.tiggidytaggidy.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/** How often a followed download is read again. */
const val FOLLOW_EVERY_MILLIS = 1_000L

/**
 * Runs [action] every [everyMillis] while [active] is true and the app is started: for what has no
 * change signal, the model download (SPEC-app-shell, *First start*) and an AcoustID key waiting for
 * its approval. It stops by itself when [active] turns false or the screen leaves the composition.
 */
@Composable
fun FollowWhile(active: Boolean, everyMillis: Long = FOLLOW_EVERY_MILLIS, action: () -> Unit) {
    val latest by rememberUpdatedState(action)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(active, lifecycle) {
        if (!active) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(everyMillis)
                latest()
            }
        }
    }
}
