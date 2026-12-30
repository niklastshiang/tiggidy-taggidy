package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.library.DeclinedNo
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.pipeline.OwnTextState
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot

/** A song's state as `SongStateBuilder` makes it from [row], with [memory] as pipeline's. */
internal fun songState(
    row: IndexedSong,
    memory: Memory = Memory.New,
    queued: Boolean = false,
    settings: SettingsSnapshot = SettingsSnapshot(),
    takenBack: Boolean = false,
    undoWrittenAt: Long? = null,
    undoCard: ng.tshia.tiggidytaggidy.shell.parts.UndoCardState? = null,
    declined: List<DeclinedNo> = emptyList(),
    ownText: OwnTextState? = null,
): SongState =
    SongStateBuilder(
            takenBack = { _, _ -> takenBack },
            undoWrittenAt = { undoWrittenAt },
            undoCard = { undoCard },
            declined = { uri -> declined.filter { it.uri == uri } },
            ownText = { ownText },
            recall = { _: Uri, _: FileStamp -> memory },
        )
        .build(
            row,
            Song(
                row.uri,
                "Music/Massive Attack/Mezzanine/",
                row.displayName,
                "audio/flac",
                331_000L,
                1L,
            ),
            queued,
            settings,
        )

/** Teardrop of `Song.dc.html`: everything but mood and BPM, 38 lines of which 37 are timed. */
internal fun teardrop(): IndexedSong =
    TestRows.complete(1)
        .copy(
            title = "Teardrop",
            artist = "Massive Attack",
            album = "Mezzanine",
            albumArtist = null,
            year = 1998u.toUShort(),
            trackNumber = 3u,
            genre = "Trip Hop",
            mood = null,
            bpm = null,
            syncedLines =
                List(38) {
                    TimedLine(if (it == 3) null else (39_200u + it.toUInt() * 5_000u), "Line $it")
                },
            file = FileFacts(Codec.FLAC, 884u, 44_100u, 16u.toUByte(), 2u.toUByte()),
            light = Light.GREEN,
        )
