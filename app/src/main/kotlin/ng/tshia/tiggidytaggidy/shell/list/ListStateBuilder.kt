package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.pipeline.AligningNow
import ng.tshia.tiggidytaggidy.pipeline.OwnTextState
import ng.tshia.tiggidytaggidy.shell.Answers
import ng.tshia.tiggidytaggidy.shell.BarView
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.SongStanding
import ng.tshia.tiggidytaggidy.shell.Standing
import ng.tshia.tiggidytaggidy.shell.barStandings
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.lyricsLine
import ng.tshia.tiggidytaggidy.shell.ownLyricsLine
import ng.tshia.tiggidytaggidy.shell.settings.ListOrder
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.setup.missingSteps
import ng.tshia.tiggidytaggidy.shell.shownOn
import ng.tshia.tiggidytaggidy.shell.suggestionItemOf

/** The values one [ListState] is built from. */
data class ListInput(
    /** Every row of the index. */
    val songs: List<IndexedSong>,
    /** The URIs `library`'s queue still holds as queued. */
    val queued: Set<Uri>,
    val settings: SettingsSnapshot,
    /**
     * The state of every step that applies ([ng.tshia.tiggidytaggidy.shell.setup.stepStatuses]).
     */
    val steps: List<StepStatus>,
    val aligning: AligningNow?,
    val onlyMissing: Boolean,
    val existingFolded: Boolean,
    /** The songs to check on the phone (LRCLIB's lyrics written, the check still to make). */
    val toCheck: Int = 0,
    /** The last write was refused for lack of room for the safety copy. */
    val storageShort: Boolean = false,
    /** How many songs the last run's undo would take back. */
    val lastRunSongs: Int = 0,
    /** The number of the last run by the undo store. */
    val lastRunId: Long = 0L,
    /** What became of the last "Take back the last run" on this screen. */
    val lastRunResult: LastRunResult? = null,
    /** The first build since the list came to the front: complete groups fold now. */
    val cameToFront: Boolean = false,
    val order: ListOrder = ListOrder.TIME,
    /** What waits and what was declined, read once for every song (SPEC-suggestions 15). */
    val answers: Answers = Answers.NONE,
    /** The genre-and-mood models are not on the phone and nothing was decided about them. */
    val genreMoodOpen: Boolean = false,
    /** How many songs a pass could not unlock for writing (SPEC-write-grants). */
    val grantsLeft: Int = 0,
    /** The index scan of the list is going on: an empty index says nothing yet. */
    val reading: Boolean = false,
    /** Where the texts the owner pasted stand, by their songs (SPEC-own-lyrics 12). */
    val ownTexts: Map<Uri, OwnTextState> = emptyMap(),
)

/**
 * Builds the list's state from the index, `pipeline`'s memory ([recall]), the settings and a clock;
 * no Android type is involved apart from [Uri], so it is tested without Compose. Days and weeks are
 * those of [clock]'s time zone.
 */
