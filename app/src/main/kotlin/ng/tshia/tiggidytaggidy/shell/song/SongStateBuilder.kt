package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.core.qualityVerdict
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.genremood.GenreMoodRecalled
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.DeclinedNo
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.WaitingKind
import ng.tshia.tiggidytaggidy.loudness.Measured
import ng.tshia.tiggidytaggidy.pipeline.OwnTextState
import ng.tshia.tiggidytaggidy.pipeline.SuggestionPlans
import ng.tshia.tiggidytaggidy.pipeline.missesGenre
import ng.tshia.tiggidytaggidy.quality.Examined
import ng.tshia.tiggidytaggidy.quality.deep
import ng.tshia.tiggidytaggidy.shell.BarView
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.awaitsMeasuring
import ng.tshia.tiggidytaggidy.shell.barView
import ng.tshia.tiggidytaggidy.shell.cleanup.songToClean
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.lyricsLine
import ng.tshia.tiggidytaggidy.shell.ownLyricsLine
import ng.tshia.tiggidytaggidy.shell.parts.UndoCardState
import ng.tshia.tiggidytaggidy.shell.settings.CoverSwitches
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.shownOn
import ng.tshia.tiggidytaggidy.shell.standingOf
import ng.tshia.tiggidytaggidy.shell.suggestionItemOf
import ng.tshia.tiggidytaggidy.shell.unfillableItems
import ng.tshia.tiggidytaggidy.shell.withNotFillable
import ng.tshia.tiggidytaggidy.tempo.TempoRecalled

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
    /** What the undo card says of the song's newest step, or null (SPEC-changes-shown 3). */
    private val undoCard: (Uri) -> UndoCardState? = { null },
    /** What `identify` remembers of the song as the file is. */
    private val identity: (Uri, FileStamp) -> Recalled = { _, _ -> Recalled.New },
    /** What `cover` remembers of the song as the file is. */
    private val cover: (Uri, FileStamp) -> CoverRecalled = { _, _ -> CoverRecalled.New },
    /** What `tempo` remembers of the song as the file is. */
    private val tempo: (Uri, FileStamp) -> TempoRecalled = { _, _ -> TempoRecalled() },
    /**
     * What the deep quality check came to for the song as the file is (SPEC-quality-check 3).
     * Without one the file's own facts are all there is, as in the list.
     */
    private val examined: (Uri, FileStamp) -> Examined = { _, _ -> Examined.Unsupported },
    /** What `genre-mood` remembers of the song as the file is. */
    private val genreMood: (Uri, FileStamp) -> GenreMoodRecalled = { _, _ ->
        GenreMoodRecalled()
    },
    /** Whether the mood models are on the phone. */
    private val moodModelsReady: () -> Boolean = { true },
    /** The owner's noes for a song (SPEC-standings 1): an item with one that holds is declined. */
    private val declined: (Uri) -> List<DeclinedNo> = { emptyList() },
    /**
     * The suggestions that wait for the file as it is, as the list reads them (review fix F6): the
     * song's "meets the bar" is the list's, which counts a waiting fill or mend as missing.
     */
    private val waiting: (IndexedSong) -> List<WaitingKind> = { emptyList() },
    /** What `loudness` measured of the song as the file is (SPEC-more-tags 11). */
    private val loudness: (Uri, FileStamp) -> Measured = { _, _ -> Measured.NotYet },
    /** Where the text the owner pasted for the song stands; null: there is none. */
    private val ownText: (Uri) -> OwnTextState? = { null },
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
        val found = examined(row.uri, row.stamp)
        val verdict = qualityVerdict(row.file, found.deep)
        // The row keeps the metadata's light; the check can only lower it.
        val light = maxOf(row.light, verdict.light)
        val tempoRecalled = tempo(row.uri, row.stamp)
        val genreMoodRecalled = genreMood(row.uri, row.stamp)
        val loudnessRecalled = loudness(row.uri, row.stamp)
        // What the app remembers it cannot fill is no promise on the strip, as in the list.
        val view =
            barView(
                    row,
                    settings.barItems,
                    settings.coverQuality,
                    examined = found,
                    switches = settings.coverSwitches,
                )
                .withNotFillable(
                    unfillableItems(tempoRecalled, genreMoodRecalled, loudnessRecalled),
                )
        // The owner's noes put into the view as the list does, so that both tell one thing: what
        // waits is the card's (the screen marks it), what was declined is a mark of its own and
        // no gap (SPEC-standings 1, 2 and 7).
        val standing = run {
            val noes = declined(row.uri)
            val waits = waiting(row)
            if (noes.isEmpty() && waits.isEmpty()) {
                null
            } else {
                standingOf(row, view, waits, noes, settings.coverSwitches)
            }
        }
        val shown = standing?.shownOn(view) ?: view
        // The card "Declined by you" lists every no that still holds for the file as it is,
        // whatever
        // the standing of its item: a missing item with a no, and an item the file meets with one
        // (a year it has, another one suggested and declined). One line per no, title and artist as
        // one item (SPEC-standings 8); an item the bar has off has no mark and so no line (12a).
        val declinedItems = declinedLines(row, view, declined(row.uri), settings.coverSwitches)
        val lyricsOpen =
            settings.lyricsWanted && view.stateOf(BarItem.SYNCED_LYRICS) != MarkState.MET
        val own = ownText(row.uri)
        val line =
            if (own != null) {
                ownLyricsLine(own)
            } else if (lyricsOpen) {
                lyricsLine(
                    recall(row.uri, row.stamp),
                    queued && (row.origin == Origin.NEW || settings.workOnExisting),
                    takenBack(row.uri, row.stamp),
                )
            } else {
                null
            }
        val file = row.file
        val card = undoCard(row.uri)
        val recalled = identity(row.uri, row.stamp)
        val facts = facts(row, recalled)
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
                    discNumber = row.discNumber?.toInt(),
                    trackGain = row.trackGain,
                ),
            lyrics = LyricsView(row.lyrics, row.syncedLines, row.plainText, line),
            declined = declinedItems,
            marks = shown.marks,
            gaps = shown.gaps,
            meetsBar = shown.meets,
            quality =
                QualityView(
                    light = light,
                    line = qualityLine(row),
                    reasons = verdict.reasons,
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
                    deepCheck = verdict.deepCheck,
                    cannotBeChecked = found == Examined.Unsupported,
                    awaitsMeasuring = awaitsMeasuring(found, file.codec, light),
                ),
            rememberedMisses =
                RememberedMisses.of(
                    line,
                    takenBack(row.uri, row.stamp),
                    recalled,
                    cover(row.uri, row.stamp),
                    tempoRecalled,
                    genreMoodRecalled,
                    loudnessRecalled,
                ),
            undoWrittenAt = card?.writtenAt ?: undoWrittenAt(row.uri),
            undoCard = card,
            facts = facts,
            explicit = row.explicit,
            writable = row.file.codec != Codec.OTHER,
            toClean = songToClean(row),
            tempo = tempoView(row.bpm, tempoRecalled),
            genreMood =
                genreMoodView(
                    genreMoodRecalled,
                    row.genre,
                    row.mood,
                    genreMissing = missesGenre(row.toDetails()),
                    genreOnBar = BarItem.SUBGENRE in settings.barItems,
                    moodOnBar = BarItem.MOOD in settings.barItems,
                    modelsReady = moodModelsReady(),
                ),
        )
    }

    private fun facts(row: IndexedSong, recalled: Recalled): List<SongFact> {
        val recognition =
            when (recalled) {
                is Recalled.Found -> recognised(recalled.identity, row.title)
                is Recalled.NotFound -> SongFact.NotRecognised
                is Recalled.Unsure -> SongFact.Unsure(unsureWhy(recalled.reason))
                Recalled.New -> null
            }
        val coverFact =
            when (val recalled = cover(row.uri, row.stamp)) {
                is CoverRecalled.Done -> recalled.replaced?.let { SongFact.CoverReplaced(it) }
                is CoverRecalled.FromAnotherRelease -> SongFact.CoverFromAnother(recalled.release)
                is CoverRecalled.StandIn -> SongFact.CoverStandIn(recalled.release)
                else -> null
            }
        return listOfNotNull(recognition, coverFact)
    }

    private fun recognised(identity: Identity, titleTag: String?): SongFact.Recognised {
        val release = identity.release?.let { r -> r.year?.let { "${r.title} ($it)" } ?: r.title }
        val line = listOfNotNull(identity.title, identity.artist, release).joinToString(" · ")
        // A fingerprint is for songs whose tags are wrong: what the title tag said is worth saying.
        val tagSaid =
            titleTag
                ?.takeIf { identity.via == Via.FINGERPRINT && it.isNotBlank() }
                ?.takeUnless { it.equals(identity.title, ignoreCase = true) }
        return SongFact.Recognised(identity.via, line, tagSaid)
    }

    private fun unsureWhy(reason: String): UnsureWhy =
        when (reason) {
            SOUND_AND_TAGS_DIFFER -> UnsureWhy.SOUND_AND_TAGS_DIFFER
            ONLY_WITHOUT_VERSION -> UnsureWhy.ONLY_WITHOUT_VERSION
            else -> UnsureWhy.OTHER
        }
}

