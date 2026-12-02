package ng.tshia.tiggidytaggidy.shell.setup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import ng.tshia.tiggidytaggidy.shell.index.ScanProgress

/**
 * The setup as the app shows it: [flow]'s state drawn as a step or as the first scan, the fixes
 * carried out through [FixLauncher], every step read again when the app comes back to the front
 * (SPEC-app-shell, *First start*), and [onDone] once the setup is over. [scope] outlives the
 * composition (the scan must not stop when the screen turns); [advance] moves on with it.
 */
@Composable
fun SetupRoute(
    flow: SetupFlow,
    scope: CoroutineScope,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val dialog =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            flow.dialogReturned()
        }
    val launcher =
        remember(flow, context, dialog) {
            FixLauncher(context.packageName, dialog::launch, context::startActivity, flow::consent)
        }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { flow.reread() }

    val state by flow.current.collectAsState()
    val progress by flow.scanProgress.collectAsState()
    when (val shown = state) {
        is SetupState.AtStep ->
            SetupStepScreen(
                shown,
                onFix = launcher::launch,
                onAdvance = { scope.launch { flow.advance() } },
                modifier,
            )
        SetupState.Scanning -> ScanScreen(progress ?: ScanProgress(0, 0), modifier)
        SetupState.Done -> LaunchedEffect(Unit) { onDone() }
    }
}