class ListStateBuilder(
    private val recall: (Uri, FileStamp) -> Memory,
    private val clock: Clock = Clock.systemDefaultZone(),
    /** Which complete groups are folded, from one build to the next. */
    val folds: GroupFolds = GroupFolds(),
    private val views: BarViews = BarViews(),
    /** Whether the memory of a song is that of a write the owner took back. */
    private val takenBack: (Uri, FileStamp) -> Boolean = { _, _ -> false },
) {
    /** The list's state for [input]. */
    fun build(input: ListInput): ListState {
        val today = LocalDate.now(clock)
        val items = input.settings.barItems
        val sorted =
            input.songs.sortedWith(
                compareByDescending<IndexedSong> { it.dateAdded }.thenBy { it.uri.toString() },
            )
        // One truth for "done" (SPEC-suggestions 15): the file's view of the bar with what waits
        // and
        // what was declined counted in, for all songs from answers read once.
        val raw: List<Pair<IndexedSong, BarView>> =
            views.of(sorted, items, input.settings.coverQuality, input.settings.coverSwitches)
        val standings: List<SongStanding> =
            barStandings(raw, input.answers, input.settings.coverSwitches)
        val checked: List<Pair<IndexedSong, BarView>> = raw.mapIndexed { index, (song, view) ->
            song to standings[index].shownOn(view)
        }
        val counts: Map<Uri, Int> = standings.associate { it.uri to it.suggestions }
        val withSuggestions = standings.count { it.suggestions > 0 }
        val manual = input.settings.writeMode == WriteMode.MANUAL

        // A song that only waits to be measured has no gap (SPEC-song-status 6).
        fun listedBy(pair: Pair<IndexedSong, BarView>) =
            !input.onlyMissing || pair.second.gaps.isNotEmpty()
        val (existing, new) = checked.partition { it.first.origin == Origin.BACKLOG }

        val settledLyrics: Set<Uri> =
            standings
                .filter { standing ->
                    standing.items.any {
                        it.item == BarItem.SYNCED_LYRICS &&
                            (it.standing == Standing.WAITING || it.standing == Standing.DECLINED)
                    }
                }
                .map { it.uri }
                .toSet()
        val lines = checked.associate { (song, view) ->
            song.uri to lyricsOf(song, view, input, song.uri in settledLyrics)
        }

        val byUri = standings.associateBy { it.uri }
        val rows = checked.associate { (song, view) ->
            song.uri to
                row(
                    song,
                    view,
                    lines.getValue(song.uri),
                    byUri.getValue(song.uri),
                    manual,
                )
        }

        fun grouped(existing: Boolean, songs: List<Pair<IndexedSong, BarView>>) =
            songs.groupBy { (song, _) ->
                val date = Instant.ofEpochSecond(song.dateAdded).atZone(clock.zone).toLocalDate()
                groupId(existing, input.settings.grouping, date)
            }

        // Also the groups of existing songs that are folded away: what is folded must be known
        // when the owner unfolds them.
        val groups = grouped(false, new) + grouped(true, existing)
        val labels = groups.keys.associateWith { groupLabel(it.grouping, it.start, today) }
        val complete =
            groups
                .filter { (id, members) ->
                    !labels.getValue(id).isCurrent(today) && members.all { it.second.meets }
                }
                .keys
        val folded = folds.next(complete, input.cameToFront)

        fun shown(existing: Boolean): List<SongGroup> =
            groups
                .filterKeys { it.existing == existing }
                .mapNotNull { (id, members) ->
                    val shown = members.filter(::listedBy)
                    if (shown.isEmpty()) return@mapNotNull null
                    val label = labels.getValue(id)
                    val listed = shown.map { (song, _) -> rows.getValue(song.uri) }
                    SongGroup(
                        label,
                        if (id in folded) emptyList() else listed,
                        members.size,
                        large = !existing && label.isCurrent(today),
                        fold =
                            if (id in complete) GroupFold.Complete(id, id in folded)
                            else GroupFold.Fixed,
                        hidden = if (id in folded) listed else emptyList(),
                    )
                }

        val listed = checked.filter(::listedBy)
        val byName = if (input.order == ListOrder.NAME) alphabetical(listed) { it.first } else null

        val summary =
            ExistingSummary(
                existing.size,
                existing.count { it.second.meets },
                mostCommonGap(existing.map { it.second }, items),
            )
        return ListState(
            // The genre-and-mood models are offered by `genreMoodOffer`, which knows more (rule
            // 10).
            notices = missingSteps(input.steps).filter { it.step != SetupStep.GENRE_MOOD_MODELS },
            // Only the timing has a card here; the status card's "listening" is app-shell-81.
            progress = input.aligning?.toCard(),
            onlyMissing = input.onlyMissing,
            mode = input.settings.writeMode,
            suggestionSongs = withSuggestions,
            writableSongs = standings.count { it.writes > 0 },
            suggested = sorted.filter { counts.getValue(it.uri) > 0 }.map { rows.getValue(it.uri) },
            newSongs = if (byName == null) shown(existing = false) else emptyList(),
            // The songs to check have their lyrics and read as done; the service aligns them too.
            waitingForAlignment =
                checked.count { (song, _) ->
                    val line = lines[song.uri]
                    line == LyricsLine.OwnWaiting ||
                        (line == LyricsLine.WaitingForAlignment &&
                            (song.origin == Origin.NEW || input.settings.workOnExisting))
                } + if (input.settings.lyricsWanted) input.toCheck else 0,
            lyricsWanted = input.settings.lyricsWanted,
            bpmWanted = BarItem.BPM in input.settings.barItems,
            loudnessWanted = BarItem.LOUDNESS in input.settings.barItems,
            manualMetered = input.settings.manualMetered || input.settings.lookupsMetered,
            modelsMetered = input.settings.modelsMetered,
            emptyReason = emptyReason(input),
            emptyBlockedBy =
                if (input.songs.isEmpty()) blockingRequirements(input) else emptyList(),
            storageShort = input.storageShort,
            lastRunSongs = input.lastRunSongs,
            lastRunId = input.lastRunId,
            lastRunResult = input.lastRunResult,
            grantsLeft = input.grantsLeft,
            complete = checked.count { it.second.meets },
            total = checked.size,
            genreMoodOffer =
                Manifest.GENRE_MOOD.totalSize.takeIf {
                    input.genreMoodOpen && (BarItem.SUBGENRE in items || BarItem.MOOD in items)
                },
            songs =
                (byName?.map { it.second } ?: listed).map { (song, _) ->
                    ListedSong(rows.getValue(song.uri), searchedText(song))
                },
            letters =
                byName
                    ?.groupBy({ it.first }) { (_, item) -> rows.getValue(item.first.uri) }
                    ?.map { (letter, members) -> LetterGroup(letter, members) },
            existing =
                ExistingPart(
                    input.existingFolded,
                    summary,
                    if (input.existingFolded || byName != null) emptyList()
                    else shown(existing = true),
                ),
        )
    }

    /**
     * Why there is no song, null when there is one. Nothing is read while a permission is missing
     * (`LibraryRun`: `PermissionState.complete`); those are the steps whose requirement blocks a
     * run ([Requirement.blocksRuns]), so the battery, the models and the notifications do not
     * count. While the scan reads the songs the list says so, and not that there are none.
     */
    private fun emptyReason(input: ListInput): EmptyReason? =
        when {
            input.songs.isNotEmpty() -> null
            blockingRequirements(input).isNotEmpty() -> EmptyReason.WAITING_FOR_PERMISSIONS
            input.reading -> EmptyReason.READING
            else -> EmptyReason.NO_SONGS
        }

    /** The requirements not met that stop a run, in the order of the steps (SPEC-status 2f). */
    private fun blockingRequirements(input: ListInput): List<Requirement> =
        input.steps.mapNotNull { status ->
            status.step.requirement?.takeIf { !status.met && it.blocksRuns }
        }

    /**
     * What `pipeline` is doing with [song]'s lyrics, null when nothing or lyrics are not open;
     * [lyricsSettled]: a suggestion for them waits or a no holds.
     */
    private fun lyricsOf(
        song: IndexedSong,
        view: BarView,
        input: ListInput,
        lyricsSettled: Boolean,
    ): LyricsLine? {
        // The owner's own text comes before everything the app would do, whatever the bar says.
        input.ownTexts[song.uri]?.let {
            return ownLyricsLine(it)
        }
        val lyricsOpen =
            input.settings.lyricsWanted && view.stateOf(BarItem.SYNCED_LYRICS) != MarkState.MET
        if (!lyricsOpen) return null
        // A song in the queue for other things (a lookup that got no answer) is not queued for its
        // lyrics when a suggestion for them waits or the owner said no: nothing is looked up or
        // aligned for them (SPEC-suggestions 5, 7).
        val queued =
            song.uri in input.queued &&
                !lyricsSettled &&
                (song.origin == Origin.NEW || input.settings.workOnExisting)
        return lyricsLine(recall(song.uri, song.stamp), queued, takenBack(song.uri, song.stamp))
    }

    private fun row(
        song: IndexedSong,
        view: BarView,
        lyrics: LyricsLine?,
        standing: SongStanding,
        countSuggestions: Boolean,
    ): SongRow {
        val suggestions = standing.suggestions
        // The gaps the row's lead does not name (SPEC-standings 26): the lead is chosen as
        // [rowLine] chooses it, and the lead of the gaps ("Missing: …") or of "Meets the bar"
        // names them all.
        val named: Set<BarItem> =
            when {
                countSuggestions && suggestions > 0 -> standing.waiting.toSet()
                lyrics != null -> setOf(BarItem.SYNCED_LYRICS)
                else -> view.gaps.toSet()
            }
        return SongRow(
            uri = song.uri,
            title = song.title?.takeIf { it.isNotBlank() } ?: song.displayName,
            artist = song.artist?.takeIf { it.isNotBlank() },
            thumbnail = song.thumbnail,
            marks = view.marks,
            meetsBar = view.meets,
            gaps = view.gaps,
            lyrics = lyrics,
            explicit = song.explicit,
            suggestions = suggestions,
            countSuggestions = countSuggestions,
            declined =
                standing.items
                    .filter { it.standing == Standing.DECLINED }
                    .mapNotNull { suggestionItemOf(it.item) }
                    .toSet()
                    .size,
            moreGaps = view.gaps.count { it !in named },
        )
    }

    private fun mostCommonGap(views: List<BarView>, items: List<BarItem>): BarItem? =
        items
            .map { item -> item to views.count { item in it.gaps } }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }
            ?.first
}
