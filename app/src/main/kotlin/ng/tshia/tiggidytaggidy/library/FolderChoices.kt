package ng.tshia.tiggidytaggidy.library

/** The folders the app looks into, the first of them first (SPEC-library, scope rules). */
val ROOT_FOLDERS: List<String> = listOf("Music/", "Download/")

/** The folder [path] lies in, or null for a folder at the top. */
fun parentFolder(path: String): String? =
    path.removeSuffix("/").substringBeforeLast('/', "").takeIf { it.isNotEmpty() }?.plus("/")

/** [path] and every folder it lies in, the innermost first. */
fun foldersUpwards(path: String): Sequence<String> = generateSequence(path, ::parentFolder)

/**
 * What the owner decided about folders, by path (SPEC-folders 1 to 3): those left [out] and those
 * [taken] in inside them. The nearest decision holds, and without one a folder is worked on.
 */
data class FolderChoices(val out: Set<String> = emptySet(), val taken: Set<String> = emptySet()) {

    /** Whether the songs directly in [path] are left out. */
    fun leavesOut(path: String): Boolean =
        foldersUpwards(path).firstOrNull { it in out || it in taken }?.let { it in out } ?: false

    /** Whether what the owner said about [path] differs from what holds around it. */
    private fun differs(path: String): Boolean =
        (parentFolder(path)?.let(::leavesOut) ?: false) != leavesOut(path)

    /** The folders left out where the app would work otherwise, the two at the top among them. */
    val exceptionsOut: Set<String>
        get() = out.filterTo(sortedSetOf(), ::differs)

    /** The folders the app works on although one around them is left out. */
    val exceptionsTaken: Set<String>
        get() = taken.filterTo(sortedSetOf(), ::differs)
}
