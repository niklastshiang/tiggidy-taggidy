package ng.tshia.tiggidytaggidy.shell.studio

import android.net.Uri
import androidx.core.net.toUri
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.pipeline.AligningKind
import ng.tshia.tiggidytaggidy.pipeline.AligningNow
import ng.tshia.tiggidytaggidy.pipeline.EndedSong
import ng.tshia.tiggidytaggidy.pipeline.Outcome
import ng.tshia.tiggidytaggidy.pipeline.SongInHand
import ng.tshia.tiggidytaggidy.pipeline.StepState
import ng.tshia.tiggidytaggidy.pipeline.WorkStep
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.log.LogStep
import ng.tshia.tiggidytaggidy.shell.parts.CardBody
import ng.tshia.tiggidytaggidy.shell.status.StatusCardState

/** A song as the view names it: the title is the file's name when it has none. */
data class StudioSong(
    val uri: Uri,
    val title: String,
    val artist: String? = null,
    val thumbnail: String? = null,
)

/** The song in hand; [steps] are the job's, a song of the service has none. */
data class SongNow(val song: StudioSong, val steps: Map<WorkStep, StepState> = emptyMap())

/** What became of a song the app is through with. */
sealed interface StudioResult {
    data class Changed(val body: CardBody) : StudioResult

    data object Unchanged : StudioResult

    data object Suggested : StudioResult
}

/** One of the songs that were in hand last. */
data class StudioEnded(val song: StudioSong, val result: StudioResult)

/** The songs that were in hand last, newest first; [justNow]: since this process works on songs. */
data class StudioRecent(
    val songs: List<StudioEnded> = emptyList(),
    val justNow: Boolean = false,
    /** The songs whose lookups may not use the network there is; null: none waits for one. */
    val network: StatusCardState.WaitingForNetwork? = null,
)

/** The song in hand, the [next] ones and how many [more] there are behind them. */
data class StudioWork(
    val current: SongNow? = null,
    val next: List<StudioSong> = emptyList(),
    val more: Int = 0,
)

/** What the view behind the status card shows besides the card's own words. */
data class StudioState(val work: StudioWork, val recent: StudioRecent)

/** Where the view's facts come from: each is read off the main thread and may throw. */
class StudioSources(
    /** The job's song in hand. */
    val atWork: () -> SongInHand?,
    /** The songs the job ended in this process, newest first. */
    val ended: () -> List<EndedSong>,
    /** The service's song. */
    val service: () -> AligningNow?,
    val row: (Uri) -> IndexedSong?,
    /** The songs a run takes next, the one in hand among them. */
    val queue: (limit: Int) -> List<Song>,
    /** How many songs a run can still take, the one in hand included. */
    val queued: () -> Int,
    /** The songs whose lyrics the service times; read once for each of its songs. */
    val toTime: () -> Sequence<Song>,
    /** The newest changes with what they changed, at most as many as asked for. */
    val changes: (limit: Int) -> List<LogStep>,
    val newestChange: (Uri) -> LogStep?,
    /** Whether suggestions wait for the song as its file is now, whichever run found them. */
    val suggested: (IndexedSong) -> Boolean,
    val network: () -> StatusCardState.WaitingForNetwork?,
)

/** Reads the view's facts; it writes nothing and starts nothing (SPEC-studio-view 7). */
class StudioReader(private val sources: StudioSources) {
    /** What waited to be timed when the service took the song at this URI. */
    private var toTime: Pair<Uri?, List<Song>>? = null

    /** The songs that were ended in this process: when they change, [recent] is read again. */
    fun ended(): List<EndedSong> = sources.ended()

    /** What is in hand now: the job's song before the service's, as the card has it. */
    fun work(): StudioWork {
        sources.atWork()?.let {
            return ofTheJob(it)
        }
        val service = sources.service()
        return if (service == null) StudioWork() else ofTheService(service)
    }

    private fun ofTheJob(hand: SongInHand): StudioWork {
        val next = sources.queue(NEXT + 1).filter { it.uri != hand.song.uri }.take(NEXT)
        return StudioWork(
            SongNow(named(hand.song), hand.steps),
            next.map(::named),
            more = maxOf(0, sources.queued() - 1 - next.size),
        )
    }

    private fun ofTheService(now: AligningNow): StudioWork {
        val uri = now.uri?.toUri()
        val row = uri?.let(sources.row)
        val left = maxOf(0, now.m - now.n)
        // The songs to hear come from another list that is dear to read: only their number is said.
        val next =
            if (now.kind == AligningKind.HEARING) emptyList() else waitingBehind(uri).take(left)
        return StudioWork(
            uri?.let { SongNow(StudioSong(it, now.title, row?.artistOrNull(), row?.thumbnail)) },
            next.map(::named),
            more = left - next.size,
        )
    }

    /** The first songs to time besides the one at [uri]; the list is long and holds every text. */
    private fun waitingBehind(uri: Uri?): List<Song> {
        toTime
            ?.takeIf { it.first == uri }
            ?.let {
                return it.second
            }
        val songs = sources.toTime().filter { it.uri != uri }.take(NEXT).toList()
        toTime = uri to songs
        return songs
    }

    /** The songs in hand last, and what waits for a network. */
    fun recent(): StudioRecent {
        val ended = sources.ended()
        val since = ended.minOfOrNull { it.startedAt }
        val byJob = ended.mapNotNull { song ->
            nameOf(song.song.uri)?.let { song.endedAt to StudioEnded(it, resultOf(song)) }
        }
        val known = ended.associate { it.song.uri to it.endedAt }
        // A change of a song the job ended is that song's row already, unless it is newer (the
        // service timed it afterwards).
        val changes =
            sources
                .changes(LOOKED_AT)
                .distinctBy { it.uri }
                .filter { since == null || it.at >= since }
                .filter { it.at > (known[it.uri] ?: -1L) }
                .mapNotNull { change ->
                    nameOf(change.uri)?.let {
                        change.at to StudioEnded(it, StudioResult.Changed(change.body))
                    }
                }
        return StudioRecent(
            (changes + byJob)
                .sortedByDescending { it.first }
                .map { it.second }
                .distinctBy { it.song.uri }
                .take(RECENT),
            justNow = since != null,
            network = sources.network(),
        )
    }

    private fun resultOf(ended: EndedSong): StudioResult =
        when (ended.outcome) {
            Outcome.UNCHANGED ->
                if (sources.row(ended.song.uri)?.let(sources.suggested) == true) {
                    StudioResult.Suggested
                } else {
                    StudioResult.Unchanged
                }
            Outcome.SUGGESTED -> StudioResult.Suggested
            Outcome.WRITTEN -> {
                val change = sources.newestChange(ended.song.uri)
                StudioResult.Changed(
                    change?.takeIf { it.at >= ended.startedAt }?.body ?: CardBody.NoDetails,
                )
            }
        }

    private fun named(song: Song) = nameOf(song.uri) ?: StudioSong(song.uri, song.displayName)

    /** The song as the index has it; null when it is not there (gone, or left out). */
    private fun nameOf(uri: Uri): StudioSong? =
        sources.row(uri)?.let {
            StudioSong(
                uri,
                it.title?.takeIf(String::isNotBlank) ?: it.displayName,
                it.artistOrNull(),
                it.thumbnail,
            )
        }

    private fun IndexedSong.artistOrNull() = artist?.takeIf { it.isNotBlank() }

    private companion object {
        /** The songs named under "Up next". */
        const val NEXT = 2

        /** The songs shown that were in hand last. */
        const val RECENT = 3

        /** The changes looked at for them: one song may have several. */
        const val LOOKED_AT = 8
    }
}
