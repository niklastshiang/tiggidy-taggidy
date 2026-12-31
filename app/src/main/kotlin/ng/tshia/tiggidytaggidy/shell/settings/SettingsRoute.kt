package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import ng.tshia.tiggidytaggidy.identify.KeyStanding
import ng.tshia.tiggidytaggidy.shell.BarCounts
import ng.tshia.tiggidytaggidy.shell.ComesToFrontEffect
import ng.tshia.tiggidytaggidy.shell.FollowWhile
import ng.tshia.tiggidytaggidy.shell.Place
import ng.tshia.tiggidytaggidy.shell.backup.BackupController
import ng.tshia.tiggidytaggidy.shell.backup.BackupRoute
import ng.tshia.tiggidytaggidy.shell.leaveout.LeaveOutController
import ng.tshia.tiggidytaggidy.shell.leaveout.LeaveOutRoute
import ng.tshia.tiggidytaggidy.shell.setup.FixLauncher
import ng.tshia.tiggidytaggidy.shell.status.StatusDetailsController
import ng.tshia.tiggidytaggidy.shell.update.UpdateController
import ng.tshia.tiggidytaggidy.shell.update.openInstallPermission
import ng.tshia.tiggidytaggidy.shell.update.updateSwitch

/**
 * The settings as the app shows them: [controller]'s state drawn as [SettingsTiles] or, with a
 * [place], as its [SettingsPage], the requirements' fixes carried out through [FixLauncher] (the
 * models' consent is part of Download), and the state read again each time the screen comes to the
 * front and every second while the model download runs. [onTop] says whether the screen is the one
 * on top: the shell keeps the previous screen composed under it, and a screen only comes to the
 * front when it is on top. [onLicences] opens the licences, [onCleanUp] the clean-up of the lyrics,
 * [onWhatIsNew] the news window. [details] is the state holder of the section "What the app is
 * doing" (SPEC-status 14): read when the tiles or its page come to the front and every second while
 * they are on top; without it the section is not shown. [onOpen] opens a tile's page; [counts] and
 * [onPlace] are the bar's. [leaveOut] is the state holder of the page "Folders", [backup] the one
 * of the page "Backup", [updates] the one of the app's own updates (none when a store does it).
 */
