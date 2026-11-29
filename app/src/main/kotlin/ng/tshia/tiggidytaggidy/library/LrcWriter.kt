package ng.tshia.tiggidytaggidy.library

import android.provider.MediaStore

/**
 * Where a song's `.lrc` goes: the song's [relativePath], a [displayName] with the song's base name,
 * whether it belongs to the downloads collection, and the [volume] of the song.
 */
data class LrcPlacement(
    val relativePath: String,
    val displayName: String,
    val inDownloads: Boolean,
    val volume: String = MediaStore.VOLUME_EXTERNAL_PRIMARY,
)

private const val DOWNLOADS_PREFIX = "Download/"
private const val LRC_EXTENSION = ".lrc"

/**
 * The `.lrc` placement next to [song]: same folder, the display name without its last extension
 * (appended to when there is none), and the song's volume when its URI is a media store URI.
 */
fun lrcPlacement(song: Song): LrcPlacement =
    LrcPlacement(
        relativePath = song.relativePath,
        displayName = song.displayName.substringBeforeLast('.') + LRC_EXTENSION,
        inDownloads = song.relativePath.startsWith(DOWNLOADS_PREFIX),
        volume =
            if (song.uri.authority == MediaStore.AUTHORITY) MediaStore.getVolumeName(song.uri)
            else MediaStore.VOLUME_EXTERNAL_PRIMARY,
    )
