package ng.tshia.tiggidytaggidy.shell.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * A sheet from the bottom edge, as wide as the phone. It opens half way up; a swipe up shows all of
 * it, a swipe down takes it away, from the full height too, where material3 alone would stop half
 * way. Back and a tap above it close it as well. [content] gets the function a button closes it
 * with. [onClosed] is called once, when the sheet is gone, whichever way it went (SPEC-whats-new
 * 9).
 *
 * With [full] it opens at its whole height (SPEC-update-sheet 1). [ground] is the colour behind the
 * handle, for a sheet that begins with a coloured picture.
 *
 * With [TiggidySheetSurface] the only place that opts into material3's experimental sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TiggidySheet(
    onClosed: () -> Unit,
    full: Boolean = false,
    ground: Color = Color.Transparent,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    val state = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    val scope = rememberCoroutineScope()
    val latestOnClosed by rememberUpdatedState(onClosed)
    var touched by remember { mutableStateOf(false) }
    var gone by remember { mutableStateOf(false) }
    val finish = {
        if (!gone) {
            gone = true
            latestOnClosed()
        }
    }
    val close: () -> Unit = { scope.launch { state.hide() }.invokeOnCompletion { finish() } }

    if (full) {
        LaunchedEffect(state) {
            // material3 shows half of a high sheet first: on from there as soon as it has begun.
            snapshotFlow { state.currentValue }.first { it != SheetValue.Hidden }
            state.expand()
        }
    }

    // On its way from the full height to the half one with no finger on it: let go downwards, or
    // Back. Either way it is meant to go.
    LaunchedEffect(state) {
        var full = false
        snapshotFlow { Triple(state.currentValue, state.targetValue, touched) }
            .collect { (current, target, finger) ->
                if (current == SheetValue.Expanded) full = true
                if (full && !finger && target == SheetValue.PartiallyExpanded) {
                    full = false
                    close()
                }
            }
    }

    // Only looks at the finger, takes nothing from the sheet or what is in it. It sits on the
    // handle
    // and the content and not on the sheet itself: the sheet's own modifier reaches over the screen
    // above it too and would keep the tap there from closing it.
    val watch =
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    touched = event.changes.any { it.pressed }
                }
            }
        }
    ModalBottomSheet(
        onDismissRequest = finish,
        sheetState = state,
        dragHandle = { SheetHandle(watch.background(ground)) },
    ) {
        Column(watch) { content(close) }
    }
}

/** The handle, over the whole width, so that a pull beside the mark is seen as well. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetHandle(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        BottomSheetDefaults.DragHandle()
    }
}

/** The sheet's own surface at its full height without a window, for the picture tests. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TiggidySheetSurface(
    ground: Color = Color.Transparent,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = BottomSheetDefaults.ExpandedShape,
        color = BottomSheetDefaults.ContainerColor,
    ) {
        Column {
            SheetHandle(Modifier.background(ground))
            content()
        }
    }
}
