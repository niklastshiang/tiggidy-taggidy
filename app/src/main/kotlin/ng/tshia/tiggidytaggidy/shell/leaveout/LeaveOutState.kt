package ng.tshia.tiggidytaggidy.shell.leaveout

import ng.tshia.tiggidytaggidy.library.FolderChoices
import ng.tshia.tiggidytaggidy.library.LeftOutSong
import ng.tshia.tiggidytaggidy.library.ROOT_FOLDERS
import ng.tshia.tiggidytaggidy.library.foldersUpwards

/** A folder's path as the page writes it. */
internal val String.folderName: String
    get() = removeSuffix("/")

/**
 * `Music` or `Download` (SPEC-folders 8), by its [path]: whether its switch is [on], how many
 * [songs] the app works on in it (all of it when it works on none; null: they could not be
 * counted), and how many folders in it are [exceptions] from the switch.
 */
data class TopFolder(val path: String, val on: Boolean, val songs: Int?, val exceptions: Int = 0)

/**
 * A folder about which the owner decided something else than what holds around it (SPEC-folders 9),
 * by its [path]: left [out], or taken in; with its [songs], in its folders too.
 */
data class FolderException(val path: String, val out: Boolean, val songs: Int?)

/** A folder that can be chosen (SPEC-folders 10), with its [songs], in its folders too. */
data class FolderChoice(val path: String, val songs: Int)

/**
 * What the page "Folders" shows. [toLeaveOut] and [toTakeIn] are what its two sheets offer.
 * [unreadable]: the media index could not be asked for its folders just now, so nothing is counted
 * or offered. [failed]: the last tap could not be kept.
 */
data class LeaveOutState(
    val top: List<TopFolder> = emptyList(),
    val exceptions: List<FolderException> = emptyList(),
    val songs: List<LeftOutSong> = emptyList(),
    val toLeaveOut: List<FolderChoice> = emptyList(),
    val toTakeIn: List<FolderChoice> = emptyList(),
    val unreadable: Boolean = false,
    val failed: Boolean = false,
)

/** `Music` before `Download`, and a folder before those in it, and they before its neighbour. */
private val byPlace: Comparator<String> =
    compareBy(
        { path -> ROOT_FOLDERS.indexOfFirst(path::startsWith) },
        { path -> path.lowercase().replace('/', '\u0000') },
    )

/**
 * The page for the songs the media index [counts] directly in each folder and the owner's
 * [choices]. Without [counts] (null: the index could not be asked) nothing claims a number.
 */
fun leaveOutState(counts: Map<String, Int>?, choices: FolderChoices): LeaveOutState {
    val all = HashMap<String, Int>()
    val worked = HashMap<String, Int>()
    for ((path, count) in counts.orEmpty()) {
        val out = choices.leavesOut(path)
        for (folder in foldersUpwards(path)) {
            all.merge(folder, count, Int::plus)
            if (!out) worked.merge(folder, count, Int::plus)
        }
    }
    val out = choices.exceptionsOut - ROOT_FOLDERS.toSet()
    val taken = choices.exceptionsTaken
    fun number(from: Map<String, Int>, path: String) = counts?.let { from[path] ?: 0 }
    val top = ROOT_FOLDERS.map { path ->
        val on = path !in choices.out
        val exceptions = (if (on) out else taken).count { it.startsWith(path) }
        val songs = number(if (on || exceptions > 0) worked else all, path)
        TopFolder(path, on, songs, exceptions)
    }
    val exceptions =
        (out + taken).sortedWith(byPlace).map { path ->
            // What is left out has the number that would come back.
            FolderException(path, path in out, number(if (path in out) all else worked, path))
        }
    val (toTakeIn, toLeaveOut) =
        (all.keys - ROOT_FOLDERS.toSet())
            .sortedWith(byPlace)
            .filter { it !in out }
            .partition(choices::leavesOut)
    fun offered(paths: List<String>) = paths.map { FolderChoice(it, all.getValue(it)) }
    return LeaveOutState(
        top,
        exceptions,
        toLeaveOut = offered(toLeaveOut),
        toTakeIn = offered(toTakeIn),
        unreadable = counts == null,
    )
}

/**
 * One row of a sheet: whether it is [picked], whether an arrow shows the folders in it, and whether
 * it is picked together with [folders in it][withAll], which the list no longer shows.
 */
data class PickRow(
    val folder: FolderChoice,
    val picked: Boolean,
    val opens: Boolean,
    val open: Boolean,
    val withAll: Boolean,
)

/**
 * The rows of a sheet that offers [folders] (SPEC-folders 10): a folder in one that is offered too
 * is there when that one is [open], and not when it is [picked], which takes everything in it.
 */
fun pickRows(folders: List<FolderChoice>, open: Set<String>, picked: Set<String>): List<PickRow> {
    val offered = folders.map { it.path }.toSet()
    val around = folders.associate { (path) ->
        path to foldersUpwards(path).drop(1).filter { it in offered }.toList()
    }
    val holding = around.values.flatten().toSet()
    return folders
        .filter { (path) -> around.getValue(path).all { it in open && it !in picked } }
        .map { folder ->
            val holds = folder.path in holding
            val isPicked = folder.path in picked
            val opens = holds && !isPicked
            PickRow(folder, isPicked, opens, opens && folder.path in open, holds && isPicked)
        }
}

/** [picked] after a tap on [path]: a folder that is ticked takes the ticks in it away. */
fun pick(path: String, picked: Set<String>): Set<String> =
    if (path in picked) picked - path
    else picked.filterTo(mutableSetOf(path)) { !it.startsWith(path) }
