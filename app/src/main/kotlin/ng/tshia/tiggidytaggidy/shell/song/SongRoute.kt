package ng.tshia.tiggidytaggidy.shell.song

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import ng.tshia.tiggidytaggidy.library.manageMediaIntent
import ng.tshia.tiggidytaggidy.shell.ComesToFrontEffect
import ng.tshia.tiggidytaggidy.shell.parts.LocalCoverFlight
import ng.tshia.tiggidytaggidy.shell.parts.openPage
import ng.tshia.tiggidytaggidy.shell.theme.CoverTheme

/**
 * One song as the app shows it: [controller]'s state drawn by [SongScreen]; it is read again each
 * time the screen comes to the front, the cover is sampled to the width of the screen, and the
 * screen takes its colours from the cover ([CoverTheme]). [onTop] says whether the screen is the
 * one on top: the shell keeps the previous screen composed under it, and a screen only comes to the
 * front when it is on top.
 */
@Composable
fun SongRoute(
    controller: SongController,
    onBack: () -> Unit,
    onTop: Boolean,
    modifier: Modifier = Modifier,
    onAssign: (() -> Unit)? = null,
    onOwnText: (() -> Unit)? = null,
) {
    val widthPx = LocalResources.current.displayMetrics.widthPixels
    // Opened from the list, the row's small cover is at hand: the view's colours come from it.
    val flight = LocalCoverFlight.current
    ComesToFrontEffect(onTop) { controller.show(widthPx, flight?.standIn(controller.uri)) }
    val state by controller.state.collectAsState()
    val cover by controller.cover.collectAsState()
    val hue by controller.coverHue.collectAsState()
    val undoResult by controller.undoResult.collectAsState()
    val undoneStepAt by controller.undoneStepAt.collectAsState()
    val beingAligned by controller.beingAligned.collectAsState()
    val swipe by controller.swipe.collectAsState()
    val explicitChoice by controller.explicitChoice.collectAsState()
    val tempoChoice by controller.tempoChoice.collectAsState()
    val cleanedUp by controller.cleanUpResult.collectAsState()
    val suggestions by controller.suggestions.collectAsState()
    val wayBackNote by controller.wayBackNote.collectAsState()
    val wayBackWorking by controller.wayBackWorking.collectAsState()
    val startOverNote by controller.startOverNote.collectAsState()
    val startingOver by controller.startingOver.collectAsState()
    val look by controller.lookState.collectAsState()
    val quiet by controller.quiet.collectAsState()
    val ownTextKept by controller.ownTextKept.collectAsState()
    val keepingOwnText by controller.keepingOwnText.collectAsState()
    val context = LocalContext.current
    var covOpened by rememberSaveable { mutableStateOf(false) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
            picked?.let {
                covOpened = false
                controller.picked(it, widthPx)
            }
        }
    val swipeActions =
        remember(controller) {
            SwipeActions(
                start = { controller.loadSwipe(widthPx) },
                settle = controller::settle,
                pick = {
                    picker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                openCov = { url -> if (openPage(context, url)) covOpened = true },
            )
        }
    // The shell leaves the top and the bottom of this screen to it (the cover goes under the
    // status bar, the cover's colours behind the navigation bar); what it has consumed elsewhere
    // reads as zero here.
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    state?.let { shown ->
        // After the first swipe the colours move with the page shown (expressive-look 15).
        CoverTheme(hue, animate = swipe != null) {
            SongScreen(
                shown,
                cover,
                onBack = onBack,
                onStartOver = { controller.startOver(widthPx) },
                startOverNote = startOverNote,
                startingOver = startingOver,
                modifier = modifier,
                undoResult = undoResult,
                undoneStepAt = undoneStepAt,
                onTakeBack = { controller.takeBack(widthPx) },
                topInset = insets.calculateTopPadding(),
                bottomInset = insets.calculateBottomPadding(),
                beingAligned = beingAligned,
                swipe = swipe,
                swipeActions = swipeActions,
                covOpened = covOpened,
                explicitChoice = explicitChoice,
                onExplicit = controller::setExplicit,
                tempoChoice = tempoChoice,
                onTempo = controller::setTempo,
                cleanedUp = cleanedUp,
                onCleanUp = { controller.cleanUp(it, widthPx) },
                suggestions = suggestions,
                onTick = controller::tick,
                onAccept = { controller.accept(widthPx) },
                onDeclineAll = { controller.declineAll(widthPx) },
                onAllow = { context.startActivity(manageMediaIntent(context.packageName)) },
                wayBackNote = wayBackNote,
                wayBackWorking = wayBackWorking,
                onWayBack = { controller.suggestAfterAll(it, widthPx) },
                look = look,
                onLook =
                    controller.canLook
                        .takeIf { it }
                        ?.let { { controller.lookForSuggestions(widthPx) } },
                quietSign = quiet,
                onAssign = onAssign,
                ownText =
                    onOwnText?.let {
                        OwnTextOffer(
                            open = it,
                            keep = { controller.keepWithoutTimes(widthPx) },
                            keeping = keepingOwnText,
                            kept = ownTextKept,
                        )
                    },
                onLeaveOut =
                    controller.canLeaveOut
                        .takeIf { it }
                        ?.let {
                            {
                                controller.leaveOut()
                                onBack()
                            }
                        },
            )
        }
    }
}
