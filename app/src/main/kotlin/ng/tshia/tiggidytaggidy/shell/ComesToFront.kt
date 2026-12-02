package ng.tshia.tiggidytaggidy.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.LifecycleResumeEffect

/**
 * Runs [action] each time the screen "comes to the front": when the activity is resumed while
 * [onTop] is true, again after the activity was paused and resumed, and again when [onTop] turns
 * true. The shell keeps the previous screen composed under the current one, so a screen cannot tell
 * by being composed that it is on top again; [onTop] says so.
 */
@Composable
fun ComesToFrontEffect(onTop: Boolean, action: () -> Unit) {
    val latest by rememberUpdatedState(action)
    LifecycleResumeEffect(onTop) {
        if (onTop) latest()
        onPauseOrDispose {}
    }
}
