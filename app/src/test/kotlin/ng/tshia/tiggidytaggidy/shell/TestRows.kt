package ng.tshia.tiggidytaggidy.shell

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus

/** Test rows of the index. */
object TestRows {
    fun uri(id: Int): Uri = Uri.parse("content://media/external/audio/media/$id")

    val stamp = FileStamp(1_000, 1_700_000_000, 42)

    /** A song that meets every item of the bar. */
    fun complete(
        id: Int,
        dateAdded: Long = 1_700_000_000L,
        origin: Origin = Origin.NEW,
    ) =
        IndexedSong(
            uri = uri(id),
            stamp = stamp,
            displayName = "file$id.flac",
            title = "Title $id",
            artist = "Artist $id",
            album = "Album",
            albumArtist = "Album Artist",
            year = 1999u.toUShort(),
            trackNumber = 7u,
            genre = "Shoegaze",
            mood = "Calm",
            bpm = 120u,
            durationMs = 215_000uL,
            cover = CoverInfo(1200u, 1200u, "image/jpeg"),
            lyrics = LyricsStatus.SYNCED,
            syncedLines = listOf(TimedLine(1000u, "one"), TimedLine(4000u, "two")),
            plainText = null,
            explicit = false,
            file = FileFacts(Codec.FLAC, 900u, 44_100u, 16u.toUByte(), 2u.toUByte()),
            light = Light.GREEN,
            dateAdded = dateAdded,
            origin = origin,
            thumbnail = "thumb$id.webp",
            discNumber = 1u,
            trackGain = -650,
        )

    /** A song with no tags and no lyrics, a 128 kbps MP3. */
    fun bare(id: Int, dateAdded: Long = 1_700_000_000L, origin: Origin = Origin.NEW) =
        complete(id, dateAdded, origin)
            .copy(
                title = null,
                artist = null,
                album = null,
                albumArtist = null,
                year = null,
                trackNumber = null,
                genre = null,
                mood = null,
                bpm = null,
                discNumber = null,
                trackGain = null,
                cover = null,
                lyrics = LyricsStatus.NONE,
                syncedLines = null,
                file = FileFacts(Codec.MP3, 128u, 44_100u, null, 2u.toUByte()),
                light = Light.RED,
                thumbnail = null,
            )
}
