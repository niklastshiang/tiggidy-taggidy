package ng.tshia.tiggidytaggidy.shell.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import ng.tshia.tiggidytaggidy.shell.setup.FixLauncher

/**
 * The settings as the app shows them: [controller]'s state drawn by [SettingsScreen], the
 * requirements' fixes carried out through [FixLauncher] (the models' consent is part of Download),
 * and the state read again each time the screen comes to the front.
 */
@Composable
fun SettingsRoute(
    controller: SettingsController,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val dialog =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            controller.fixReturned()
        }
    val launcher =
        remember(controller, context, dialog) {
            FixLauncher(context.packageName, dialog::launch, context::startActivity) {
                controller.download()
            }
        }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { controller.reload() }

    val state by controller.state.collectAsState()
    state?.let { shown ->
        SettingsScreen(
            shown,
            onBack = onBack,
            onBar = controller::setOnBar,
            onGrouping = controller::setGrouping,
            onColours = controller::setColours,
            onWorkOnExisting = controller::setWorkOnExisting,
            onInterval = controller::setInterval,
            onDownload = controller::download,
            onDeleteModels = controller::deleteModels,
            onFix = { status -> controller.fix(status, launcher::launch) },
            modifier = modifier,
        )
    }
}
