package ng.tshia.tiggidytaggidy.shell.backup

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import java.time.LocalDate
import ng.tshia.tiggidytaggidy.backup.backupName
import ng.tshia.tiggidytaggidy.shell.ComesToFrontEffect

/**
 * The page "Backup" on [controller], read again each time it comes to the front; a file that is
 * open takes its place. [onConnect] opens the page of AcoustID; null where the app cannot connect.
 */
@Composable
fun BackupRoute(
    controller: BackupController,
    onBack: () -> Unit,
    onConnect: (() -> Unit)?,
    onTop: Boolean,
    modifier: Modifier = Modifier,
) {
    ComesToFrontEffect(onTop) { controller.reload() }
    val state by controller.state.collectAsState()
    val open = rememberOpenBackup(controller)
    val create =
        rememberLauncherForActivityResult(CreateDocument(BACKUP_TYPE)) { controller.save(it) }
    val file = state.open
    if (file != null) {
        BackHandler(enabled = onTop, onBack = controller::close)
        OpenFileScreen(state, file, controller, open, modifier)
        return
    }
    BackupPage(
        state,
        BackupActions(
            save = { password ->
                controller.prepare(password)
                try {
                    create.launch(backupName(LocalDate.now()))
                } catch (_: ActivityNotFoundException) {
                    controller.withoutPicker()
                }
            },
            open = open,
            connect = onConnect,
            settle = controller::settle,
            undo = controller::undo,
        ),
        onBack,
        modifier,
        onTop,
    )
}

/**
 * The setup's first question, "Been here before?" (SPEC-backup 18): [onWithout] begins without a
 * backup, [onRestored] goes on after one was restored.
 */
@Composable
fun BackupWelcomeRoute(
    controller: BackupController?,
    onWithout: () -> Unit,
    onRestored: () -> Unit,
    onTop: Boolean,
    modifier: Modifier = Modifier,
) {
    if (controller == null) {
        LaunchedEffect(Unit) { onWithout() }
        return
    }
    val state by controller.state.collectAsState()
    val open = rememberOpenBackup(controller)
    LaunchedEffect(state.changes) { if (state.changes > 0) onRestored() }
    val file = state.open
    if (file == null) {
        BackupWelcome(state, open, onWithout, modifier, onTop)
    } else {
        BackHandler(enabled = onTop, onBack = controller::close)
        OpenFileScreen(state, file, controller, open, modifier)
    }
}

@Composable
private fun OpenFileScreen(
    state: BackupState,
    file: OpenFile,
    controller: BackupController,
    open: () -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    OpenFilePage(
        state,
        file,
        OpenFileActions(
            close = controller::close,
            openOther = open,
            getNewVersion = {
                context.startActivity(Intent(Intent.ACTION_VIEW, RELEASES.toUri()))
            },
            unlock = controller::unlock,
            choose = controller::choose,
            restore = controller::restore,
        ),
        modifier,
    )
}

/** Opens the file picker for a backup, after asking for the music where that is not allowed yet. */
@Composable
private fun rememberOpenBackup(controller: BackupController): () -> Unit {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(OpenDocument()) { controller.open(it) }
    val pick = {
        try {
            // Not only the type it was saved with: a file that was sent often has lost it.
            picker.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            controller.withoutPicker()
        }
    }
    val asking =
        rememberLauncherForActivityResult(RequestPermission()) { granted ->
            if (granted) pick() else controller.openWithoutSongs()
        }
    return {
        val permission = Manifest.permission.READ_MEDIA_AUDIO
        if (context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) pick()
        else asking.launch(permission)
    }
}

internal const val BACKUP_TYPE = "application/json"

private const val RELEASES = "https://github.com/niklastshiang/tiggidy-taggidy/releases"
