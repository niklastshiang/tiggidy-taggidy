package ng.tshia.tiggidytaggidy.shell.wrapup

import android.net.Uri
import ng.tshia.tiggidytaggidy.shell.Destination
import ng.tshia.tiggidytaggidy.shell.Navigator

/**
 * The tap on the notification of the Wrap-Up: its pages over the songs, from wherever the app is (a
 * song's view is left through [leaveSong], as when the owner goes back). Before the setup is
 * finished nothing changes and the answer is false.
 */
fun showWrapUp(
    setupFinished: Boolean,
    navigator: Navigator,
    leaveSong: (Uri) -> Unit,
): Boolean {
    if (!setupFinished) return false
    if (navigator.current == Destination.WrapUp) return true
    navigator.entries.filterIsInstance<Destination.Song>().forEach { leaveSong(it.uri) }
    navigator.reset(Destination.List)
    navigator.open(Destination.WrapUp)
    return true
}
