package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import android.util.Log
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.IdentifyException
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.ItemState
import ng.tshia.tiggidytaggidy.core.Picture
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.checkBar
import ng.tshia.tiggidytaggidy.core.emptyBasicFields
import ng.tshia.tiggidytaggidy.core.fillEmpty
import ng.tshia.tiggidytaggidy.core.fillableItems
import ng.tshia.tiggidytaggidy.core.fingerprint
import ng.tshia.tiggidytaggidy.core.isGood
import ng.tshia.tiggidytaggidy.core.readCoverToReplace
import ng.tshia.tiggidytaggidy.core.readSongDetails
import ng.tshia.tiggidytaggidy.cover.AlbumSongs
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverOrigin
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.cover.CoverResult
import ng.tshia.tiggidytaggidy.cover.Coverer
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.cover.Pictures
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.Identified
import ng.tshia.tiggidytaggidy.identify.Identifier
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.settings.CoverSwitches

/**
 * `identify` and `cover` in the job (SPEC-identify "pipeline", SPEC-cover "pipeline"): a song is
 * worked on for the items of the [bar] that are theirs, the basic tags only where the file's field
 * is empty, the cover while its memory asks for it. `Identifier` is asked when a basic tag is
 * missing or the cover is to be worked on, then `Coverer` with what it found and the album's other
 * songs ([albumSongs]). A song that misses only its genre, while "Subgenre" is on the bar, is
 * recognised too, once: nothing of it is written here, the identity is what the genre's lookup
 * needs (SPEC-genre-mood 3). After the song's write the memories go along with the file
 * ([written]), and the album's songs without a good cover are worked on again in the run, their
 * cover memory forgotten ([requeue]; a deliberate step, not a reaction to a stamp, rule 4).
 * [indexed] gives a song's row in the index, [allIndexed] every row, [minSide] the owner's step.
 */
