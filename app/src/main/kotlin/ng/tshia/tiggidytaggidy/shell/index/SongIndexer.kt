package ng.tshia.tiggidytaggidy.shell.index

import android.net.Uri
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.Verdict
import ng.tshia.tiggidytaggidy.core.qualityVerdict
import ng.tshia.tiggidytaggidy.core.readCover as coreReadCover
import ng.tshia.tiggidytaggidy.core.readSongDetails as coreReadSongDetails
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.RowListener
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult

/**
 * The version of what reading a song gives. Every row of the index keeps the version it was read
 * with, and a row of another version counts as not current. Raise it whenever a change in the core
 * or in [SongIndexer] changes what reading the same file gives; the next scan or job run then reads
 * every song once more. Rows written before the version existed count as version 1.
 */
// 4 (2026-12-18): the year of an MP3 with an ID3v1 tag is the ID3v2 one (SPEC-tags).
// 5 (2026-12-18): a year of 0 is no year (SPEC-suggestions, identify-20).
// 6 (2026-12-28): the disc number and the track gain (SPEC-more-tags).
const val INDEX_READ_VERSION = 6

/** What [SongIndexer.update] did for one song. */
enum class IndexResult {
    /** The song was read and its row written. */
    INDEXED,

    /** The row already is for the file's current stamp; nothing was read. */
    CURRENT,

    /** The song is left out, or the file is gone; its row and thumbnail were removed. */
    GONE,

    /** The file could not be opened or read; the row, if any, was left as it is. */
    SKIPPED,
}

/**
 * Writes the index (SPEC-app-shell, *The index*): reads a song once through the library, keeps what
 * `tags` and `quality` say with its stamp, `DATE_ADDED` and origin, and cuts the thumbnail. All
 * file work runs on [io]; one song at a time, so a scan and a job run do not read the same song
 * twice at once. Tags, cover and verdict come in as functions, the Rust core by default.
 */
class SongIndexer(
    private val library: Library,
    private val index: SongIndex,
    private val thumbnails: Thumbnails,
    private val stampOf: (Uri) -> FileStamp?,
    private val dateAddedOf: (Uri) -> Long?,
    private val originOf: (Song) -> Origin?,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val readDetails: (Int) -> SongDetails = ::coreReadSongDetails,
    private val readCover: (Int) -> ByteArray? = ::coreReadCover,
    private val verdictOf: (FileFacts) -> Verdict = { facts ->
        qualityVerdict(facts, DeepCheck.NotChecked)
    },
    /**
     * A song left the index: what the app keeps for it elsewhere goes too (SPEC-cover 13, quality
     * 5). The second argument says whether the file is really gone from the media index (no stamp
     * any more); false when it only left the scope, where the owner's noes and the suggestions must
     * stay (SPEC-suggestions 9, 13).
     */
    private val onGone: (Uri, Boolean) -> Unit = { _, _ -> },
    /** Whether the owner left the song out: it is not read again, whoever asks for it. */
    private val leftOut: (Song) -> Boolean = { false },
) {
    private val lock = Mutex()

    /**
     * Reads [song] when its row is missing, for another stamp or of an older read version; a gone
     * song's row is removed.
     */
    suspend fun update(song: Song): IndexResult = lock.withLock {
        withContext(io) {
            try {
                updateLocked(song)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.i(TAG, "not indexed, ${song.displayName}: $e")
                IndexResult.SKIPPED
            }
        }
    }

    /** Removes the row of [uri] and its thumbnail (the song is gone). */
    suspend fun remove(uri: Uri) {
        lock.withLock { withContext(io) { removeLocked(uri) } }
    }

    /**
     * Brings the index in line with [songs]: every song [update]d, [onEach] told after each with
     * the number done, and every row of a song not in [songs] removed. Songs whose row is current
     * are not read again, so an interrupted run resumes.
     */
    suspend fun sync(songs: List<Song>, onEach: (done: Int) -> Unit = {}) {
        songs.forEachIndexed { i, song ->
            update(song)
            onEach(i + 1)
        }
        val known = songs.map { it.uri }.toSet()
        withContext(io) { index.all().filter { it.uri !in known } }.forEach { remove(it.uri) }
    }

    private fun updateLocked(song: Song): IndexResult {
        val stamp = stampOf(song.uri).takeUnless { leftOut(song) }
        if (stamp == null) {
            removeLocked(song.uri)
            return IndexResult.GONE
        }
        if (index.isCurrent(song.uri, stamp)) return IndexResult.CURRENT
        val read = read(song) ?: return IndexResult.SKIPPED
        val old = index.get(song.uri)
        val thumbnail =
            read.cover?.let {
                thumbnailName(song.uri, read.stamp).takeIf { name -> thumbnails.create(it, name) }
            }
        val lyrics = read.details.tags.lyrics
        index.put(
            IndexedSong(
                uri = song.uri,
                stamp = read.stamp,
                displayName = song.displayName,
                title = read.details.tags.title,
                artist = read.details.tags.artist,
                album = read.details.tags.album,
                albumArtist = read.details.albumArtist,
                year = read.details.year,
                trackNumber = read.details.trackNumber,
                genre = read.details.genre,
                mood = read.details.mood,
                bpm = read.details.bpm,
                durationMs = read.details.tags.durationMs,
                cover = read.details.cover,
                lyrics =
                    when {
                        lyrics.synced != null -> LyricsStatus.SYNCED
                        lyrics.instrumental -> LyricsStatus.INSTRUMENTAL
                        lyrics.plain != null -> LyricsStatus.PLAIN
                        else -> LyricsStatus.NONE
                    },
                syncedLines = lyrics.synced,
                plainText = lyrics.plain,
                explicit = read.details.explicit,
                file = read.details.file,
                light = verdictOf(read.details.file).light,
                dateAdded = dateAddedOf(song.uri) ?: old?.dateAdded ?: 0L,
                origin = originOf(song) ?: old?.origin ?: Origin.NEW,
                thumbnail = thumbnail,
                discNumber = read.details.discNumber,
                trackGain = read.details.trackGain,
            ),
        )
        old?.thumbnail?.takeIf { it != thumbnail }?.let(thumbnails::delete)
        return IndexResult.INDEXED
    }

    /** What one reading of a song gave: its details, stamp and cover bytes (when it has one). */
    private class Read(val details: SongDetails, val stamp: FileStamp, val cover: ByteArray?)

    /** Opens and reads [song]; null, logged, when that fails. */
    private fun read(song: Song): Read? {
        val opened: OpenedSong =
            try {
                library.openForReading(song)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.i(TAG, "cannot open ${song.displayName}: $e")
                return null
            }
        return opened.use {
            val details = readDetails(it.descriptor.fd)
            val cover =
                if (details.cover == null) {
                    null
                } else {
                    try {
                        readCover(it.descriptor.fd)
                    } catch (e: TagsException) {
                        Log.i(TAG, "cannot read the cover of ${song.displayName}: $e")
                        null
                    }
                }
            Read(details, it.stamp, cover)
        }
    }

    private fun removeLocked(uri: Uri) {
        index.get(uri)?.thumbnail?.let(thumbnails::delete)
        index.delete(uri)
        onGone(uri, stampOf(uri) == null)
    }

    private companion object {
        const val TAG = "TiggidyIndex"
    }
}

