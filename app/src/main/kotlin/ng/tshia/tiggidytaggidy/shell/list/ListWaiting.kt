package ng.tshia.tiggidytaggidy.shell.list

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.BarCounts
import ng.tshia.tiggidytaggidy.shell.Place
import ng.tshia.tiggidytaggidy.shell.PlacesBar
import ng.tshia.tiggidytaggidy.shell.parts.HeroText
import ng.tshia.tiggidytaggidy.shell.parts.TiggidyLoading

/**
 * The list's place until its first state is there (SPEC-quick-open 1 to 3): the title and the bar
 * where [ListScreen] has them, and after [QUICK_MS] the record. [suggestions]: the place shown is
 * that of the suggestions.
 */
@Composable
internal fun ListWaiting(
    suggestions: Boolean,
    onShowSongs: () -> Unit,
    onLookThrough: () -> Unit,
    onOpenLog: () -> Unit,
    onOpenSettings: () -> Unit,
    onTop: Boolean,
    modifier: Modifier = Modifier,
) {
    var long by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(QUICK_MS)
        long = true
    }
    BackHandler(enabled = onTop && suggestions, onBack = onShowSongs)
    Box(modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 16.dp)) {
            HeroText(
                stringResource(
                    if (suggestions) R.string.place_suggestions else R.string.list_title,
                ),
                Modifier.weight(1f),
            )
            // The room of the list's buttons, so that the title does not break differently.
            Spacer(Modifier.width(if (suggestions) 48.dp else 96.dp))
        }
        // Drawn once and left alone: the cores are for the list (SPEC-quick-open 2).
        if (long) TiggidyLoading(null, Modifier.align(Alignment.Center), turns = false)
        PlacesBar(
            if (suggestions) Place.SUGGESTIONS else Place.SONGS,
            BarCounts(),
            onPlace = {
                when (it) {
                    Place.SONGS -> onShowSongs()
                    Place.SUGGESTIONS -> onLookThrough()
                    Place.LOG -> onOpenLog()
                    Place.SETTINGS -> onOpenSettings()
                }
            },
            onTop,
            workToCome = true,
        )
    }
}

/** A list that is there sooner shows no record: it would only flash. */
private const val QUICK_MS = 300L
