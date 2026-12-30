package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.core.Reason
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.Mark
import ng.tshia.tiggidytaggidy.shell.cleanup.SongToClean
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.parts.UndoCardState

/** The tags a song's screen lists (SPEC-app-shell, *A song*), as the index row holds them. */
data class SongTagsView(
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val year: Int?,
    val trackNumber: Int?,
    val genre: String?,
    val mood: String?,
    val bpm: Int?,
    val discNumber: Int? = null,
    /** The track gain in hundredths of a decibel (SPEC-more-tags 12). */
    val trackGain: Int? = null,
)

/**
 * The lyrics of a song: which [kind] it carries, the lines themselves (timed and untimed lines in
 * [synced], the text without times in [plain]; each null when there are none), and [line], what
 * `pipeline` is doing with them.
 */
data class LyricsView(
    val kind: LyricsStatus,
    val synced: List<TimedLine>?,
    val plain: String?,
    val line: LyricsLine?,
)

/**
 * The one line of the quality card ("FLAC 16 bit / 44.1 kHz", "MP3 128 kbps"): the [codec], then
 * for a lossless codec [bitDepth] and [sampleRateHz], for a lossy one [bitrateKbps]; the parts the
 * file did not report are null.
 */
data class QualityLine(
    val codec: Codec,
    val bitDepth: Int?,
    val sampleRateHz: Int?,
    val bitrateKbps: Int?,
)

/** What the details unfold to. [path] is the relative path and the file name. */
data class FileDetails(
    val format: String,
    val codec: Codec,
    val bitrateKbps: Int?,
    val sampleRateHz: Int?,
    val bitDepth: Int?,
    val channels: Int?,
    val durationMs: Long,
    val sizeBytes: Long,
    val path: String,
)

/**
 * The quality card: the [light], its one [line], the [reasons] it is not green, and the details.
 */
data class QualityView(
    val light: Light,
    val line: QualityLine,
    val reasons: List<Reason>,
    val details: FileDetails,
    /** Damage and fake quality: [DeepCheck.NotChecked] until the job has checked the file. */
    val deepCheck: DeepCheck,
    /** The core cannot check the file's format (SPEC-quality-check 7). */
    val cannotBeChecked: Boolean = false,
    /** Not measured yet, so the [light] is no verdict: the card is grey (SPEC-song-status 7). */
    val awaitsMeasuring: Boolean = false,
)

/** Why `identify` was unsure of a song (the core's reasons, SPEC-identify rules 2 and 4). */
enum class UnsureWhy {
    SOUND_AND_TAGS_DIFFER,
    ONLY_WITHOUT_VERSION,
    OTHER,
}

/**
 * A line of the card under the bar: how the song was recognised and what happened to its cover
 * (SPEC-identify, app-shell; SPEC-cover rule 5; drawing `release3/Song.dc.html`).
 */
sealed interface SongFact {
    /** Recognised [via] the tags, the sound or both as [line]; [tagSaid] the title tag it had. */
    data class Recognised(val via: Via, val line: String, val tagSaid: String? = null) : SongFact

    /** No recording matched. */
    data object NotRecognised : SongFact

    /** A match was not sure; nothing was written. */
    data class Unsure(val why: UnsureWhy) : SongFact

    /** The cover was one of another release, [was], and was replaced. */
    data class CoverReplaced(val was: String) : SongFact

    /** The cover is one of another release, [release]; the archive has none for the right one. */
    data class CoverFromAnother(val release: String) : SongFact

    /** The app took the cover of [release], for want of one of the song's own album. */
    data class CoverStandIn(val release: String) : SongFact
}

/**
 * A no of the song that holds, as the card "Declined by you" lists it (SPEC-standings 8): the
 * suggestion [item] (title and artist are one item), what the file said when the view was read and
 * what was declined, [value] (null: whatever was suggested for the item). The take-back names the
 * three, so that it deletes this very no of this very state of the file and no other. The no may be
 * for an item the file meets (a year it has, which another is suggested for) as well as for one it
 * misses.
 */
data class DeclinedItem(val item: SuggestionItem, val fileSaid: String, val value: String? = null)

/** The cover's size in pixels, as the tags report it. */
data class CoverSize(val width: Int, val height: Int)

/**
 * Everything a song's screen draws except the large cover, which is loaded separately
 * ([CoverSource]). [heading] is the title, else the file name; [thumbnail] is the cache file of the
 * small cover; [hasCover] says whether there is one to load, [coverSize] how large it is (null when
 * the file does not say). [rememberedMisses] is true when the app remembers a miss or a failure for
 * the song as the file is ([RememberedMisses], SPEC-standings 23): "Start over" is offered then.
 */
data class SongState(
    val uri: Uri,
    val heading: String,
    val hasCover: Boolean,
    val coverSize: CoverSize?,
    val thumbnail: String?,
    val tags: SongTagsView,
    val lyrics: LyricsView,
    val marks: List<Mark>,
    val gaps: List<BarItem>,
    val meetsBar: Boolean,
    val quality: QualityView,
    val rememberedMisses: Boolean,
    /**
     * When the app last wrote the file in a way that can be taken back (epoch milliseconds); null
     * when there is nothing to take back (SPEC-undo, 10).
     */
    val undoWrittenAt: Long? = null,
    /** What the undo card says of the newest step (SPEC-changes-shown 3); null: no step. */
    val undoCard: UndoCardState? = null,
    /** The card under the bar; empty when `identify` and `cover` have not seen the song. */
    val facts: List<SongFact> = emptyList(),
    /** The file is marked as explicit (SPEC-explicit 3). */
    val explicit: Boolean = false,
    /** The app can write this kind of file: the mark has its switch (SPEC-explicit 4). */
    val writable: Boolean = false,
    /** The credits and adverts in the song's lyrics; null: there are none (SPEC-lyrics-cleanup). */
    val toClean: SongToClean? = null,
    /** What the tempo's measurement came to (SPEC-tempo 5 and 11). */
    val tempo: TempoView = TempoView(),
    /** Where the genre came from and why genre or mood is empty (SPEC-genre-mood 12 and 16). */
    val genreMood: GenreMoodView = GenreMoodView(),
    /**
     * The items whose no holds and that the bar has on (SPEC-standings 8 and 12a), in the bar's
     * order, title and artist as one; the card "Declined by you" lists them.
     */
    val declined: List<DeclinedItem> = emptyList(),
)