/** What a file is, as one line: a lossless one by its depth and rate, any other by its bitrate. */
internal fun qualityLine(row: IndexedSong): QualityLine {
    val file = row.file
    val lossless = file.codec == Codec.FLAC || file.codec == Codec.ALAC
    return QualityLine(
        codec = file.codec,
        bitDepth = if (lossless) file.bitDepth?.toInt() else null,
        sampleRateHz = if (lossless) file.sampleRateHz?.toInt() else null,
        bitrateKbps = if (lossless) null else file.audioBitrateKbps?.toInt(),
    )
}

/** The core's reasons for `Unsure` (`core/src/identify/choose.rs`), word for word. */
private const val SOUND_AND_TAGS_DIFFER = "the sound and the tags name different recordings"
private const val ONLY_WITHOUT_VERSION = "a recording matches only without the version in brackets"

/**
 * The lines of the card "Declined by you" (SPEC-standings 8): every no of [noes] that holds for the
 * file as [row] has it now (the file says what it said when the no was given) and whose item the
 * [view] has a mark for (an item the bar has off has no line, 12a), one line per no, in the bar's
 * order and then by value, without a value first. The item's standing does not matter: the owner's
 * no for a year the file has (a *differs* he turned down) holds like the no for a gap.
 */
internal fun declinedLines(
    row: IndexedSong,
    view: BarView,
    noes: List<DeclinedNo>,
    switches: CoverSwitches,
): List<DeclinedItem> {
    // The cover is on the bar for this song only while the switch of its case is on (a song with a
    // cover: improve, one without: fill); with it off the cover is "met" by any cover, no mark of a
    // gap and no line (12a).
    val order =
        view.marks
            .mapNotNull { suggestionItemOf(it.item) }
            .filter { it != SuggestionItem.COVER || switches.wants(row.cover != null) }
            .distinct()
    return noes
        .filter { it.item in order && it.fileSaid == (SuggestionPlans.said(row, it.item) ?: "") }
        .map { DeclinedItem(it.item, it.fileSaid, it.value) }
        .distinct()
        .sortedWith(
            compareBy({ order.indexOf(it.item) }, { it.value.orEmpty() }, { it.value != null }),
        )
}
