package ng.tshia.tiggidytaggidy.shell.leaveout

import ng.tshia.tiggidytaggidy.library.LeftOutSong

/**
 * One folder of the page "Leave out" (SPEC-leave-out 9): its [path] with the slash at its end, the
 * [songs] in it and in its folders (null: they could not be counted), and whether the owner left it
 * out ([out]) or one it lies in ([within], that one's path). [opens]: it has folders with songs to
 * show or hide, and [open] says whether they are shown.
 */
data class FolderRow(
    val path: String,
    val songs: Int?,
    val out: Boolean = false,
    val within: String? = null,
    val opens: Boolean = false,
    val open: Boolean = false,
) {
    /** The path as the page writes it. */
    val name: String
        get() = path.removeSuffix("/")
}

/**
 * What the page "Leave out" shows. [unreadable]: the media index could not be asked for its folders
 * just now, so only the two at the top and the left-out ones are listed. [failed]: the last tap
 * could not be kept.
 */
data class LeaveOutState(
    val folders: List<FolderRow> = emptyList(),
    val songs: List<LeftOutSong> = emptyList(),
    val unreadable: Boolean = false,
    val failed: Boolean = false,
)

/** The folders the app looks into, the first of them first (SPEC-library, scope rules). */
private val ROOTS = listOf("Music/", "Download/")

/** The folder [path] lies in, or null for a folder at the top. */
private fun parentOf(path: String): String? =
    path.removeSuffix("/").substringBeforeLast('/', "").takeIf { it.isNotEmpty() }?.plus("/")

/** [path] and every folder it lies in, the innermost first. */
private fun upwards(path: String): Sequence<String> = generateSequence(path, ::parentOf)

/**
 * The rows for the songs the media index [counts] per folder and the folders the owner left [out]:
 * the two at the top, the folders directly in them, those below a folder that is [open], and every
 * left-out folder, wherever it lies and whether it still has songs or not. Without [counts] (null:
 * the index could not be asked) no row claims a number.
 */
fun folderRows(counts: Map<String, Int>?, out: Set<String>, open: Set<String>): List<FolderRow> {
    val songs = HashMap<String, Int>()
    for ((path, count) in counts.orEmpty()) upwards(path).forEach {
        songs.merge(it, count, Int::plus)
    }
    val all = (ROOTS + songs.keys + out.flatMap { upwards(it) }).toSet()
    val parents = all.mapNotNull(::parentOf).toSet()
    fun shown(path: String): Boolean {
        val parent = parentOf(path) ?: return true
        return path in out || parent in ROOTS || (parent in open && shown(parent))
    }
    return all.filter(::shown)
        .sortedWith(
            compareBy(
                { path -> ROOTS.indexOfFirst(path::startsWith) },
                // A folder comes before those in it, and they before its next neighbour.
                { path -> path.lowercase().replace('/', '\u0000') },
            ),
        )
        .map { path ->
            // What lies directly in the two at the top is always shown.
            val opens = path in parents && path !in ROOTS
            FolderRow(
                path = path,
                songs = counts?.let { songs[path] ?: 0 },
                out = path in out,
                within = upwards(path).drop(1).firstOrNull { it in out },
                opens = opens,
                open = opens && path in open,
            )
        }
}
