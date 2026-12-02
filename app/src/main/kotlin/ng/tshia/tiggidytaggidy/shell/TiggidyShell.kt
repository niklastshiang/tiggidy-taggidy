package ng.tshia.tiggidytaggidy.shell

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * The frame of the four destinations: the system's back gesture (predictive back) pops
 * [navigator]'s stack, and every destination sits inside the safe area, so nothing is drawn under
 * the status bar, the navigation bar, the display cutout or the keyboard. [setup] draws the setup,
 * [list] the list, [song] a song and [settings] the settings.
 */
@Composable
fun TiggidyShell(
    navigator: Navigator,
    setup: @Composable () -> Unit,
    list: @Composable () -> Unit,
    song: @Composable (Destination.Song) -> Unit,
    settings: @Composable () -> Unit,
) {
    BackHandler(enabled = navigator.canGoBack) { navigator.back() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            when (val destination = navigator.current) {
                Destination.Setup -> setup()
                Destination.List -> list()
                is Destination.Song -> song(destination)
                Destination.Settings -> settings()
            }
        }
    }
}
