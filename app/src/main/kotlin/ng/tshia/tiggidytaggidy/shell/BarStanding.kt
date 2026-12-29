package ng.tshia.tiggidytaggidy.shell

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.DeclinedNo
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WaitingKind
import ng.tshia.tiggidytaggidy.pipeline.SuggestionPlans
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.settings.CoverSwitches

/**
 * How one item of the bar stands for a song once what waits and what was declined is counted in
 * (SPEC-suggestions 9 and 15).
 */
enum class Standing {
    /** The file meets the item and no fill or mend waits for it. */
    MET,

    /**
     * A suggestion that fills or mends the item waits: it counts as missing until it is accepted or
     * declined, even where the file meets the item (a mend). A difference never makes this.
     */
    WAITING,

    /** The file misses the item, the owner said no, and the file still says what it said then. */
    DECLINED,

    /** The file misses the item and nothing answers for it. */
    MISSING,

    /** The quality, until the file is measured at the charger (SPEC-song-status 5). */
    NOT_MEASURED,
}

/** One item of the bar and how it [standing]. */
data class ItemStanding(val item: BarItem, val standing: Standing)

/** A song against the bar with what waits and what was declined, one entry per item of the bar. */
data class SongStanding(
    val uri: Uri,
    val items: List<ItemStanding>,
    /**
     * How many suggestions of any kind wait for the song's file as it is: the number the list's row
     * says, and the card in the song view shows one line for each.
     */
    val suggestions: Int = 0,
    /** How many of them fill or mend: the ones "Accept all" writes. */
    val writes: Int = 0,
) {
    /** The items that wait for the owner's answer, in the bar's order. */
    val waiting: List<BarItem>
        get() = items.filter { it.standing == Standing.WAITING }.map { it.item }

    /** Nothing is missing and nothing waits: every item is met or settled by a no. */
    val done: Boolean
        get() = items.all { it.standing == Standing.MET || it.standing == Standing.DECLINED }

    /** Done only because of at least one no (the file misses it, the owner said no). */
    val settledByNo: Boolean
        get() = done && items.any { it.standing == Standing.DECLINED }
}

/**
 * The numbers the list and the notices read: every song counted once, in the first of these that
 * fits: [meeting] (the file meets the whole bar, nothing waits), [settledByNo] (done, but only with
 * at least one no), [waiting] (at least one fill or mend waits for an answer, "n wait for your
 * answer"), [missing] (something is missing and nothing waits or was declined for it, or the
 * quality is not measured yet). The four add up to [songs]; the songs that count as done are
 * [meeting] and [settledByNo].
 */
data class BarNumbers(
    val songs: Int,
    val meeting: Int,
    val settledByNo: Int,
    val waiting: Int,
    val missing: Int,
) {
    /** The songs that are done: met, or settled by the owner's no. */
    val done: Int
        get() = meeting + settledByNo
}

/**
 * Puts the suggestions and noes into the bar of a song (SPEC-suggestions 15), from the stores
 * themselves: a waiting suggestion of the song's own stamp that fills or mends an item makes it
 * [Standing.WAITING]; else a file that meets it is [Standing.MET]; else a no that holds (the same
 * question as the job's, [ng.tshia.tiggidytaggidy.pipeline.SettledItems.noHolds]) makes it
 * [Standing.DECLINED]; else it is [Standing.MISSING]. The item `name` stands for the bar's title
 * and artist. Items that are not on the bar are not asked for.
 */
class BarStandings(private val suggestions: Suggestions, private val declined: Declined) {
    /** [song] (its row of the index) with its [view] of the bar. */
    fun of(
        song: IndexedSong,
        view: BarView,
        switches: CoverSwitches = CoverSwitches(fill = true, improve = true),
    ): SongStanding =
        standingOf(
            song,
            view,
            suggestions.of(song.uri, song.stamp).map {
                WaitingKind(it.uri, it.stamp, it.item, it.kind)
            },
            declined.of(song.uri),
            switches,
        )
}

/**
 * Everything the list reads once for all its songs: what waits ([waiting], from
 * [Suggestions.waitingKinds]) and the owner's noes ([noes], from [Declined.all]).
 */
class Answers(val waiting: List<WaitingKind>, val noes: List<DeclinedNo>) {
    companion object {
        val NONE = Answers(emptyList(), emptyList())
    }
}

/**
 * [BarStandings.of] for every one of [songs] at once, from [answers] read before: no question per
 * song, whatever the number of songs. Both go through the one rule, [standingOf].
 */
