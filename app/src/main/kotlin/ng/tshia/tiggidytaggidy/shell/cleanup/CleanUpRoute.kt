package ng.tshia.tiggidytaggidy.shell.cleanup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import ng.tshia.tiggidytaggidy.shell.ComesToFrontEffect

/**
 * The clean-up of every song's lyrics as the app shows it: [controller]'s state drawn by
 * [CleanUpScreen], looked through again each time the page comes to the front ([onTop]).
 */
@Composable
fun CleanUpRoute(controller: CleanUpController, onBack: () -> Unit, onTop: Boolean) {
    ComesToFrontEffect(onTop) { controller.show() }
    val view by controller.state.collectAsState()
    CleanUpScreen(
        view,
        onBack = onBack,
        onTick = controller::tick,
        onStart = controller::start,
        onStop = controller::stop,
    )
}
