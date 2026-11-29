package ng.tshia.tiggidytaggidy.library

import android.os.ParcelFileDescriptor
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.writeSyncedLyrics

private const val MP3_MIME_TYPE = "audio/mpeg"

/**
 * The edit of [song] that carries [lines]: for an MP3 the `SYLT` frame, written through the open
 * descriptor (the caller keeps it; `MediaLibrary` closes it). Any other format is left alone; its
 * `.lrc` alone carries the lyrics. A `TagsException` from the core propagates, so `MediaLibrary`
 * reports `FAILED` for the song.
 */
fun syncedLyricsEdit(song: Song, lines: List<TimedLine>): (ParcelFileDescriptor) -> Unit =
    if (song.mimeType.equals(MP3_MIME_TYPE, ignoreCase = true)) {
        { descriptor -> writeSyncedLyrics(descriptor.fd, lines) }
    } else {
        {}
    }