fun barStandings(
    songs: List<Pair<IndexedSong, BarView>>,
    answers: Answers,
    switches: CoverSwitches = CoverSwitches(fill = true, improve = true),
): List<SongStanding> {
    val waiting = answers.waiting.groupBy { it.uri }
    val noes = answers.noes.groupBy { it.uri }
    return songs.map { (song, view) ->
        standingOf(song, view, waiting[song.uri].orEmpty(), noes[song.uri].orEmpty(), switches)
    }
}

/**
 * The one rule for a song: of its [waiting] rows only those at the stamp the song's row carries
 * count, and of its [noes] those that hold for what the file says now.
 */
internal fun standingOf(
    song: IndexedSong,
    view: BarView,
    waiting: List<WaitingKind>,
    noes: List<DeclinedNo>,
    switches: CoverSwitches,
): SongStanding {
    // A waiting cover row of a kind the switches no longer want counts for nothing: not as waiting,
    // not in the row's number, not among the writes (a mend while improve is off, a fill while fill
    // is off; review fix F6, SPEC-says-what-it-does 22). The row stays in the store and in the
    // song's card until the owner answers; the order of the `when` below, and its DECLINED branch,
    // are not touched by this.
    val rows = waiting.filter {
        it.stamp == song.stamp && (it.item != SuggestionItem.COVER || switches.wants(it.kind))
    }
    val waits = rows.filter { it.kind != SuggestionKind.DIFFERS }.map { it.item }.toSet()
    return SongStanding(
        song.uri,
        view.marks.map { mark ->
            val item = suggestionItemOf(mark.item)
            val standing =
                when {
                    item != null && item in waits -> Standing.WAITING
                    mark.state == MarkState.MET -> Standing.MET
                    mark.state == MarkState.NOT_MEASURED -> Standing.NOT_MEASURED
                    item != null &&
                        noes.any { it.item == item && it.fileSaid == song.said(item) } ->
                        Standing.DECLINED
                    else -> Standing.MISSING
                }
            ItemStanding(mark.item, standing)
        },
        rows.size,
        rows.count { it.kind != SuggestionKind.DIFFERS },
    )
}

/** What the file says now for [item], as a no keeps it (an empty text when it says nothing). */
private fun IndexedSong.said(item: SuggestionItem): String = SuggestionPlans.said(this, item) ?: ""

/**
 * [view] as the list draws it for this standing: an item that waits is missing on the strip even
 * where the file meets it (a mend); an item settled by a no is [MarkState.DECLINED] and is no gap
 * (SPEC-standings 1 and 2); the song meets the bar when it is [SongStanding.done].
 */
fun SongStanding.shownOn(view: BarView): BarView {
    if (items.all { it.standing == Standing.MET }) return view
    val by = items.associate { it.item to it.standing }
    val marks =
        view.marks.map { mark ->
            when (by[mark.item]) {
                Standing.WAITING -> Mark(mark.item, MarkState.MISSING_FILLABLE)
                Standing.DECLINED -> Mark(mark.item, MarkState.DECLINED)
                else -> mark
            }
        }
    val left = items.filter { it.standing == Standing.DECLINED }.map { it.item }.toSet()
    return BarView(marks, done, left)
}

/** The item of a suggestion that stands for [item] of the bar; null: none does (quality, say). */
internal fun suggestionItemOf(item: BarItem): SuggestionItem? =
    when (item) {
        BarItem.TITLE,
        BarItem.ARTIST -> SuggestionItem.NAME
        BarItem.ALBUM -> SuggestionItem.ALBUM
        BarItem.YEAR -> SuggestionItem.YEAR
        BarItem.TRACK_NUMBER -> SuggestionItem.TRACK
        BarItem.COVER -> SuggestionItem.COVER
        BarItem.SYNCED_LYRICS -> SuggestionItem.LYRICS
        BarItem.SUBGENRE -> SuggestionItem.GENRE
        BarItem.MOOD -> SuggestionItem.MOOD
        BarItem.BPM -> SuggestionItem.BPM
        BarItem.ALBUM_ARTIST -> SuggestionItem.ALBUM_ARTIST
        BarItem.DISC_NUMBER -> SuggestionItem.DISC
        BarItem.LOUDNESS -> SuggestionItem.LOUDNESS
        else -> null
    }

/** The numbers over [standings] (see [BarNumbers]). */
fun barNumbers(standings: List<SongStanding>): BarNumbers {
    var meeting = 0
    var byNo = 0
    var waiting = 0
    var missing = 0
    for (s in standings) {
        when {
            s.waiting.isNotEmpty() -> waiting++
            s.settledByNo -> byNo++
            s.done -> meeting++
            else -> missing++
        }
    }
    return BarNumbers(standings.size, meeting, byNo, waiting, missing)
}
