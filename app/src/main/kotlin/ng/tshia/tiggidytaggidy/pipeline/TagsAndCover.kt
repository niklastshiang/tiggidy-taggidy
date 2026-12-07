package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import android.util.Log
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.IdentifyException
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Picture
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.fillEmpty
import ng.tshia.tiggidytaggidy.core.fingerprint
import ng.tshia.tiggidytaggidy.core.isGood
import ng.tshia.tiggidytaggidy.core.readSongDetails
import ng.tshia.tiggidytaggidy.cover.AlbumSongs
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.cover.CoverResult
import ng.tshia.tiggidytaggidy.cover.Coverer
import ng.tshia.tiggidytaggidy.identify.Identified
import ng.tshia.tiggidytaggidy.identify.Identifier
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong

/**
 * `identify` and `cover` in the job (SPEC-identify "pipeline", SPEC-cover "pipeline"): a song is
 * worked on for the items of the [bar] that are theirs, the basic tags only where the file's field
 * is empty, the cover while its memory asks for it. `Identifier` is asked when a basic tag is
 * missing or the cover is to be worked on, then `Coverer` with what it found and the album's other
 * songs ([albumSongs]). After the song's write the memories go along with the file ([written]), and
 * the album's songs without a good cover are worked on again in the run, their cover memory
 * forgotten ([requeue]; a deliberate step, not a reaction to a stamp, rule 4). [indexed] gives a
 * song's row in the index, [allIndexed] every row, [minSide] the owner's step.
 */
