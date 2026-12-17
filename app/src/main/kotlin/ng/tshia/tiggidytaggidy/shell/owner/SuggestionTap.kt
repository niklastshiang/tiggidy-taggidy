package ng.tshia.tiggidytaggidy.shell.owner

import android.net.Uri
import ng.tshia.tiggidytaggidy.shell.Destination
import ng.tshia.tiggidytaggidy.shell.Navigator

/**
 * The tap on the notification about suggestions (SPEC-app-shell, "The notification"): the list with
 * the filter "With suggestions" on, from wherever the app is. The other screens are left (a song's
 * view through [leaveSong], as when the owner goes back), the list is the only one, and
 * [lookThrough] turns the filter on; when nothing waits any more the list closes the filter by
 * itself, so the plain list shows. Before the setup is finished there is no list to show: nothing
 * changes and the answer is false.
 */
fun showSuggestionsList(
    setupFinished: Boolean,
    navigator: Navigator,
    leaveSong: (Uri) -> Unit,
    lookThrough: () -> Unit,
): Boolean {
    if (!setupFinished) return false
    navigator.entries.filterIsInstance<Destination.Song>().forEach { leaveSong(it.uri) }
    navigator.reset(Destination.List)
    lookThrough()
    return true
}
