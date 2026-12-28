package ng.tshia.tiggidytaggidy.shell.assign

import androidx.compose.ui.graphics.ImageBitmap
import ng.tshia.tiggidytaggidy.core.AssignMatch
import ng.tshia.tiggidytaggidy.core.AssignNames
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.library.DeclinedLine
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.pipeline.SuggestionPlans
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.owner.Assigned
import ng.tshia.tiggidytaggidy.shell.owner.OwnersChoice

/** Where the owner's search is (SPEC-assign 2, 3 and 9). */
sealed interface AssignSearch {
    /** Nothing was searched for yet. */
    data object None : AssignSearch

    data object Running : AssignSearch

    /** MusicBrainz answered; [matches] may be empty. */
    data class Answer(val matches: List<AssignMatch>) : AssignSearch

    /** No network, or no usable answer now. */
    data object Failed : AssignSearch
}

/** The small front of a match's release: its bytes, and the picture as the page draws it. */
class AssignCover(val bytes: ByteArray, val picture: ImageBitmap)

/** What a chosen match can write, in the order the page lists it. */
enum class AssignItem {
    TITLE,
    ARTIST,
    ALBUM,
    YEAR,
    TRACK,
    COVER,
}

/**
 * One line of what a match would write (SPEC-assign 5): [before] is what the file has (null:
 * nothing), [after] what it would have. For the cover, [before] is only null or not, and [after]
 * the album whose front it is.
 */
data class AssignChange(
    val item: AssignItem,
    val before: String?,
    val after: String,
    val ticked: Boolean,
)

/**
 * The page "Assign song". [start] is what its two fields begin with; [covers] holds the fronts that
 * arrived, by release group; [picked] is the match the owner tapped, and [ticks] the ticks he set
 * or took away himself.
 */
data class AssignState(
    val song: IndexedSong,
    val start: AssignNames,
    val search: AssignSearch = AssignSearch.None,
    val covers: Map<String, AssignCover> = emptyMap(),
    val picked: AssignMatch? = null,
    val ticks: Map<AssignItem, Boolean> = emptyMap(),
) {
    /** What [picked] would write; empty without one. */
    val changes: List<AssignChange>
        get() = picked?.let { changesOf(song, it, coverOf(it) != null, ticks) }.orEmpty()

    /** The front of [match]'s release, once it is there. */
    fun coverOf(match: AssignMatch): AssignCover? = match.groupId?.let(covers::get)
}

/** The release group whose front a match shows and writes. */
internal val AssignMatch.groupId: String?
    get() = identity.release?.groupId?.takeIf { it.isNotEmpty() }

/**
 * How much longer than the file of [fileMs] the match is, in whole seconds (negative: shorter);
 * null when a length is not known.
 */
internal fun AssignMatch.secondsLonger(fileMs: ULong): Int? {
    val length = lengthMs?.toLong() ?: return null
    if (fileMs == 0uL) return null
    return Math.round((length - fileMs.toLong()) / MS_PER_SECOND)
}

private const val MS_PER_SECOND = 1000f

/**
 * What [match] would change in [song]: what the file says already is left out. The title and the
 * artist are ticked, and what the file does not have; [ticks] are the owner's own.
 */
internal fun changesOf(
    song: IndexedSong,
    match: AssignMatch,
    hasFront: Boolean,
    ticks: Map<AssignItem, Boolean>,
): List<AssignChange> {
    val identity = match.identity
    val release = identity.release
    return buildList {
        fun line(item: AssignItem, before: String?, after: String?) {
            val said = before?.takeIf { it.isNotBlank() }
            if (after.isNullOrBlank() || said == after) return
            val asked = item == AssignItem.TITLE || item == AssignItem.ARTIST
            add(AssignChange(item, said, after, ticks[item] ?: (asked || said == null)))
        }
        line(AssignItem.TITLE, song.title, identity.title)
        line(AssignItem.ARTIST, song.artist, identity.artist)
        line(AssignItem.ALBUM, song.album, release?.title)
        line(AssignItem.YEAR, song.year?.toString(), release?.year?.toString())
        line(
            AssignItem.TRACK,
            song.trackNumber?.takeIf { it > 0u }?.toString(),
            release?.trackNumber?.toString(),
        )
        if (hasFront && release != null) {
            // A cover is a cover, whichever it is: only whether there is one is said.
            val old = song.cover != null
            val ticked = ticks[AssignItem.COVER] ?: !old
            add(AssignChange(AssignItem.COVER, if (old) "" else null, release.title, ticked))
        }
    }
}

/** What the ticked lines of [state] write; null when nothing is ticked. */
internal fun choiceOf(state: AssignState): OwnersChoice? {
    val match = state.picked ?: return null
    val ticked = state.changes.filter { it.ticked }.associate { it.item to it.after }
    if (ticked.isEmpty()) return null
    val release = match.identity.release
    val names = NewNames(ticked[AssignItem.TITLE], ticked[AssignItem.ARTIST])
    val tags =
        BasicTags(
            title = null,
            artist = null,
            album = ticked[AssignItem.ALBUM],
            year = release?.year?.takeIf { AssignItem.YEAR in ticked },
            trackNumber = release?.trackNumber?.takeIf { AssignItem.TRACK in ticked },
        )
    val front = state.coverOf(match)?.takeIf { AssignItem.COVER in ticked }
    return OwnersChoice(
        cover =
            front?.let {
                Candidate.FromArchive(
                    it.bytes,
                    "release-group/${match.groupId}",
                    release?.title.orEmpty(),
                    release?.year?.toInt(),
                    compilation = false,
                )
            },
        names = names.takeIf { it.title != null || it.artist != null },
        assigned = Assigned(match.identity, tags.takeIf { it != NO_TAGS }, declinedIn(state)),
    )
}

/**
 * The lines the owner took the tick from although the file has nothing there (SPEC-assign 8): the
 * remembered match would fill them at the next run. What differs was not ticked by itself and is no
 * answer.
 */
private fun declinedIn(state: AssignState): List<DeclinedLine> =
    state.changes
        .filter { !it.ticked && it.before == null }
        .mapNotNull { line ->
            val item =
                when (line.item) {
                    AssignItem.ALBUM -> SuggestionItem.ALBUM
                    AssignItem.YEAR -> SuggestionItem.YEAR
                    AssignItem.TRACK -> SuggestionItem.TRACK
                    AssignItem.COVER -> SuggestionItem.COVER
                    // Nothing fills a name but the owner's word.
                    AssignItem.TITLE,
                    AssignItem.ARTIST -> return@mapNotNull null
                }
            // Another picture is as unwanted as this one: the no is for whatever is found.
            DeclinedLine(
                item,
                line.after.takeIf { item != SuggestionItem.COVER },
                SuggestionPlans.said(state.song, item).orEmpty(),
            )
        }

private val NO_TAGS = BasicTags(null, null, null, null, null)

/** What "Use only the name" writes; null unless both [title] and [artist] say something. */
internal fun nameOnly(title: String, artist: String): OwnersChoice? {
    if (title.isBlank() || artist.isBlank()) return null
    return OwnersChoice(
        names = NewNames(title.trim(), artist.trim()),
        assigned = Assigned(identity = null),
    )
}
