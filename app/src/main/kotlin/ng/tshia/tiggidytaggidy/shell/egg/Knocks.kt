package ng.tshia.tiggidytaggidy.shell.egg

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** The taps on "Work on songs now" that wake the Easter egg (SPEC-lively-look 12). */
internal const val KNOCKS = 5

/** After this pause the taps are forgotten and the dialog closes. */
internal const val KNOCK_PAUSE_MS = 900L

/**
 * Counts the taps on the button "Work on songs now" while its dialog is open over it. Only [again]
 * counts on, and it never starts a run: that is what the dialog's button is for.
 */
@Stable
internal class Knocks {
    /** 0 while the dialog is closed, 1 since the tap that opened it. */
    var count by mutableIntStateOf(0)
        private set

    /** The tap that opens the dialog. */
    fun first() {
        count = 1
    }

    /** One more tap on the same spot; true when it is the last one it takes. */
    fun again(): Boolean {
        count++
        return count >= KNOCKS
    }

    fun forget() {
        count = 0
    }
}
