package ng.tshia.tiggidytaggidy.shell

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.net.toUri
import ng.tshia.tiggidytaggidy.shell.settings.SettingsPlace

/** The places the app has (SPEC-app-shell, *Screens*). */
sealed interface Destination {
    /** The first setup. */
    data object Setup : Destination

    /** The list of songs. */
    data object List : Destination

    /** One song, by the URI of its file. */
    data class Song(val uri: Uri) : Destination

    /** Which song the file at the URI is, for the owner to say (SPEC-assign). */
    data class Assign(val uri: Uri) : Destination

    /** The page to paste a text for the song at the URI (SPEC-own-lyrics). */
    data class OwnText(val uri: Uri) : Destination

    /** The settings: the page of tiles. */
    data object Settings : Destination

    /** One page of the settings, opened from its tile (SPEC-settings-tiles 3). */
    data class SettingsPage(val place: SettingsPlace) : Destination

    /** What the app changed, and when (SPEC-settings-tiles 15). */
    data object Log : Destination

    /** The songs that are there twice (SPEC-duplicates 13). */
    data object Duplicates : Destination

    /** Which file of a song stays: the group the file at [uri] is in (SPEC-duplicates 14). */
    data class WhichStays(val uri: Uri) : Destination

    /** The pages of the Wrap-Up (SPEC-wrap-up). */
    data object WrapUp : Destination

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

    /**
     * Shows [destination], one of the places of the bar: on top of the first entry, in place of
     * whatever was above it, so that changing places never piles screens up and back always leads
     * to the list. The first entry itself is shown by leaving the rest.
     */
    fun showPlace(destination: Destination) {
        if (current == destination) return
        while (canGoBack) stack.removeAt(stack.lastIndex)
        if (current != destination) stack.add(destination)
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
        private const val SETTINGS_PAGE = "settings:"
        private const val LOG = "log"
        private const val SONG = "song:"
        private const val ASSIGN = "assign:"
        private const val OWN_TEXT = "own-text:"
        private const val CLEAN_UP = "clean-up"
        private const val DUPLICATES = "duplicates"
        private const val WHICH_STAYS = "which-stays:"
        private const val WRAP_UP = "wrap-up"
        private const val LICENCES = "licences"
        private const val LICENCE = "licence:"

        private fun encode(destination: Destination): String =
            when (destination) {
                Destination.Setup -> SETUP
                Destination.List -> LIST
                Destination.Settings -> SETTINGS
                is Destination.SettingsPage -> SETTINGS_PAGE + destination.place.name
                Destination.Log -> LOG
                is Destination.Song -> SONG + destination.uri
                is Destination.Assign -> ASSIGN + destination.uri
                is Destination.OwnText -> OWN_TEXT + destination.uri
                Destination.WrapUp -> WRAP_UP
                Destination.CleanUp -> CLEAN_UP
                Destination.Duplicates -> DUPLICATES
                is Destination.WhichStays -> WHICH_STAYS + destination.uri
                Destination.Licences -> LICENCES
                is Destination.Licence -> LICENCE + destination.id
            }

        private fun decode(text: String): Destination =
            when {
                text == SETUP -> Destination.Setup
                text == SETTINGS -> Destination.Settings
                text.startsWith(SETTINGS_PAGE) -> settingsPage(text.removePrefix(SETTINGS_PAGE))
                text == LOG -> Destination.Log
                text.startsWith(SONG) -> Destination.Song(text.removePrefix(SONG).toUri())
                text.startsWith(ASSIGN) -> Destination.Assign(text.removePrefix(ASSIGN).toUri())
                text.startsWith(OWN_TEXT) ->
                    Destination.OwnText(text.removePrefix(OWN_TEXT).toUri())
                text == WRAP_UP -> Destination.WrapUp
                text == CLEAN_UP -> Destination.CleanUp
                text == DUPLICATES -> Destination.Duplicates
                text.startsWith(WHICH_STAYS) ->
                    Destination.WhichStays(text.removePrefix(WHICH_STAYS).toUri())
                text == LICENCES -> Destination.Licences
                text.startsWith(LICENCE) -> Destination.Licence(text.removePrefix(LICENCE))
                else -> Destination.List
            }

        /** The page named [name]; the tiles for one that this version does not have. */
        private fun settingsPage(name: String): Destination =
            SettingsPlace.entries
                .firstOrNull { it.name == name }
                ?.let { Destination.SettingsPage(it) } ?: Destination.Settings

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
