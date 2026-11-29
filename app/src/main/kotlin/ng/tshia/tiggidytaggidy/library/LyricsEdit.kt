package ng.tshia.tiggidytaggidy.library

import android.os.ParcelFileDescriptor
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.writeSyncedLyrics

/**
 * The edit of [song] (whose MIME type is not consulted) that carries [lines]: the LRC text in the
 * file's lyrics field (`USLT`, `LYRICS` or `©lyr`, and a `SYLT` frame as well for an MP3), written
 * by the core through the open descriptor (the caller keeps it; `MediaLibrary` closes it). The
 * format is the core's to recognise, not the MIME type's. A `TagsException` from the core
 * propagates, so `MediaLibrary` reports `FAILED` for the song (an unsupported format included).
 */
fun syncedLyricsEdit(lines: List<TimedLine>): (ParcelFileDescriptor) -> Unit = { descriptor ->
    writeSyncedLyrics(descriptor.fd, lines)
}
