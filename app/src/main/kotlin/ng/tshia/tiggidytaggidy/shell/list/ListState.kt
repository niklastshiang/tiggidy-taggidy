package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.pipeline.AligningNow
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.Mark
import ng.tshia.tiggidytaggidy.shell.owner.OwnersNote
import ng.tshia.tiggidytaggidy.shell.settings.ListOrder
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus

/**
 * One row of the list (SPEC-app-shell, *A row*). [title] is the song's title, else its file name;
 * [thumbnail] is the name of a file in the app's cache, if the song has a cover. [marks] are one
 * per chosen bar item in the bar's order; [gaps] names the missing ones; [lyrics] is what
 * `pipeline` is doing with the lyrics, null when nothing.
 */
data class SongRow(
    val uri: Uri,
    val title: String,
    val artist: String?,
    val thumbnail: String?,
    val marks: List<Mark>,
    val meetsBar: Boolean,
    val gaps: List<BarItem>,
    val lyrics: LyricsLine?,
    /** The file is marked as explicit: an "E" behind the title (SPEC-explicit 3). */
    val explicit: Boolean = false,
)

/**
 * A group of rows under one [label], newest first. [total] is the number of songs the group has
 * before the filter; with the filter on, [rows] may hold fewer ("1 of 3 songs").
 */
data class SongGroup(
    val label: GroupLabel,
    val rows: List<SongRow>,
    val total: Int = rows.size,
    /** The current week, day or month of the new songs: drawn as large cards. */
    val large: Boolean = false,
    val fold: GroupFold = GroupFold.Fixed,
)

/** Whether a group can be folded to its header, and whether it is (SPEC-long-list 6). */
sealed interface GroupFold {
    /** A song of the group misses something, or it is the current one: open, no way to fold it. */
    data object Fixed : GroupFold

    /** Every song of group [id] meets the bar. While [folded], the group has no rows. */
    data class Complete(val id: GroupId, val folded: Boolean) : GroupFold
}

/**
 * The folded line of the existing songs: [songs] in all, [meetingBar] of them meet the bar,
 * [mostCommonGap] is the item most of them miss (ties go to the earlier item of the bar), null when
 * every song meets the bar. Always over all existing songs, whatever the filter says.
 */
data class ExistingSummary(val songs: Int, val meetingBar: Int, val mostCommonGap: BarItem?)

/** The existing songs: the [summary], and the [groups] only when not [folded]. */
data class ExistingPart(
    val folded: Boolean,
    val summary: ExistingSummary,
    val groups: List<SongGroup>,
)

/** The progress card while the alignment service runs: song [n] of [m], [done] of [total] steps. */
data class ProgressCard(val title: String, val n: Int, val m: Int, val done: Int, val total: Int)

/** Why a list without any song is empty (SPEC-app-shell, *An empty list says why*). */
enum class EmptyReason {
    /** A requirement the reading needs is missing, so nothing is read yet. */
    WAITING_FOR_PERMISSIONS,

    /** Everything is allowed and the phone has no song in Music or Download. */
    NO_SONGS,
}

/** Everything the list screen draws, top to bottom. */
data class ListState(
    /** Missing requirements, each with what fixes it; "models not downloaded" is one of them. */
    val notices: List<StepStatus>,
    val progress: ProgressCard?,
    /** The filter "only songs that miss something". */
    val onlyMissing: Boolean,
    val newSongs: List<SongGroup>,
    val existing: ExistingPart,
    /** How many songs wait for their lyrics to be aligned; the battery notice says it. */
    val waitingForAlignment: Int = 0,
    /** Whether synced lyrics are on the bar; without them nothing is looked up or aligned. */
    val lyricsWanted: Boolean = true,
    /** Whether the BPM is on the bar: it is measured only with the charger (SPEC-tempo 7). */
    val bpmWanted: Boolean = true,
    /** Set only when the index holds no song at all. */
    val emptyReason: EmptyReason? = null,
    /** The last write was refused for lack of room for the safety copy (library-15). */
    val storageShort: Boolean = false,
    /** How many songs "Take back the last run" would take back; 0: it is not offered. */
    val lastRunSongs: Int = 0,
    /** What became of the last "Take back the last run" on this screen; null before the first. */
    val lastRunResult: LastRunResult? = null,
    /** What became of the owner's last change in a song's view (SPEC-cover 13, SPEC-explicit 5). */
    val ownersNote: OwnersNote? = null,
    /**
     * Every song the filter lets through, new and existing, in the list's order: for the search.
     */
    val songs: List<ListedSong> = emptyList(),
    /**
     * The list in A–Z, new and existing songs together, a group per letter that has songs; null
     * while it is by time. In A–Z there are no groups by time.
     */
    val letters: List<LetterGroup>? = null,
    /** How many songs may have a wrong name; 0: the line is not shown (SPEC-names 9). */
    val wrongNames: Int = 0,
    /** Those songs, newest first, while the line's filter is on; null: the list as usual. */
    val wrongNamed: List<SongRow>? = null,
    /**
     * The size of the genre-and-mood models in bytes while the list offers them (after the update,
     * rule 10 of SPEC-genre-mood); null: nothing is offered.
     */
    val genreMoodOffer: Long? = null,
) {
    /** The order the list is in. */
    val order: ListOrder
        get() = if (letters == null) ListOrder.TIME else ListOrder.NAME
}

/** [takenBack] songs are what they were before the last run, [not] could not be taken back. */
data class LastRunResult(val takenBack: Int, val not: Int)

internal fun AligningNow.toCard() = ProgressCard(title, n, m, done, total)
