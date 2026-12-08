package ng.tshia.tiggidytaggidy.shell

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.net.toUri

/** The places the app has (SPEC-app-shell, *Screens*). */
sealed interface Destination {
    /** The first setup. */
    data object Setup : Destination

    /** The list of songs. */
    data object List : Destination

    /** One song, by the URI of its file. */
    data class Song(val uri: Uri) : Destination

    /** The settings. */
    data object Settings : Destination

    /** The clean-up of every song's lyrics (SPEC-lyrics-cleanup 12). */
    data object CleanUp : Destination

    /** The licences of the app and everything in it. */
    data object Licences : Destination

    /** One licence, by its id (`LicenceSource`). */
    data class Licence(val id: String) : Destination
}

/** The destination the app starts at: the setup until it is finished, then the list. */
fun startDestination(setupFinished: Boolean): Destination =
    if (setupFinished) Destination.List else Destination.Setup

/**
 * The back stack: a small state holder, no navigation library. [current] is the last entry; the
 * first entry is never popped ([back] says false there, so the system leaves the app).
 */
class Navigator(start: List<Destination>) {
    private val stack = mutableStateListOf<Destination>().apply { addAll(start) }

    init {
        require(stack.isNotEmpty()) { "The back stack needs a first destination" }
    }

    /** The destination on screen. */
    val current: Destination
        get() = stack.last()

    /** The destination [back] leads to, or null on the first one. */
    val previous: Destination?
        get() = stack.getOrNull(stack.lastIndex - 1)

    /** True when [back] has an entry to go back to. */
    val canGoBack: Boolean
        get() = stack.size > 1

    /** Opens [destination] on top of the current one. */
    fun open(destination: Destination) {
        stack.add(destination)
    }

    /** Goes back one entry; false when there is none. */
    fun back(): Boolean {
        if (!canGoBack) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    /** Throws the whole stack away and starts again at [destination] (setup done: the list). */
    fun reset(destination: Destination) {
        stack.clear()
        stack.add(destination)
    }

    /** The entries, bottom first. */
    val entries: List<Destination>
        get() = stack.toList()

    companion object {
        private const val SETUP = "setup"
        private const val LIST = "list"
        private const val SETTINGS = "settings"
        private const val SONG = "song:"
        private const val CLEAN_UP = "clean-up"
        private const val LICENCES = "licences"
        private const val LICENCE = "licence:"

        private fun encode(destination: Destination): String =
            when (destination) {
                Destination.Setup -> SETUP
                Destination.List -> LIST
                Destination.Settings -> SETTINGS
                is Destination.Song -> SONG + destination.uri
                Destination.CleanUp -> CLEAN_UP
                Destination.Licences -> LICENCES
                is Destination.Licence -> LICENCE + destination.id
            }

        private fun decode(text: String): Destination =
            when {
                text == SETUP -> Destination.Setup
                text == SETTINGS -> Destination.Settings
                text.startsWith(SONG) -> Destination.Song(text.removePrefix(SONG).toUri())
                text == CLEAN_UP -> Destination.CleanUp
                text == LICENCES -> Destination.Licences
                text.startsWith(LICENCE) -> Destination.Licence(text.removePrefix(LICENCE))
                else -> Destination.List
            }

        /** Saves the back stack as a list of strings, so it survives a recreated activity. */
        val Saver: Saver<Navigator, Any> =
            listSaver(
                save = { navigator -> navigator.entries.map(::encode) },
                restore = { saved -> Navigator(saved.map(::decode)) },
            )
    }
}

/** A [Navigator] that starts at [start] and keeps its back stack across recreation. */
@Composable
fun rememberNavigator(start: Destination): Navigator =
    rememberSaveable(saver = Navigator.Saver) { Navigator(listOf(start)) }
