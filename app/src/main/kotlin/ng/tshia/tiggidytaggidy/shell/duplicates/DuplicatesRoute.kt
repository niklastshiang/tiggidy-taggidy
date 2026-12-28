package ng.tshia.tiggidytaggidy.shell.duplicates

import android.app.Activity
import android.content.ActivityNotFoundException
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import ng.tshia.tiggidytaggidy.shell.ComesToFrontEffect
import ng.tshia.tiggidytaggidy.shell.list.ThumbnailLoader

/** What the card says and opens: how many [songs] are there twice, and the covers of the first. */
data class DuplicatesOffer(
    val songs: Int = 0,
    val covers: List<String?> = emptyList(),
    val onOpen: () -> Unit = {},
)

/** The card for [state]; no songs before the first read. */
fun duplicatesOffer(state: DuplicatesState?, onOpen: () -> Unit): DuplicatesOffer {
    val sets = state?.sets.orEmpty()
    val covers = sets.firstOrNull()?.files.orEmpty().map { it.song.thumbnail }
    return DuplicatesOffer(sets.size, covers, onOpen)
}

/**
 * Keeps the groups and the trash up to date while a screen that shows them is [onTop]
 * (SPEC-duplicates 15); its note goes with it.
 */
@Composable
fun DuplicatesUpToDate(controller: DuplicatesController, onTop: Boolean) {
    ComesToFrontEffect(onTop) { controller.reload() }
    LaunchedEffect(controller, onTop) { if (onTop) controller.follow() }
    DisposableEffect(controller, onTop) { onDispose { if (onTop) controller.quiet() } }
}

/** Hands the requests of [controller] to the system, and tells it when the system is done. */
@Composable
fun TrashRequests(controller: DuplicatesController) {
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
            controller.answered(asked = it.resultCode == Activity.RESULT_OK)
        }
    val request by controller.request.collectAsState()
    LaunchedEffect(request) {
        val sender = request ?: return@LaunchedEffect
        controller.launched()
        try {
            launcher.launch(IntentSenderRequest.Builder(sender).build())
        } catch (e: ActivityNotFoundException) {
            Log.w("TiggidyDuplicates", "the system's request could not be shown: $e", e)
            controller.answered(asked = true)
        }
    }
}

/** The page of the songs that are there twice, on [controller]. */
@Composable
fun DuplicatesRoute(
    controller: DuplicatesController,
    thumbnails: ThumbnailLoader,
    onBack: () -> Unit,
    onOpen: (Uri) -> Unit,
    onTop: Boolean,
) {
    DuplicatesUpToDate(controller, onTop)
    val state by controller.state.collectAsState()
    state?.let { DuplicatesPage(it, thumbnails, onBack, onOpen, controller::askAgain) }
}

/** The files of the group of [uri]; [onDone] when there is no such group (any more). */
@Composable
fun WhichStaysRoute(
    controller: DuplicatesController,
    uri: Uri,
    thumbnails: ThumbnailLoader,
    onBack: () -> Unit,
    onDone: () -> Unit,
    onTop: Boolean,
) {
    DuplicatesUpToDate(controller, onTop)
    val state by controller.state.collectAsState()
    val shown = state ?: return
    val set = shown.setOf(uri)
    LaunchedEffect(set == null, onTop) { if (set == null && onTop) onDone() }
    if (set == null) return
    WhichStaysPage(
        set,
        shown.note,
        thumbnails,
        onBack,
        onKeepAll = { controller.keepAll(set) },
        onKeep = { controller.ask(set, it) },
    )
    shown.question?.let { TrashDialog(it, controller::confirm, controller::dismiss) }
}
