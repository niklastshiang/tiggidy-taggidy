package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.qualityVerdict
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.barView
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.lyricsLine
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot

/**
 * Builds a song's state from its index row alone (no second read of the tags, SPEC-app-shell, *The
 * index*), `pipeline`'s memory ([recall]) and the settings. The queue's [Song] gives the path and
 * the MIME type, which the index does not keep.
 */
class SongStateBuilder(
    /** Whether the memory of a song is that of a write the owner took back. */
    private val takenBack: (Uri, FileStamp) -> Boolean = { _, _ -> false },
    /** When the newest write of a song that can be taken back was made, or null. */
    private val undoWrittenAt: (Uri) -> Long? = { null },
    private val recall: (Uri, FileStamp) -> Memory,
) {

    /**
     * The state of [row]; [queued] says the song waits in `library`'s queue, [song] is its queue
     * entry.
     */
    fun build(
        row: IndexedSong,
        song: Song,
        queued: Boolean,
        settings: SettingsSnapshot,
    ): SongState {
        val view = barView(row, settings.barItems, settings.coverQuality)
        val lyricsOpen =
            settings.lyricsWanted && view.stateOf(BarItem.SYNCED_LYRICS) != MarkState.MET
        val line =
            if (lyricsOpen) {
                lyricsLine(
                    recall(row.uri, row.stamp),
                    queued && (row.origin == Origin.NEW || settings.workOnExisting),
                    takenBack(row.uri, row.stamp),
                )
            } else {
                null
            }
        val file = row.file
        return SongState(
            uri = row.uri,
            heading = row.title?.takeIf { it.isNotBlank() } ?: row.displayName,
            hasCover = row.cover != null,
            coverSize =
                row.cover?.let { c ->
                    c.width?.let { w -> c.height?.let { h -> CoverSize(w.toInt(), h.toInt()) } }
                },
            thumbnail = row.thumbnail,
            tags =
                SongTagsView(
                    title = row.title,
                    artist = row.artist,
                    album = row.album,
                    albumArtist = row.albumArtist,
                    year = row.year?.toInt(),
                    trackNumber = row.trackNumber?.toInt(),
                    genre = row.genre,
                    mood = row.mood,
                    bpm = row.bpm?.toInt(),
                ),
            lyrics = LyricsView(row.lyrics, row.syncedLines, row.plainText, line),
            marks = view.marks,
            gaps = view.gaps,
            meetsBar = view.meets,
            quality =
                QualityView(
                    light = row.light,
                    line = qualityLine(row),
                    reasons = qualityVerdict(file).reasons,
                    details =
                        FileDetails(
                            format = song.mimeType,
                            codec = file.codec,
                            bitrateKbps = file.audioBitrateKbps?.toInt(),
                            sampleRateHz = file.sampleRateHz?.toInt(),
                            bitDepth = file.bitDepth?.toInt(),
                            channels = file.channels?.toInt(),
                            durationMs = row.durationMs.toLong(),
                            sizeBytes = row.stamp.size,
                            path = song.relativePath + song.displayName,
                        ),
                    deepCheck = qualityVerdict(file).deepCheck,
                ),
            canRetry =
                line is LyricsLine.NothingFound ||
                    line is LyricsLine.Failed ||
                    line is LyricsLine.TakenBack,
            undoWrittenAt = undoWrittenAt(row.uri),
        )
    }

    private fun qualityLine(row: IndexedSong): QualityLine {
        val file = row.file
        val lossless = file.codec == Codec.FLAC || file.codec == Codec.ALAC
        return QualityLine(
            codec = file.codec,
            bitDepth = if (lossless) file.bitDepth?.toInt() else null,
            sampleRateHz = if (lossless) file.sampleRateHz?.toInt() else null,
            bitrateKbps = if (lossless) null else file.audioBitrateKbps?.toInt(),
        )
    }
}
