package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import ng.tshia.tiggidytaggidy.core.SuggestionKind as CoreSuggestionKind
import ng.tshia.tiggidytaggidy.core.suggestionKind as coreSuggestionKind
import ng.tshia.tiggidytaggidy.cover.CoverOrigin
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.loudness.gainText
import ng.tshia.tiggidytaggidy.loudness.suggestedGain
import ng.tshia.tiggidytaggidy.shell.Mark
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.owner.AcceptSuggestions
import ng.tshia.tiggidytaggidy.shell.owner.Accepted
import ng.tshia.tiggidytaggidy.shell.owner.Saw
import ng.tshia.tiggidytaggidy.shell.suggestionItemOf
import org.json.JSONArray
import org.json.JSONObject

/** Which of the two parts of a name a line changes (title and artist are one item). */
enum class NameParts {
    TITLE,
    ARTIST,
    BOTH,
}

/** One side of a line: what the file says, or what it would say. */
sealed interface Said {
    /** Nothing (the file has no value). */
    data object Empty : Said

    /** A value in words. */
    data class Words(val text: String) : Said

    /**
     * Lyrics: of which [kind], and their [lines] when they are the suggested ones (empty for what
     * the file has: the card reads only what it would write).
     */
    data class Lyrics(val kind: LyricsStatus, val lines: List<String>) : Said

    /** A cover: its [size] when known and its [picture] (null: the file's, which the card has). */
    data class Cover(val size: CoverSize?, val picture: ImageBitmap?) : Said
}

/** Where a suggestion comes from, in plain words (the source of its row). */
enum class LineSource {
    LRCLIB,
    MUSICBRAINZ,
    COVER_ARCHIVE,
    OWN_COVER,
    ALBUM_COVER,
    MEASURED,
    HEARD,
    ALIGNED,
    CLEANING,
    INSTRUMENTAL,
}

/**
 * A line of the card "Suggestions" (SPEC-suggestions 8): [before] and [after] as the owner reads
 * them. [key] is what the tap is tied to ([AcceptSuggestions.keyOf]); [ticked] is the default tick
 * (a difference is never ticked for the owner). [album] is the album a year or track number that
 * differs is "the same album" of.
 */
data class SuggestionLine(
    val item: SuggestionItem,
    val kind: SuggestionKind,
    val before: Said,
    val after: Said,
    val key: String,
    val ticked: Boolean,
    val parts: NameParts? = null,
    val source: LineSource? = null,
    val album: String? = null,
    /**
     * Why a name that differs is suggested; told by the same rule that decided it (SPEC-names 6).
     */
    val reason: NameReason? = null,
)

/** Why the other name is suggested for a song whose tags name one already. */
enum class NameReason {
    SWAPPED,
    MISSPELT,
    HEARD,
}

/** The tick the owner gave a line, for the row [key] he saw it on. */
data class TickChange(val key: String, val on: Boolean)

/**
 * What the card is drawn from: the [lines] it shows, the owner's [changes] of their ticks, the
 * items whose line stands behind his [overridden] own choice of this visit, and what became of the
 * last tap ([note]; [working] while a write goes on). [stamp] is the file the lines were read for.
 */
data class SuggestionCard(
    val stamp: FileStamp,
    val lines: List<SuggestionLine>,
    val changes: Map<SuggestionItem, TickChange> = emptyMap(),
    val overridden: Set<SuggestionItem> = emptySet(),
    /** The owner changed something else in this visit; "Accept" writes it with the rest. */
    val ownChanges: Boolean = false,
    val working: Boolean = false,
    val note: Accepted? = null,
) {
    /** Whether [line] is ticked: the owner's tick, else its default; never behind an own choice. */
    fun isTicked(line: SuggestionLine): Boolean =
        line.item !in overridden && (changes[line.item]?.on ?: line.ticked)

    /** How many lines are ticked. */
    val tickedCount: Int
        get() = lines.count(::isTicked)

    /** "Accept" has something to write. */
    val canAccept: Boolean
        get() = !working && tickedCount > 0
}

/**
 * The marks of the bar that wait for the owner's answer: a suggestion that fills or mends the item
 * is on the card (SPEC-suggestions 15). A difference never makes one wait.
 */
internal fun SuggestionCard?.waitingMarks(marks: List<Mark>): List<Mark> {
    val waiting =
        this?.lines?.filter { it.kind != SuggestionKind.DIFFERS }?.map { it.item }?.toSet()
            ?: return emptyList()
    return marks.filter { suggestionItemOf(it.item) in waiting }
}

/**
 * The lines the owner has seen, and those [fresh] ones that join them: a line stays where it is (a
 * line whose row was replaced is replaced in its place), a line whose row is gone goes, a line of
 * another item comes in at the end. Nothing is moved under the owner's finger.
 */