class TagsAndCover(
    private val identifier: Identifier,
    private val identities: IdentityMemory,
    private val coverer: Coverer,
    private val covers: CoverMemory,
    private val albumSongs: AlbumSongs,
    private val indexed: (Uri) -> IndexedSong?,
    private val allIndexed: () -> List<IndexedSong>,
    private val requeue: (Uri) -> Unit,
    private val bar: () -> Set<BarItem>,
    private val minSide: () -> UInt,
    private val readDetails: (Int) -> SongDetails = ::readSongDetails,
    private val readCover: (Int) -> ByteArray? = { ng.tshia.tiggidytaggidy.core.readCover(it) },
    private val fingerprintOf: (Int) -> String? = ::fingerprintOrNull,
) : SongExtras {

    override fun wanted(): Boolean = bar().any { it in BASIC || it == BarItem.COVER }

    /**
     * The songs with work that is due, by their rows in the index and what is remembered for them
     * (SPEC-identify "pipeline", "Which done songs are worked on again").
     */
    fun due(): List<Uri> {
        val items = bar()
        val basicItems = BASIC.filter { it in items }
        val coverWanted = BarItem.COVER in items
        if (basicItems.isEmpty() && !coverWanted) return emptyList()
        return allIndexed()
            .filter { row ->
                (coverWanted && coverer.wantsWork(row.uri, row.stamp)) ||
                    (missing(row.toDetails(), basicItems).isNotEmpty() &&
                        identifier.wantsSearch(row.uri, row.stamp))
            }
            .map { it.uri }
    }

    override fun read(song: Song, stamp: FileStamp, fd: Int): PendingExtras? {
        val items = bar()
        val basicItems = BASIC.filter { it in items }
        val coverWanted = BarItem.COVER in items
        if (basicItems.isEmpty() && !coverWanted) return null
        val details = readDetails(fd)
        val missing = missing(details, basicItems)
        val coverWork = coverWanted && coverer.wantsWork(song.uri, stamp)
        if (missing.isEmpty() && !coverWork) return null
        val current = if (coverWork) readCover(fd) else null
        // The file is open only here: the fingerprint is made now, for the lookup in `find`.
        val fingerprint =
            if (identifier.wantsFingerprint(song.uri, stamp)) fingerprintOf(fd) else null
        return PendingExtras {
            find(song, stamp, details, missing, coverWork, current, fingerprint)
        }
    }

    private fun find(
        song: Song,
        stamp: FileStamp,
        details: SongDetails,
        missing: Set<BarItem>,
        coverWork: Boolean,
        current: ByteArray?,
        fingerprint: String?,
    ): ExtrasFound {
        val identity =
            when (val identified = identifier.identify(song, stamp, details, fingerprint)) {
                is Identified.Known -> identified.identity
                is Identified.TryLater -> return ExtrasFound.TryLater(identified.reason)
                else -> null
            }
        val basic = identity?.let { only(fillEmpty(details, it), missing) }
        val album = albumOf(song.uri, details, basic, identity)
        val cover =
            if (coverWork) {
                when (val result = coverer.work(song.uri, stamp, current, identity, album)) {
                    is CoverResult.Write -> result
                    is CoverResult.Nothing -> null
                    is CoverResult.TryLater -> return ExtrasFound.TryLater(result.reason)
                }
            } else {
                null
            }
        if (basic == null && cover == null) return ExtrasFound.Nothing
        return ExtrasFound.Write(basic, cover?.bytes, cover?.replaced, album)
    }

    /** The album's other songs, by the tags the song will have after its write. */
    private fun albumOf(
        uri: Uri,
        details: SongDetails,
        basic: BasicTags?,
        identity: Identity?,
    ): List<Uri> =
        albumSongs.of(
            uri,
            basic?.album ?: details.tags.album,
            details.albumArtist,
            basic?.artist ?: details.tags.artist,
            identity,
        )

    override fun written(
        song: Song,
        before: FileStamp,
        after: FileStamp?,
        found: ExtrasFound.Write?,
    ) {
        if (after != null) {
            identities.follow(song.uri, before, after)
            covers.follow(song.uri, before, after)
        }
        if (found?.cover == null) return
        if (after != null) covers.remember(song.uri, after, CoverRecalled.Done(found.replaced))
        for (other in found.album) {
            val row = indexed(other) ?: continue
            if (hasGoodCover(row)) continue
            // A cover the owner chose stays theirs (SPEC-cover 13).
            if (covers.recall(other, row.stamp) == CoverRecalled.KeptByOwner) continue
            covers.forget(other)
            requeue(other)
        }
    }

    private fun hasGoodCover(row: IndexedSong): Boolean {
        val width = row.cover?.width ?: return false
        val height = row.cover.height ?: return false
        return isGood(Picture(width, height, 0u), minSide())
    }

    private companion object {
        val BASIC =
            listOf(
                BarItem.TITLE,
                BarItem.ARTIST,
                BarItem.ALBUM,
                BarItem.YEAR,
                BarItem.TRACK_NUMBER,
            )

        fun missing(details: SongDetails, items: List<BarItem>): Set<BarItem> =
            items.filterNot { filled(details, it) }.toSet()

        fun filled(details: SongDetails, item: BarItem): Boolean =
            when (item) {
                BarItem.TITLE -> !details.tags.title.isNullOrBlank()
                BarItem.ARTIST -> !details.tags.artist.isNullOrBlank()
                BarItem.ALBUM -> !details.tags.album.isNullOrBlank()
                BarItem.YEAR -> details.year != null
                BarItem.TRACK_NUMBER -> (details.trackNumber ?: 0u) >= 1u
                else -> true
            }

        /** [tags] for the [missing] items only; null when nothing is left. */
        fun only(tags: BasicTags, missing: Set<BarItem>): BasicTags? {
            val kept =
                BasicTags(
                    title = tags.title.takeIf { BarItem.TITLE in missing },
                    artist = tags.artist.takeIf { BarItem.ARTIST in missing },
                    album = tags.album.takeIf { BarItem.ALBUM in missing },
                    year = tags.year.takeIf { BarItem.YEAR in missing },
                    trackNumber = tags.trackNumber.takeIf { BarItem.TRACK_NUMBER in missing },
                )
            return kept.takeUnless { it == BasicTags(null, null, null, null, null) }
        }
    }
}

/** The fingerprint of the song open as [fd]; null when its audio does not decode (rule 9). */
private fun fingerprintOrNull(fd: Int): String? =
    try {
        fingerprint(fd)
    } catch (e: IdentifyException) {
        Log.i("TiggidyPipeline", "no fingerprint, searched by text only: $e")
        null
    }
