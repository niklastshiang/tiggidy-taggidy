package ng.tshia.tiggidytaggidy.shell.setup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import ng.tshia.tiggidytaggidy.shell.ComesToFrontEffect
import ng.tshia.tiggidytaggidy.shell.FollowWhile
import ng.tshia.tiggidytaggidy.shell.backup.BackupController
import ng.tshia.tiggidytaggidy.shell.backup.BackupWelcomeRoute
import ng.tshia.tiggidytaggidy.shell.index.ScanProgress

/**
 * The setup as the app shows it: [flow]'s state drawn as a step or as the first scan, the fixes
 * carried out through [FixLauncher], every step read again when the app comes back to the front
 * (SPEC-app-shell, *First start*) and every second while the model download runs, and [onDone] once
 * the setup is over. [scope] outlives the composition (the scan must not stop when the screen
 * turns); [advance] moves on with it. [onTop] says whether the screen is the one on top: the shell
 * keeps the previous screen composed under it, and a screen only comes to the front when it is on
 * top. [backup] opens and restores a backup for the first question, and [onRestored] says that the
 * settings are others now.
 */
@Composable
fun SetupRoute(
    flow: SetupFlow,
    scope: CoroutineScope,
    onDone: () -> Unit,
    onTop: Boolean,
    modifier: Modifier = Modifier,
    backup: BackupController? = null,
    onRestored: () -> Unit = {},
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
    var returns by remember { mutableIntStateOf(0) }
    ComesToFrontEffect(onTop) {
        flow.reread()
        returns++
    }

    val state by flow.current.collectAsState()
    val downloading =
        (state as? SetupState.AtStep)?.current?.let {
            !it.met && (it.fix as? Fix.DownloadModels)?.consented == true
        } == true
    FollowWhile(onTop && downloading) { flow.reread() }
    val progress by flow.scanProgress.collectAsState()
    val chosenMode by flow.chosenMode.collectAsState()
    val modeNotSaved by flow.modeNotSaved.collectAsState()
    val chosenBar by flow.chosenBar.collectAsState()
    val barNotSaved by flow.barNotSaved.collectAsState()
    val existingOn by flow.existingOn.collectAsState()
    val songCount by flow.songCount.collectAsState()
    // The number is read when the mode step opens and when the app comes back to the setup.
    val atModeStep = (state as? SetupState.AtStep)?.current?.step == SetupStep.WRITE_MODE
    LaunchedEffect(atModeStep, returns) { if (atModeStep) flow.readSongCount() }
    when (val shown = state) {
        SetupState.Welcome ->
            BackupWelcomeRoute(
                backup,
                onWithout = flow::beginWithout,
                onRestored = {
                    flow.beginRestored()
                    onRestored()
                },
                onTop,
                modifier,
            )
        is SetupState.AtStep ->
            SetupStepScreen(
                shown,
                onFix = launcher::launch,
                onAdvance = { scope.launch { flow.advance() } },
                modifier,
                selectedMode = chosenMode,
                onSelectMode = flow::selectMode,
                onConfirmMode = { scope.launch { flow.confirmMode() } },
                modeNotSaved = modeNotSaved,
                existingOn = existingOn,
                songCount = songCount,
                onSelectExisting = flow::selectExisting,
                bar = chosenBar,
                onSelectBar = flow::selectBar,
                onSelectCoverImprove = flow::selectCoverImprove,
                onConfirmBar = { scope.launch { flow.confirmBar() } },
                barNotSaved = barNotSaved,
                onSelectModelsMetered = { scope.launch { flow.setModelsMetered(it) } },
            )
        SetupState.Scanning -> ScanScreen(progress ?: ScanProgress(0, 0), modifier)
        SetupState.Done -> LaunchedEffect(Unit) { onDone() }
    }
}
