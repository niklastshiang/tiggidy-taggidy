package ng.tshia.tiggidytaggidy.cover

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.albumKey
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong

/**
 * The album's other songs in the index (SPEC-cover rule 4, decision 2): the same album and album
 * artist (else artist), compared as `identify` compares titles; when both songs were recognised,
 * the same release group as well (a deluxe edition of the same name is another album). [identityOf]
 * gives what `identify` remembers for a song's file.
 */
class AlbumSongs(
    private val index: () -> List<IndexedSong>,
    private val identityOf: (Uri, FileStamp) -> Identity?,
) {
    /** The other songs of [song]'s album; [identity] is what `identify` found for [song]. */
    fun of(song: IndexedSong, identity: Identity?): List<Uri> {
        val key = albumKey(song.album, song.albumArtist, song.artist) ?: return emptyList()
        val group = identity?.release?.groupId
        return index()
            .filter { other ->
                other.uri != song.uri &&
                    albumKey(other.album, other.albumArtist, other.artist) == key &&
                    (group == null ||
                        identityOf(other.uri, other.stamp)?.release?.groupId.let {
                            it == null || it == group
                        })
            }
            .map { it.uri }
    }
}
