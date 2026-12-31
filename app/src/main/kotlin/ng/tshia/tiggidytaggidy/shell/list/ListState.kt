package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.pipeline.AligningKind
import ng.tshia.tiggidytaggidy.pipeline.AligningNow
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.Mark
import ng.tshia.tiggidytaggidy.shell.onlyMeasuringIsLeft
import ng.tshia.tiggidytaggidy.shell.owner.OwnersNote
import ng.tshia.tiggidytaggidy.shell.settings.ListOrder
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus

/**
 * One row of the list (SPEC-app-shell, *A row*). [title] is the song's title, else its file name;
 * [thumbnail] is the name of a file in the app's cache, if the song has a cover. [marks] are one
 * per chosen bar item in the bar's order; [gaps] names the missing ones, without a quality that is
 * not measured yet ([awaitsMeasuring]); [lyrics] is what `pipeline` is doing with the lyrics, null
 * when nothing.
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
    /**
     * How many suggestions of any kind wait for the song (SPEC-suggestions 15): the number the card
     * in the song view has lines for. 0: none, and nothing is drawn.
     */
    val suggestions: Int = 0,
    /** The manual mode: the row says the number in words; else only the small sign is drawn. */
    val countSuggestions: Boolean = false,
    /**
     * How many suggestion items the owner declined and the file still says what it said then
     * (SPEC-standings 27): title and artist are one item. The row's tail says it.
     */
    val declined: Int = 0,
    /**
     * How many gaps the row's lead does not name (SPEC-standings 26): all but the lyrics where the
     * lyrics' state leads, all but the items that wait where the suggestions' note leads; the
     * quality counts. 0 where the lead is "Meets the bar" or "Missing: …", which name them all.
     */
    val moreGaps: Int = 0,
) {
    /** Only the measurement of the quality is left: the grey mark (SPEC-song-status 5). */
    val awaitsMeasuring: Boolean
        get() = !meetsBar && marks.onlyMeasuringIsLeft()
}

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
    /** The rows of a folded group, so that a tap shows them without a build (SPEC-long-list 8a). */
    val hidden: List<SongRow> = emptyList(),
) {
    /** The group as it is while the groups [folded] are folded; one that cannot fold stays. */
    fun refolded(folded: Set<GroupId>): SongGroup {
        if (fold !is GroupFold.Complete || fold.folded == fold.id in folded) return this
        return copy(rows = hidden, hidden = rows, fold = fold.copy(folded = !fold.folded))
    }
}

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
data class ProgressCard(
    val title: String,
    val n: Int,
    val m: Int,
    val done: Int,
    val total: Int,
    val kind: AligningKind = AligningKind.ALIGNING,
)

/** Why a list without any song is empty (SPEC-app-shell, *An empty list says why*). */
enum class EmptyReason {
    /** A requirement the reading needs is missing, so nothing is read yet. */
    WAITING_FOR_PERMISSIONS,

    /** The songs are being read right now, so nobody knows yet whether there are any. */
    READING,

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
    /** Whether the loudness is on the bar: it too is measured only with the charger. */
    val loudnessWanted: Boolean = false,
    /** Whether "Start now" may use a network with a data limit (SPEC-status F6). */
    val manualMetered: Boolean = false,
    /** The switch "Download models on mobile data too", for the texts of the offers. */
    val modelsMetered: Boolean = false,
    /** Set only when the index holds no song at all. */
    val emptyReason: EmptyReason? = null,
    /**
     * With [EmptyReason.WAITING_FOR_PERMISSIONS], the requirements that block the reading and are
     * not met, in the order of the steps; the empty list's sentence names them (SPEC-status 2f).
     */
    val emptyBlockedBy: List<Requirement> = emptyList(),
    /** The last write was refused for lack of room for the safety copy (library-15). */
    val storageShort: Boolean = false,
    /** How many songs "Take back the last run" would take back; 0: it is not offered. */
    val lastRunSongs: Int = 0,
    /** The number of the last run by the undo store (what "Take back the last run" would take). */
    val lastRunId: Long = 0L,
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
    /** Whether the app asks first (manual) or writes by itself (automatic); SPEC-suggestions 4. */
    val mode: WriteMode = WriteMode.DEFAULT,
    /** How many songs have a suggestion of any kind (SPEC-suggestions 15). */
    val suggestionSongs: Int = 0,
    /** How many of them have one that fills or mends: the songs "Accept all" would write. */
    val writableSongs: Int = 0,
    /**
     * The new songs the number on Songs counts (SPEC-new-songs-badge): those the owner has not seen
     * yet, and while he looks at the songs also those he sees for the first time in this visit.
     */
    val arrived: Set<Uri> = emptySet(),
    /** The songs with a suggestion, newest first, whatever the filter and the folds say. */
    val suggested: List<SongRow> = emptyList(),
    /** How many songs meet the bar, of how many (SPEC-wrap-up 6). */
    val complete: Int = 0,
    val total: Int = 0,
    /** The place Suggestions is shown instead of the songs (SPEC-settings-tiles 12). */
    val onlySuggestions: Boolean = false,
    /** "Accept all": the run, its question and what the last tap came to (SPEC-suggestions 10). */
    val accept: AcceptAllPart = AcceptAllPart(),
    /**
     * The size of the genre-and-mood models in bytes while the list offers them (after the update,
     * rule 10 of SPEC-genre-mood); null: nothing is offered.
     */
    val genreMoodOffer: Long? = null,
    /** How many songs a pass could not unlock for writing; 0: no card (SPEC-write-grants). */
    val grantsLeft: Int = 0,
) {
    /** The state with exactly the groups [folded] folded, of those that can be. */
    fun refolded(folded: Set<GroupId>): ListState =
        copy(
            newSongs = newSongs.map { it.refolded(folded) },
            existing = existing.copy(groups = existing.groups.map { it.refolded(folded) }),
        )

    /** The order the list is in. */
    val order: ListOrder
        get() = if (letters == null) ListOrder.TIME else ListOrder.NAME

    /**
     * Whether the owner is asked about the suggestions, with "Accept all" at the place Suggestions:
     * the manual mode, as long as a song has one (the automatic mode is quiet, rule 14).
     */
    val offersSuggestions: Boolean
        get() = mode == WriteMode.MANUAL && suggestionSongs > 0

    /**
     * Whether the end card of a run may offer "Take back the last run": the run wrote something and
     * the undo's last run is exactly this one (an older run, or a later one by the job or the
     * service, would be taken back instead of what the card tells about).
     */
    val acceptRunTakeBack: Boolean
        get() =
            accept.run?.let {
                it.end != null && it.written > 0 && it.run == lastRunId && lastRunSongs > 0
            } == true
}

/** [takenBack] songs are what they were before the last run, [not] could not be taken back. */
data class LastRunResult(val takenBack: Int, val not: Int)

internal fun AligningNow.toCard() = ProgressCard(title, n, m, done, total, kind)
