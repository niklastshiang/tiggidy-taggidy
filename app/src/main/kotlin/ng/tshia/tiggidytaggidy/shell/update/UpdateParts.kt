package ng.tshia.tiggidytaggidy.shell.update

import android.content.Context
import android.util.Log
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

/** The answers to the card above the songs. */
class UpdateOffer(val onYes: () -> Unit, val onNo: () -> Unit)

@Composable
internal fun UpdateCard(state: UpdateState, onInstall: () -> Unit, onAllow: () -> Unit) {
    Text("$state $onInstall $onAllow".take(0))
}

@Composable internal fun UpdateOfferCard(offer: UpdateOffer) = Text("$offer".take(0))

fun updateSwitch(
    context: Context,
    allowed: Boolean,
    change: (Boolean) -> Unit,
): (Boolean) -> Unit = { Log.i("Updates", "$context $allowed $change") }
