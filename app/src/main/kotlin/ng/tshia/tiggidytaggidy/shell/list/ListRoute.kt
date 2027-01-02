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
import ng.tshia.tiggidytaggidy.library.readPluggedIn
import ng.tshia.tiggidytaggidy.pipeline.readLowWithoutCharger
import ng.tshia.tiggidytaggidy.pipeline.readRequestReach
import ng.tshia.tiggidytaggidy.shell.ComesToFrontEffect
import ng.tshia.tiggidytaggidy.shell.FollowWhile
import ng.tshia.tiggidytaggidy.shell.duplicates.DuplicatesOffer
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.FixLauncher
import ng.tshia.tiggidytaggidy.shell.status.WatchPlugAndNetwork
import ng.tshia.tiggidytaggidy.shell.status.WatchWhileStarted
import ng.tshia.tiggidytaggidy.shell.studio.StudioController
import ng.tshia.tiggidytaggidy.shell.studio.rememberStudioView
import ng.tshia.tiggidytaggidy.shell.update.UpdateController
import ng.tshia.tiggidytaggidy.shell.update.UpdateOffer
import ng.tshia.tiggidytaggidy.shell.update.updateSwitch
import ng.tshia.tiggidytaggidy.shell.wrapup.WrapUpOffer

/**
 * The list as the app shows it: [controller]'s state drawn by [ListScreen], [ListWaiting] until
 * there is one, the notices' fixes carried out through [FixLauncher] ([consent] records the consent
 * and starts the download), and the index scan run again each time the list comes to the front
 * (SPEC-app-shell, *The index*), and the notices read again every second while the model download
 * runs. [onTop] says whether the screen is the one on top: the shell keeps the previous screen
 * composed under it, and a screen only comes to the front when it is on top.
 */
@Composable
fun ListRoute(
    controller: ListController,
    thumbnails: ThumbnailLoader,
    consent: () -> Unit,
    onOpenSong: (Uri) -> Unit,
    onOpenSettings: () -> Unit,
    onTop: Boolean,
    modifier: Modifier = Modifier,
    onOpenLog: () -> Unit = {},
    duplicates: DuplicatesOffer = DuplicatesOffer(),
    /** Reads the view behind the status card; null: there is none. */
    studio: StudioController? = null,
    onOpenRunning: () -> Unit = {},
    /** The card of the Wrap-Up above the songs; null: there is none. */
    wrapUp: WrapUpOffer? = null,
    /** The app's own updates, for the card that asks once; null: a store updates the app. */
    updates: UpdateController? = null,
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
    ComesToFrontEffect(onTop) {
        controller.cameToFront()
        updates?.cameToFront()
    }

    val state by controller.state.collectAsState()
    val downloading =
        state?.notices.orEmpty().any { (it.fix as? Fix.DownloadModels)?.consented == true }
    FollowWhile(onTop && downloading) { controller.reload() }
    val statusCard by controller.statusCard.collectAsState()
    // The card's own clock: "in about N minutes" is read again once a minute while it is in front.
    FollowWhile(onTop, everyMillis = STATUS_TICK_MS) { controller.refreshStatus() }
    WatchPlugAndNetwork(onTop) { controller.refreshStatus() }
    WatchWhileStarted(onTop, controller::watchStatus)
    // Asked of what is drawn, not of the tap: from Suggestions to the log the songs are the list's
    // place again, but nobody sees them (SPEC-new-songs-badge 2).
    WatchWhileStarted(onTop && state?.onlySuggestions == false, controller::watchSongs)
    val studioView = studio?.let { rememberStudioView(it, onTop, onOpenRunning) }
    val updateState = updates?.state?.collectAsState()?.value
    if (state == null) {
        val suggestions by controller.showsSuggestions.collectAsState()
        ListWaiting(
            suggestions,
            onShowSongs = controller::showSongs,
            onLookThrough = controller::lookThrough,
            onOpenLog = onOpenLog,
            onOpenSettings = onOpenSettings,
            onTop = onTop,
            modifier = modifier,
        )
    }
    state?.let { shown ->
        ListScreen(
            shown,
            thumbnails,
            onOpenSong = onOpenSong,
            onOpenSettings = onOpenSettings,
            onToggleFilter = controller::toggleFilter,
            onToggleExisting = controller::toggleExisting,
            onToggleGroup = controller::toggleGroup,
            onOrder = controller::setOrder,
            onShowSongs = controller::showSongs,
            onOpenLog = onOpenLog,
            onLookThrough = controller::lookThrough,
            onAcceptAll = controller::askAcceptAll,
            onConfirmAcceptAll = controller::confirmAcceptAll,
            onDismissQuestion = controller::dismissQuestion,
            onCancelAcceptAll = controller::cancelAcceptAll,
            onDismissAcceptAll = controller::dismissAcceptAll,
            onAskTakeBackRun = controller::askTakeBackRun,
            onConfirmTakeBackRun = controller::confirmTakeBackRun,
            onDismissTakeBackRun = controller::dismissTakeBackRun,
            onNotNowGenreMood = controller::notNowGenreMood,
            onDownloadGenreMood = controller::acceptGenreMood,
            onTryGrantsAgain = controller::tryGrantsAgain,
            onFix = { status -> controller.fix(status, launcher::launch) },
            onCancel = controller::cancel,
            onStartSync = controller::startSync,
            onPulled = controller::lookAgain,
            modifier = modifier,
            onAskTakeBackLastRun = controller::askTakeBackLastRun,
            onTop = onTop,
            search = controller.search,
            lowWithoutCharger = { readLowWithoutCharger(context) },
            pluggedIn = { readPluggedIn(context) },
            requestReach = { readRequestReach(context) },
            statusCard = statusCard,
            duplicates = duplicates,
            studio = studioView,
            wrapUp = wrapUp,
            updateOffer =
                if (updates == null || updateState?.asks != true) null
                else
                    UpdateOffer(
                        onYes = {
                            updateSwitch(context, updateState.allowed, updates::setWanted)(true)
                        },
                        onNo = { updates.decline() },
                    ),
        )
    }
}

private const val STATUS_TICK_MS = 60_000L