internal fun joinLines(
    shown: List<SuggestionLine>,
    fresh: List<SuggestionLine>,
): List<SuggestionLine> {
    val byItem = fresh.associateBy { it.item }
    val known = shown.map { it.item }.toSet()
    return shown.mapNotNull { byItem[it.item] } + fresh.filter { it.item !in known }
}

/**
 * What the card is, after a reading of the rows: [fresh] joins the lines of [old]; the owner's
 * ticks stay where the line is the same (same item and same row), a tick of a line that is another
 * now or gone is dropped (the new line has its default). Null when there is nothing to show.
 */
internal fun joined(
    old: SuggestionCard?,
    stamp: FileStamp,
    fresh: List<SuggestionLine>,
): SuggestionCard? {
    val lines = joinLines(old?.lines.orEmpty(), fresh)
    val changes =
        old?.changes.orEmpty().filter { (item, change) ->
            lines.any { it.item == item && it.key == change.key }
        }
    if (lines.isEmpty() && old?.note == null) return null
    return (old ?: SuggestionCard(stamp, emptyList())).copy(
        stamp = stamp,
        lines = lines,
        changes = changes,
    )
}

/**
 * What the song view needs of the suggestions and of "Accept": the rows of a song at a stamp, how
 * the card keys and pictures them, and the two taps. The real one is [suggestionDesk]; tests give
 * the real [AcceptSuggestions] over built files.
 */
class SuggestionDesk(
    val rows: (Uri, FileStamp) -> List<Suggestion>,
    val keyOf: (Suggestion) -> String?,
    val picture: (Suggestion) -> ByteArray?,
    val accept: suspend (Song, FileStamp, Saw) -> Accepted,
    val declineAll: suspend (Song, FileStamp, Saw) -> Accepted,
    /** Brings what is remembered for the song up to date as rows before they are read. */
    val sync: (Uri) -> Unit = {},
)

/** The desk over the store and an [AcceptSuggestions] (built when first needed). */
fun suggestionDesk(
    store: Suggestions,
    accepting: Lazy<AcceptSuggestions>,
    sync: (Uri) -> Unit = {},
    /**
     * Tells the list that suggestions were answered without a write (the noes of "Decline all").
     */
    signal: () -> Unit = {},
): SuggestionDesk =
    SuggestionDesk(
        rows = store::of,
        keyOf = { accepting.value.keyOf(it) },
        picture = store::cover,
        accept = { song, stamp, saw -> accepting.value.accept(song, stamp, saw) },
        declineAll = { song, stamp, saw ->
            accepting.value.declineAll(song, stamp, saw).also {
                if (it is Accepted.AllDeclined) signal()
            }
        },
        sync = sync,
    )

/**
 * The lines of the card for [rows] (the suggestions of [state]'s song at its stamp): the file's own
 * values from [state] for "before", the suggested ones from the rows. A row whose key or whose
 * picture is gone is left out (the card shows only what a tap can be tied to). [decode] turns a
 * suggested cover into a picture and [sizeOf] tells its size.
 */
internal fun SuggestionDesk.linesOf(
    rows: List<Suggestion>,
    state: SongState,
    decode: (ByteArray) -> ImageBitmap?,
    sizeOf: (ByteArray) -> CoverSize?,
): List<SuggestionLine> = rows.mapNotNull { row ->
    val key = keyOf(row) ?: return@mapNotNull null
    lineOf(row, key, state, decode, sizeOf)
}

