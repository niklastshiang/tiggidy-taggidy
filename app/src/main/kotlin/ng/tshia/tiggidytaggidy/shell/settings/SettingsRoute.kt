package ng.tshia.tiggidytaggidy.shell.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import ng.tshia.tiggidytaggidy.shell.ComesToFrontEffect
import ng.tshia.tiggidytaggidy.shell.FollowWhile
import ng.tshia.tiggidytaggidy.shell.setup.FixLauncher

/**
 * The settings as the app shows them: [controller]'s state drawn by [SettingsScreen], the
 * requirements' fixes carried out through [FixLauncher] (the models' consent is part of Download),
 * and the state read again each time the screen comes to the front and every second while the model
 * download runs. [onTop] says whether the screen is the one on top: the shell keeps the previous
 * screen composed under it, and a screen only comes to the front when it is on top.
 */
@Composable
fun SettingsRoute(
    controller: SettingsController,
    onBack: () -> Unit,
    onTop: Boolean,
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
    ComesToFrontEffect(onTop) { controller.reload() }

    val state by controller.state.collectAsState()
    val downloading =
        state?.let {
            it.modelsConsented && it.models.any { row -> row.condition != ModelCondition.Ready }
        } == true
    FollowWhile(onTop && downloading) { controller.reload() }
    state?.let { shown ->
        SettingsScreen(
            shown,
            onBack = onBack,
            onBar = controller::setOnBar,
            onGrouping = controller::setGrouping,
            onCoverQuality = controller::setCoverQuality,
            onColours = controller::setColours,
            onColourBlock = controller::setColourBlock,
            onWorkOnExisting = controller::setWorkOnExisting,
            onCheckLyrics = controller::setCheckLyrics,
            onInterval = controller::setInterval,
            onDownload = controller::download,
            onDeleteModels = controller::deleteModels,
            onDeleteUndo = controller::deleteUndo,
            onFix = { status -> controller.fix(status, launcher::launch) },
            modifier = modifier,
        )
    }
}