class TagsAndCover(
    private val identifier: Identifier,
    private val identities: IdentityMemory,
    private val coverer: Coverer,
    private val covers: CoverMemory,
    /** The covers the swipe found: they go along with the job's write (SPEC-cover 13). */
    private val coversFound: CoversFound,
    /**
     * What the deep quality check found: it goes along with the job's write (SPEC-quality-check 5).
     */
    private val quality: QualityMemory,
    private val genres: GenreMoodMemory,
    private val albumSongs: AlbumSongs,
    private val indexed: (Uri) -> IndexedSong?,
    private val allIndexed: () -> List<IndexedSong>,
    private val requeue: (Uri) -> Unit,
    private val bar: () -> Set<BarItem>,
    private val minSide: () -> UInt,
    /** The owner's two cover switches (SPEC-says-what-it-does 17), read for every call. */
    private val coverSwitches: () -> CoverSwitches = { CoverSwitches(fill = true, improve = true) },
    private val readDetails: (Int) -> SongDetails = ::readSongDetails,
    /** The cover a write would replace: a back cover alone is not the song's cover. */
    private val readCover: (Int) -> ByteArray? = { readCoverToReplace(it) },
    /** The basic fields a write would fill. */
    private val emptyFields: (Int) -> List<BarItem> = ::emptyFieldsOrNone,
    private val pictureOf: (ByteArray) -> Picture? = Pictures::facts,
    private val fingerprintOf: (Int) -> String? = ::fingerprintOrNull,
    /** What the job can fill (`fillable_items`): a genre it cannot write is not searched for. */
    private val fillable: () -> List<BarItem> = ::fillableItems,
    /** Whether an item counts as there: it waits as a suggestion or was declined (pipeline-27). */
    private val there: ItemsThere = NOTHING_THERE,
    /** Whether the job leaves the song alone: it failed, or the owner took its change back. */
    private val leftAlone: (Uri, FileStamp) -> Boolean = { _, _ -> false },
    /** What the owner said the song is goes along with the job's write, too (SPEC-assign 8). */
    private val words: OwnersWords = OwnersWords.PROCESS,
    /** Is told which step the song is at (SPEC-studio-view 3). */
    private val atWork: SongAtWork = SongAtWork(),
) : SongExtras {

    override fun wanted(): Boolean =
        bar().let { items ->
            items.any { it in BASIC || (it == BarItem.COVER && coverSwitches().any) } ||
                genreWanted(items)
        }

    /** Whether songs are recognised for their genre: it is on the bar and the job can fill it. */
    private fun genreWanted(items: Set<BarItem>): Boolean =
        BarItem.SUBGENRE in items && BarItem.SUBGENRE in fillable()

    /**
     * The songs with work that is due, by their rows in the index and what is remembered for them
     * (SPEC-identify "pipeline", "Which done songs are worked on again").
     */
    fun due(): List<Uri> {
        val items = bar()
        val basicItems = BASIC.filter { it in items }
        val coverWanted = BarItem.COVER in items
        val genreWanted = genreWanted(items)
        if (basicItems.isEmpty() && !coverWanted && !genreWanted) return emptyList()
        val switches = coverSwitches()
        return allIndexed()
            .filter { row ->
                val details = row.toDetails()
                val missing = missing(details, basicItems, row.uri, row.stamp)
                (coverWanted &&
                    switches.wants(row.cover != null) &&
                    coverWork(row.uri, row.stamp, row.cover)) ||
                    ((missing.isNotEmpty() ||
                        (genreWanted && missesGenreHere(details, row.uri, row.stamp))) &&
                        identifier.wantsSearch(row.uri, row.stamp, needDiscs(row, missing))) ||
                    knowsMore(row, details, missing)
            }
            .map { it.uri }
    }

    /**
     * Whether what is remembered of the song has the album artist or the disc the file misses: the
     * owner put the item on the bar after the song was recognised (SPEC-more-tags 5).
     */
    private fun knowsMore(row: IndexedSong, details: SongDetails, missing: Set<BarItem>): Boolean {
        if (!needDiscs(row, missing)) return false
        val recalled = identities.recall(row.uri, row.stamp) as? Recalled.Found ?: return false
        val filled = fillEmpty(details, recalled.identity)
        return ((BarItem.ALBUM_ARTIST in missing && filled.albumArtist != null) ||
            (BarItem.DISC_NUMBER in missing && filled.discNumber != null))
    }

    /** Whether the album artist or the disc is work here: a song left alone would stay queued. */
    private fun needDiscs(row: IndexedSong, missing: Set<BarItem>): Boolean =
        missing.needDiscs() && !leftAlone(row.uri, row.stamp)

    override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?): PendingExtras? {
        val items = bar()
        val basicItems = BASIC.filter { it in items }
        val coverWanted = BarItem.COVER in items
        val genreWanted = genreWanted(items)
        if (basicItems.isEmpty() && !coverWanted && !genreWanted) return null
        if (names != null) forgetNameMisses(identities, covers, genres, song.uri, stamp)
        val details = readDetails(fd).named(names)
        val missing = missing(details, basicItems, song.uri, stamp)
        // The cover is read first, and the file's own answer decides which switch asks (the row and
        // the file may disagree: a back cover alone, a file changed since); a cover that does not
        // decode is still one that is there. A song the switches do not want gets no cover work and
        // nothing is remembered for it, so it is due the day a switch goes on.
        val switches = coverSwitches()
        val coverAsked = coverWanted && switches.any && coverWork(song.uri, stamp, details.cover)
        val current = if (coverAsked) readCover(fd) else null
        val coverWork = coverAsked && switches.wants(current != null)
        // For its genre alone a song is searched once, not in every run.
        val genreWork =
            genreWanted &&
                missesGenreHere(details, song.uri, stamp) &&
                identifier.wantsSearch(song.uri, stamp)
        if (missing.isEmpty() && !coverWork && !genreWork) return null
        // A value that cannot be read (a record's "A1", "02.05.1999") is missing for the bar, but
        // the write leaves it alone: it is not asked for, or the check would miss it.
        val toFill = if (missing.isEmpty()) missing else missing intersect emptyFields(fd).toSet()
        val never = missing - toFill
        if (never.needDiscs()) {
            identifier.leave(
                song.uri,
                stamp,
                albumArtist = BarItem.ALBUM_ARTIST in never,
                disc = BarItem.DISC_NUMBER in never,
            )
        }
        val discs = missing.needDiscs()
        // The file is open only here: the fingerprint is made now, for the lookup in `find`.
        val fingerprint =
            if (identifier.wantsFingerprint(song.uri, stamp, discs)) fingerprintOf(fd) else null
        if (toFill.isNotEmpty()) atWork.plan(WorkStep.TAGS)
        if (coverWork) atWork.plan(WorkStep.COVER)
        return PendingExtras {
            find(song, stamp, details, toFill, coverWork, current, fingerprint, discs)
        }
    }

    private fun find(
        song: Song,
        stamp: FileStamp,
        details: SongDetails,
        toFill: Set<BarItem>,
        coverWork: Boolean,
        current: ByteArray?,
        fingerprint: String?,
        discs: Boolean,
    ): ExtrasFound {
        // A service that did not answer costs the song only what depends on it (SPEC-pipeline,
        // "A service that does not answer"): nothing is remembered for it, so it stays due.
        var later: String? = null
        // Only the album artist and the disc wait: what is known of the song serves the rest.
        var discsLater: String? = null
        // The song is recognised for what is to be filled first.
        val recognisedFor =
            when {
                toFill.isNotEmpty() -> WorkStep.TAGS
                coverWork -> WorkStep.COVER
                else -> WorkStep.GENRE
            }
        atWork.begin(recognisedFor)
        val identity =
            when (val identified = identifier.identify(song, stamp, details, fingerprint, discs)) {
                is Identified.Known -> {
                    discsLater = identified.later
                    identified.identity
                }
                is Identified.TryLater -> {
                    later = identified.reason
                    null
                }
                else -> null
            }
        val basic = identity?.let { only(fillEmpty(details, it), toFill) }
        when (recognisedFor) {
            WorkStep.TAGS ->
                atWork.end(WorkStep.TAGS, StepState.of(basic != null, later ?: discsLater))
            // Recognised, the song's genre is looked up next (`GenreMoodStep`).
            WorkStep.GENRE -> atWork.end(WorkStep.GENRE, StepState.of(found = false, later))
            else -> Unit
        }
        val album = albumOf(song.uri, details, basic, identity)
        // The cover is looked for by the release identify found: without its answer the cover is
        // left as it is and not asked for, and no "no cover found" is remembered.
        val cover =
            if (coverWork && later == null) {
                atWork.begin(WorkStep.COVER)
                when (val result = coverer.work(song.uri, stamp, current, identity, album)) {
                    is CoverResult.Write -> result
                    is CoverResult.Nothing -> null
                    is CoverResult.TryLater -> {
                        later = result.reason
                        null
                    }
                }
            } else {
                null
            }
        if (coverWork) atWork.end(WorkStep.COVER, StepState.of(found = cover != null, later))
        if (basic == null && cover == null) {
            return (later ?: discsLater)?.let { ExtrasFound.TryLater(it) } ?: ExtrasFound.Nothing
        }
        return ExtrasFound.Write(
            basic,
            cover?.bytes,
            cover?.replaced,
            album,
            standIn = cover?.standIn,
            later = later ?: discsLater,
            coverOrigin = cover?.origin ?: CoverOrigin.ARCHIVE,
        )
    }

    /**
     * The cover is to be worked on: its memory asks for it, for the [cover] the song has, and no
     * suggestion or no settles it.
     */
    private fun coverWork(uri: Uri, stamp: FileStamp, cover: CoverInfo?): Boolean =
        coverer.wantsWork(uri, stamp, cover) && !there(uri, stamp, SuggestionItem.COVER)

    /** What the bar misses of [items] and is not there as a suggestion or a no for this file. */
    private fun missing(
        details: SongDetails,
        items: List<BarItem>,
        uri: Uri,
        stamp: FileStamp,
    ): Set<BarItem> =
        missing(details, items)
            .filterNot { item ->
                suggestionItemOf(item)?.let { there(uri, stamp, it) } ?: false
            }
            .toSet()

    private fun missesGenreHere(details: SongDetails, uri: Uri, stamp: FileStamp) =
        missesGenre(details) && !there(uri, stamp, SuggestionItem.GENRE)

    /** The details with the [names] the run's write gives the song (null: its own). */
    private fun SongDetails.named(names: NewNames?): SongDetails =
        if (names == null) {
            this
        } else {
            copy(
                tags =
                    tags.copy(
                        title = names.title ?: tags.title,
                        artist = names.artist ?: tags.artist,
                    ),
            )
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
            basic?.albumArtist ?: details.albumArtist,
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
            words.follow(song.uri, before, after)
            covers.follow(song.uri, before, after)
            coversFound.follow(song.uri, before, after)
            quality.follow(song.uri, before, after)
        }
        if (found?.cover == null) return
        if (after != null) {
            val recalled =
                found.standIn?.let { CoverRecalled.StandIn(it) }
                    ?: CoverRecalled.Done(found.replaced)
            coverer.written(song.uri, after, recalled)
        }
        // A cover that is not good itself (not square, too small) is none the album's other songs
        // could take: queued again, each would send all the others round once more.
        if (pictureOf(found.cover)?.let { isGood(it, minSide()) } != true) return
        val switches = coverSwitches()
        for (other in found.album) {
            val row = indexed(other) ?: continue
            if (row.cover?.let(coverer::reachesStep) == true) continue
            // A song the switches do not want is not queued, and its memory is not touched.
            if (!switches.wants(row.cover != null)) continue
            // A stand-in is only for songs without a cover: the others would go round for nothing.
            if (found.standIn != null && row.cover != null) continue
            // A cover the owner chose stays theirs (SPEC-cover 13).
            if (covers.recall(other, row.stamp) == CoverRecalled.KeptByOwner) continue
            covers.forget(other)
            requeue(other)
        }
    }

    private companion object {
        /** The suggestion item that stands for a basic item of the bar. */
        fun suggestionItemOf(item: BarItem): SuggestionItem? =
            when (item) {
                BarItem.TITLE,
                BarItem.ARTIST -> SuggestionItem.NAME
                BarItem.ALBUM -> SuggestionItem.ALBUM
                BarItem.YEAR -> SuggestionItem.YEAR
                BarItem.TRACK_NUMBER -> SuggestionItem.TRACK
                BarItem.ALBUM_ARTIST -> SuggestionItem.ALBUM_ARTIST
                BarItem.DISC_NUMBER -> SuggestionItem.DISC
                else -> null
            }

        val BASIC =
            listOf(
                BarItem.TITLE,
                BarItem.ARTIST,
                BarItem.ALBUM,
                BarItem.YEAR,
                BarItem.TRACK_NUMBER,
                BarItem.ALBUM_ARTIST,
                BarItem.DISC_NUMBER,
            )

        /** Whether an item is among them that only a release's artist and disc can fill. */
        fun Set<BarItem>.needDiscs() = BarItem.ALBUM_ARTIST in this || BarItem.DISC_NUMBER in this

        fun missing(details: SongDetails, items: List<BarItem>): Set<BarItem> =
            items.filterNot { filled(details, it) }.toSet()

        fun filled(details: SongDetails, item: BarItem): Boolean =
            when (item) {
                BarItem.TITLE -> !details.tags.title.isNullOrBlank()
                BarItem.ARTIST -> !details.tags.artist.isNullOrBlank()
                BarItem.ALBUM -> !details.tags.album.isNullOrBlank()
                BarItem.YEAR -> details.year != null
                BarItem.TRACK_NUMBER -> (details.trackNumber ?: 0u) >= 1u
                BarItem.ALBUM_ARTIST -> !details.albumArtist.isNullOrBlank()
                BarItem.DISC_NUMBER -> (details.discNumber ?: 0u) >= 1u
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
                    albumArtist = tags.albumArtist.takeIf { BarItem.ALBUM_ARTIST in missing },
                    discNumber = tags.discNumber.takeIf { BarItem.DISC_NUMBER in missing },
                )
            return kept.takeUnless { it == BasicTags(null, null, null, null, null) }
        }
    }
}

/**
 * Whether the file has no genre more precise than a top category, as the bar reads it
 * (SPEC-genre-mood 2).
 */
internal fun missesGenre(details: SongDetails): Boolean =
    checkBar(details, false, listOf(BarItem.SUBGENRE), 0u).items.single().state == ItemState.MISSING

/** The fingerprint of the song open as [fd]; null when its audio does not decode (rule 9). */
private fun fingerprintOrNull(fd: Int): String? =
    try {
        fingerprint(fd)
    } catch (e: IdentifyException) {
        Log.i("TiggidyPipeline", "no fingerprint, searched by text only: $e")
        null
    }

/**
 * The basic fields of the song behind [fd] that a write would fill; none when its tag cannot be
 * walked, which the write would refuse as well.
 */
private fun emptyFieldsOrNone(fd: Int): List<BarItem> =
    try {
        emptyBasicFields(fd)
    } catch (e: TagsException) {
        if (e is TagsException.Io) throw e
        Log.i("TiggidyPipeline", "the empty fields cannot be read, none is filled: $e")
        emptyList()
    }