private fun SuggestionDesk.lineOf(
    row: Suggestion,
    key: String,
    state: SongState,
    decode: (ByteArray) -> ImageBitmap?,
    sizeOf: (ByteArray) -> CoverSize?,
): SuggestionLine? {
    val tags = state.tags
    val line =
        SuggestionLine(
            row.item,
            row.kind,
            Said.Empty,
            Said.Empty,
            key,
            row.ticked,
            source = sourceOf(row.source),
        )
    return try {
        when (row.item) {
            SuggestionItem.NAME -> nameLine(line, row, state)
            SuggestionItem.ALBUM ->
                line.copy(before = said(tags.album), after = Said.Words(row.after))
            SuggestionItem.YEAR ->
                line.copy(
                    before = said(tags.year?.toString()),
                    after = Said.Words(row.after),
                    album = tags.album?.takeIf { it.isNotBlank() },
                )
            SuggestionItem.TRACK ->
                line.copy(
                    before = said(tags.trackNumber?.toString()),
                    after = Said.Words(row.after),
                    album = tags.album?.takeIf { it.isNotBlank() },
                )
            SuggestionItem.COVER -> {
                val bytes = picture(row) ?: return null
                line.copy(
                    before = if (state.hasCover) Said.Cover(state.coverSize, null) else Said.Empty,
                    after = Said.Cover(sizeOf(bytes), decode(bytes)),
                )
            }
            SuggestionItem.LYRICS -> {
                val lyrics = JSONObject(row.after).getJSONArray("lines")
                val lines = List(lyrics.length()) { lyrics.getJSONArray(it) }
                val timed = lines.any { !it.isNull(0) }
                line.copy(
                    before =
                        if (state.lyrics.kind == LyricsStatus.NONE) Said.Empty
                        else Said.Lyrics(state.lyrics.kind, emptyList()),
                    after =
                        Said.Lyrics(
                            if (timed) LyricsStatus.SYNCED else LyricsStatus.PLAIN,
                            lines.map { it.getString(1) },
                        ),
                )
            }
            SuggestionItem.GENRE -> line.copy(before = said(tags.genre), after = joined(row.after))
            SuggestionItem.MOOD -> line.copy(before = said(tags.mood), after = joined(row.after))
            SuggestionItem.BPM ->
                line.copy(before = said(tags.bpm?.toString()), after = Said.Words(row.after))
            SuggestionItem.ALBUM_ARTIST ->
                line.copy(before = said(tags.albumArtist), after = Said.Words(row.after))
            SuggestionItem.DISC ->
                line.copy(
                    before = said(tags.discNumber?.toString()),
                    after = Said.Words(row.after),
                )
            SuggestionItem.LOUDNESS ->
                line.copy(
                    before = said(tags.trackGain?.let { gainText(it) }),
                    after = said(suggestedGain(row.after)?.let { gainText(it.gain) }),
                )
        }
    } catch (_: org.json.JSONException) {
        // A row this build cannot read is not shown (and so never tied to a tap).
        null
    }
}

private fun nameLine(line: SuggestionLine, row: Suggestion, state: SongState): SuggestionLine {
    val tags = state.tags
    val after = JSONObject(row.after)
    fun pair(name: String): List<String?>? =
        after.optJSONArray(name)?.let { a ->
            List(a.length()) { if (a.isNull(it)) null else a.getString(it) }
        }
    val names = pair("names")
    val basic = pair("basic")
    // The write takes the cleaned names first; the basic tags only fill what is missing.
    val title = names?.getOrNull(0) ?: basic?.getOrNull(0)
    val artist = names?.getOrNull(1) ?: basic?.getOrNull(1)
    val titleChanges = title != null && title != tags.title
    val artistChanges = artist != null && artist != tags.artist
    val parts =
        when {
            titleChanges && artistChanges -> NameParts.BOTH
            artistChanges -> NameParts.ARTIST
            else -> NameParts.TITLE
        }
    fun side(t: String?, a: String?): Said =
        when (parts) {
            NameParts.TITLE -> said(t)
            NameParts.ARTIST -> said(a)
            NameParts.BOTH ->
                said(
                    listOfNotNull(t?.takeIf { it.isNotBlank() }, a?.takeIf { it.isNotBlank() })
                        .joinToString(" – "),
                )
        }
    val newTitle = title ?: tags.title
    val newArtist = artist ?: tags.artist
    // Only a name that differs has a reason; the one the app tidied up (cleaning) has none.
    val reason =
        when {
            row.kind != SuggestionKind.DIFFERS -> null
            row.source == "heard" -> NameReason.HEARD
            else ->
                // The core says "no reason" when the names alone do not tell: none is shown then.
                when (
                    coreSuggestionKind(
                        tags.title.orEmpty(),
                        tags.artist.orEmpty(),
                        newTitle.orEmpty(),
                        newArtist.orEmpty(),
                    )
                ) {
                    CoreSuggestionKind.SWAPPED -> NameReason.SWAPPED
                    CoreSuggestionKind.MISSPELT -> NameReason.MISSPELT
                    else -> null
                }
        }
    return line.copy(
        reason = reason,
        parts = parts,
        before = side(tags.title, tags.artist),
        after = side(title ?: tags.title, artist ?: tags.artist),
    )
}

private fun said(text: String?): Said = if (text.isNullOrBlank()) Said.Empty else Said.Words(text)

/** The genres or moods of a row (a JSON list) as the file's tags say several: joined by "; ". */
private fun joined(json: String): Said {
    val list = JSONArray(json)
    return Said.Words(List(list.length()) { list.getString(it) }.joinToString("; "))
}

private fun sourceOf(source: String?): LineSource? =
    when (source) {
        "lrclib" -> LineSource.LRCLIB
        "musicbrainz" -> LineSource.MUSICBRAINZ
        CoverOrigin.ARCHIVE.source -> LineSource.COVER_ARCHIVE
        CoverOrigin.OWN.source -> LineSource.OWN_COVER
        CoverOrigin.ALBUM.source -> LineSource.ALBUM_COVER
        "measured" -> LineSource.MEASURED
        "heard" -> LineSource.HEARD
        "aligned" -> LineSource.ALIGNED
        "cleaning" -> LineSource.CLEANING
        "instrumental" -> LineSource.INSTRUMENTAL
        else -> null
    }
