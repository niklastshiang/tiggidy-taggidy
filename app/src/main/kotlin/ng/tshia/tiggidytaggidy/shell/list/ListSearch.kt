package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The list's search: open or closed, and what is typed (SPEC-long-list 5). The list's controller
 * holds it, so it outlives the screen but not the process, and nothing writes it anywhere; a saved
 * state of the screen would.
 */
class ListSearch {
    /** The open field's text; null while the search is closed. */
    var input: TextFieldState? by mutableStateOf(null)
        private set

    /** What is typed, null while the search is closed. */
    val typed: String?
        get() = input?.text?.toString()

    /** Opens the search, empty. */
    fun open() {
        input = TextFieldState()
    }

    /** Closes the search and forgets what was typed. */
    fun close() {
        input = null
    }
}
