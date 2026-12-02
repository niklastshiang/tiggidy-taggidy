package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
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
 * The list as the app shows it: [controller]'s state drawn by [ListScreen], the notices' fixes
 * carried out through [FixLauncher] ([consent] records the consent and starts the download), and
 * the index scan run again each time the list comes to the front (SPEC-app-shell, *The index*).
 */
@Composable
fun ListRoute(
    controller: ListController,
    thumbnails: ThumbnailLoader,
    consent: () -> Unit,
    onOpenSong: (Uri) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val dialog =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            controller.fixReturned()
        }
    val launcher =
        remember(controller, context, dialog, consent) {
            FixLauncher(context.packageName, dialog::launch, context::startActivity) {
                consent()
                controller.fixReturned()
            }
        }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { controller.cameToFront() }

    val state by controller.state.collectAsState()
    state?.let { shown ->
        ListScreen(
            shown,
            thumbnails,
            onOpenSong = onOpenSong,
            onOpenSettings = onOpenSettings,
            onToggleFilter = controller::toggleFilter,
            onToggleExisting = controller::toggleExisting,
            onFix = { status -> controller.fix(status, launcher::launch) },
            onCancel = controller::cancel,
            onStartSync = controller::startSync,
            modifier = modifier,
        )
    }
}