@Composable
fun SettingsRoute(
    controller: SettingsController,
    onBack: () -> Unit,
    onTop: Boolean,
    modifier: Modifier = Modifier,
    onLicences: () -> Unit = {},
    onCleanUp: () -> Unit = {},
    onWhatIsNew: () -> Unit = {},
    details: StatusDetailsController? = null,
    place: SettingsPlace? = null,
    onOpen: (SettingsPlace) -> Unit = {},
    counts: BarCounts = BarCounts(),
    onPlace: (Place) -> Unit = {},
    leaveOut: LeaveOutController? = null,
    backup: BackupController? = null,
    updates: UpdateController? = null,
) {
    if (place == SettingsPlace.LEAVE_OUT && leaveOut != null) {
        LeaveOutRoute(leaveOut, onBack, onTop, modifier)
        return
    }
    if (place == SettingsPlace.BACKUP && backup != null) {
        ComesToFrontEffect(onTop) { controller.reload() }
        val settings by controller.state.collectAsState()
        // A restored backup changes the settings, which the theme and the tiles follow.
        val changes = backup.state.collectAsState().value.changes
        LaunchedEffect(changes) { if (changes > 0) controller.reload() }
        // A build without the app's key cannot connect.
        val connect = { onOpen(SettingsPlace.ACOUSTID) }.takeIf { settings?.acoustId != null }
        BackupRoute(backup, onBack, connect, onTop, modifier)
        return
    }
    val shownDetails = details.takeIf { place == null || place == SettingsPlace.RUNNING }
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
    ComesToFrontEffect(onTop) {
        controller.reload()
        // The owner may come back from approving the key in the browser.
        controller.checkAcoustId()
        // The owner may come back from Android's page for the permission.
        updates?.reload()
        // The tile's line needs no counts, and counting takes long in a large library.
        if (place == null) shownDetails?.reloadTile() else shownDetails?.reload()
    }

    val state by controller.state.collectAsState()
    val modeSwitch by controller.modeSwitch.collectAsState()
    val downloading =
        state?.let {
            (it.modelsConsented &&
                it.models.any { row -> row.condition != ModelCondition.Ready }) ||
                (it.genreMood.consented &&
                    it.genreMood.rows.any { row -> row.condition != ModelCondition.Ready })
        } == true
    FollowWhile(onTop && downloading) { controller.reload() }
    // What the app is doing changes without a signal, so the section is read every second.
    FollowWhile(onTop && shownDetails != null) {
        if (place == null) shownDetails?.reloadTile() else shownDetails?.follow()
    }
    val doing =
        shownDetails?.let { if (place == null) it.tile else it.state }?.collectAsState()?.value
    val waiting = state?.acoustId?.standing is KeyStanding.Waiting
    FollowWhile(onTop && waiting, ACOUSTID_EVERY_MILLIS) { controller.checkAcoustId() }
    val open =
        remember(context) {
            { url: String -> context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
        }
    val updateState = updates?.state?.collectAsState()?.value
    val shown = state?.copy(updates = updateState) ?: return
    val actions =
        PageActions(
            bar = controller::setOnBar,
            coverFill = controller::setCoverFill,
            coverImprove = controller::setCoverImprove,
            coverQuality = controller::setCoverQuality,
            coverShrink = controller::setCoverShrink,
            coverLimit = controller::setCoverLimit,
            grouping = controller::setGrouping,
            colours = controller::setColours,
            colourBlock = controller::setColourBlock,
            textThickness = controller::setTextThickness,
            writeMode = controller::setWriteMode,
            confirmModeSwitch = controller::confirmModeSwitch,
            cancelModeSwitch = controller::cancelModeSwitch,
            workOnExisting = controller::setWorkOnExisting,
            checkLyrics = controller::setCheckLyrics,
            interval = controller::setInterval,
            manualMetered = controller::setManualMetered,
            lookupsMetered = controller::setLookupsMetered,
            modelsMetered = controller::setModelsMetered,
            download = controller::download,
            deleteModels = controller::deleteModels,
            downloadGenreMood = controller::downloadGenreMood,
            deleteGenreMood = controller::deleteGenreMood,
            deleteUndo = controller::deleteUndo,
            fix = { status -> controller.fix(status, launcher::launch) },
            acoustId =
                AcoustIdActions(
                    connect = { controller.connectAcoustId(open) },
                    open = open,
                    cancel = controller::cancelAcoustId,
                    paste = controller::pasteAcoustId,
                    pasteClosed = controller::pasteClosed,
                    remove = controller::removeAcoustId,
                ),
            licences = onLicences,
            cleanUp = onCleanUp,
            newsWanted = controller::setNewsWanted,
            whatIsNew = onWhatIsNew,
            updatesWanted =
                updateSwitch(context, updateState?.allowed != false) { updates?.setWanted(it) },
            lookForUpdates = { updates?.look() },
            installUpdate = { updates?.install() },
            allowUpdates = { openInstallPermission(context) },
        )
    val search = controller.search
    if (place == null) {
        SettingsTiles(
            shown,
            onOpen,
            modifier,
            doing,
            counts,
            onPlace,
            onTop,
            search,
            actions,
            modeSwitch,
        )
        return
    }
    SettingsPage(
        place,
        shown,
        actions,
        onBack,
        modifier,
        modeSwitch,
        doing,
        onTop,
        search.ringed,
        search::ringShown,
    )
}

/** How often a key waiting for its approval is asked about while the settings are shown. */
private const val ACOUSTID_EVERY_MILLIS = 3_000L
