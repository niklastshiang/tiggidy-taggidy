package ng.tshia.tiggidytaggidy.shell.wrapup

import android.content.Context
import android.util.Log
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.ComesToFrontEffect
import ng.tshia.tiggidytaggidy.shell.news.NEWS_ENTRIES
import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber
import ng.tshia.tiggidytaggidy.shell.parts.TiggidySheet
import ng.tshia.tiggidytaggidy.shell.parts.motionAllowed
import ng.tshia.tiggidytaggidy.shell.song.moodWordFor

/**
 * The pages as the app shows them. [covered] says that the news of a release lie over them, which
 * [onRelease] opens.
 */
@Composable
fun WrapUpRoute(
    controller: WrapUpController,
    onClose: () -> Unit,
    onTop: Boolean,
    covered: Boolean,
    onRelease: (ReleaseNumber) -> Unit,
) {
    val context = LocalContext.current
    ComesToFrontEffect(onTop) { controller.opened() }
    val state by controller.state.collectAsState()
    var page by remember { mutableStateOf(WrapPage.OPENING) }
    BarSigns(dark = onTop && lookOf(page).darkInk, ours = onTop)
    val up = state?.wrapUp
    if (up == null) {
        Box(Modifier.fillMaxSize().background(lookOf(WrapPage.OPENING).ground))
        return
    }
    val catchers = NEWS_ENTRIES.associate { it.release to it.catcher }
    val stops =
        up.tour.mapNotNull { release ->
            catchers[release]?.let { TourStop(release, stringResource(it)) }
        }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }
    val moodWord: @Composable (String) -> String = { mood ->
        moodWordFor(mood)?.let { stringResource(it) } ?: mood
    }
    WrapUpStory(
        up,
        stops,
        rememberWrapWords(),
        WrapUpPace(
            moves = motionAllowed(context) || true,
            byItself = touchExploration() || true,
            stopped = !onTop || (covered && sharing) || !lifecycle.isAtLeast(Lifecycle.State.CREATED),
        ),
        WrapUpTaps(onClose, { sharing = true }, onRelease) { page = it },
        moodWord,
        insets =
            Modifier.windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical),
            ),
    )
    if (sharing) {
        TiggidySheet(onClosed = { sharing = false }) { close ->
            PictureChoice(PicturePage(up, page, stops, moodWord)) { shape, drawn ->
                scope.launch {
                    if (!share(context, drawn, pictureName(up.span.year, page, shape))) {
                        Toast.makeText(context, R.string.wrap_share_failed, Toast.LENGTH_LONG)
                            .show()
                    }
                    close()
                }
            }
        }
    }
}

/** Makes a file of what was [drawn] and hands it on; false when that went wrong. */
private suspend fun share(context: Context, drawn: GraphicsLayer, name: String): Boolean =
    try {
        val picture = drawn.toImageBitmap().asAndroidBitmap()
        val file = withContext(Dispatchers.IO) { writePicture(context, picture, name) }
        sharePicture(context, file)
    } catch (e: IOException) {
        Log.w("WrapUp", "the picture could not be made: $e", e)
        false
    }

/** Makes the signs of the system's bars [dark] while the pages are [ours] to look at. */
@Composable
private fun BarSigns(dark: Boolean, ours: Boolean) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window, dark, ours) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        val before = bars.isAppearanceLightStatusBars to bars.isAppearanceLightNavigationBars
        if (ours) {
            bars.isAppearanceLightStatusBars = dark
            bars.isAppearanceLightNavigationBars = dark
        }
        onDispose {
            if (ours) {
                bars.isAppearanceLightStatusBars = before.first
                bars.isAppearanceLightNavigationBars = before.second
            }
        }
    }
}

/** Whether a screen reader is on that is used by touch, as TalkBack is. */
@Composable
private fun touchExploration(): Boolean {
    val context: Context = LocalContext.current
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var on by remember(manager) { mutableStateOf(manager.isTouchExplorationEnabled) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { on = it }
        manager.addTouchExplorationStateChangeListener(listener)
        onDispose { manager.removeTouchExplorationStateChangeListener(listener) }
    }
    return on
}
