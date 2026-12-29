package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri

/**
 * What the owner has seen of the new songs (SPEC-new-songs-badge 1, 2). [watching]: the songs are
 * in front of him. [visit]: the new songs he sees for the first time while they are. [seen]: songs
 * he has seen that the last build may still call unseen, because it read before they were marked.
 */
internal data class NewSongsLook(
    val watching: Boolean = false,
    val visit: Set<Uri> = emptySet(),
    val seen: Set<Uri> = emptySet(),
) {
    /** The songs the number counts, when the last build found [unseen] ones. */
    fun counted(unseen: Set<Uri>): Set<Uri> = (unseen - seen) + visit
}