/** The index as `library`'s row listener: new or changed rows are read, gone ones removed. */
class IndexRowListener(private val indexer: SongIndexer) : RowListener {
    override suspend fun rowsChanged(changed: List<Song>, gone: List<Uri>) {
        changed.forEach { indexer.update(it) }
        gone.forEach { indexer.remove(it) }
    }
}

/**
 * The hook after `pipeline` wrote a song: a [Library] that reads a song into the index again after
 * [write] reported it written or put its copy back (the stamp changed, and the memories are looked
 * up by the index's). Used for the job's `pipeline` and the alignment service's loop alike. A
 * failing index never fails the write.
 */
class IndexingLibrary(private val inner: Library, private val indexer: SongIndexer) : Library {
    override fun openForReading(song: Song): OpenedSong = inner.openForReading(song)

    override suspend fun write(batch: List<SongResult>): WriteOutcome {
        val outcome = inner.write(batch)
        for (result in batch) {
            val uri = result.song.uri
            if (outcome.results[uri] == WriteResult.WRITTEN || uri in outcome.after) {
                try {
                    indexer.update(result.song)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("TiggidyIndex", "index after write failed: $e")
                }
            }
        }
        return outcome
    }
}

/** How far a scan is: [done] of [total] songs ("Reading songs: 312 of 724"). */
data class ScanProgress(val done: Int, val total: Int)

/** How a scan ended. */
enum class ScanResult {
    /** Every song is in the index. */
    DONE,

    /** A permission is missing; nothing was read. */
    PERMISSION_MISSING,
}

/**
 * The first scan, and the refresh when the app comes to the front (SPEC-app-shell, *The index*):
 * [refresh] is `LibraryRun.refresh()` of a run without a row listener (same lock as the job, so
 * they do not overlap; null when a permission is missing), [songs] every song the queue holds.
 * Songs whose row is current are not read again, so an interrupted scan resumes where it was.
 */
class IndexScan(
    private val refresh: suspend () -> List<Song>?,
    private val songs: () -> List<Song>,
    private val indexer: SongIndexer,
) {
    private val state = MutableStateFlow<ScanProgress?>(null)

    /** The progress while [run] works; null otherwise. */
    val progress: StateFlow<ScanProgress?> = state

    /** Runs the scan; returns when the index holds every song. */
    suspend fun run(): ScanResult {
        if (refresh() == null) return ScanResult.PERMISSION_MISSING
        val all = songs()
        state.value = ScanProgress(0, all.size)
        try {
            indexer.sync(all) { state.value = ScanProgress(it, all.size) }
        } finally {
            state.value = null
        }
        return ScanResult.DONE
    }
}
