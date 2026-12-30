package ng.tshia.tiggidytaggidy.backup

import ng.tshia.tiggidytaggidy.library.SuggestionItem

/** One no of the owner in a backup: [value] (null: whatever is suggested) while the file [said]. */
data class BackupNo(val item: SuggestionItem, val value: String?, val said: String)

/**
 * What the owner decided about one song, and how to find its file on another phone (SPEC-backup 3
 * and 9): its [folder], [name], [size] and length. [title] and [artist] are there for a song that
 * is [leftOut] by itself; [identity] is the core's JSON, [tempo] the owner's. [pairs] are the
 * numbers of the pairs it is in that the owner keeps both of: the other song has the same number.
 */
data class BackupSong(
    val folder: String,
    val name: String,
    val size: Long,
    val durationMs: Long,
    val title: String? = null,
    val artist: String? = null,
    val leftOut: Boolean = false,
    val identity: String? = null,
    val ownCover: Boolean = false,
    val tempo: UInt? = null,
    val noes: List<BackupNo> = emptyList(),
    val pairs: List<Int> = emptyList(),
)

/**
 * What a backup holds (SPEC-backup 1): the [settings] by name, the [folders] left out, the [songs]
 * with a decision, whether AcoustID was [connected], and the owner's [key] only when he wanted it.
 * [foldersIn] are the folders taken in inside a left-out one (SPEC-folders 12).
 */
data class BackupContent(
    val settings: Map<String, String> = emptyMap(),
    val folders: List<String> = emptyList(),
    val songs: List<BackupSong> = emptyList(),
    val connected: Boolean = false,
    val key: String? = null,
    val foldersIn: List<String> = emptyList(),
) {
    // The key is never logged, not even by accident.
    override fun toString() =
        "BackupContent(${settings.size} settings, ${folders.size} folders, ${songs.size} songs)"
}

/** What a backup says of itself: the release that wrote it, and when (milliseconds). */
data class BackupHead(val version: String, val created: Long)
