package ng.tshia.tiggidytaggidy.shell

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ng.tshia.tiggidytaggidy.R

/**
 * The frame of the four destinations: the system's back gesture (predictive back) pops
 * [navigator]'s stack, and every destination sits inside the safe area, so nothing is drawn under
 * the status bar, the navigation bar, the display cutout or the keyboard. [setup] draws the setup,
 * [list] the list and [song] a song; the settings are a placeholder until their screen is built.
 */
@Composable
fun TiggidyShell(
    navigator: Navigator,
    setup: @Composable () -> Unit,
    list: @Composable () -> Unit,
    song: @Composable (Destination.Song) -> Unit,
) {
    BackHandler(enabled = navigator.canGoBack) { navigator.back() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            when (val destination = navigator.current) {
                Destination.Setup -> setup()
                Destination.List -> list()
                is Destination.Song -> song(destination)
                Destination.Settings -> PlaceholderScreen(R.string.title_settings)
            }
        }
    }
}

/** A destination that is not built yet: only its title. */
@Composable
fun PlaceholderScreen(@StringRes title: Int) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(stringResource(title), style = MaterialTheme.typography.headlineMedium)
    }
}
