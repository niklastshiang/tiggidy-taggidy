package ng.tshia.tiggidytaggidy.shell.log

import android.net.Uri
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import ng.tshia.tiggidytaggidy.library.ChangeRecord
import ng.tshia.tiggidytaggidy.library.ChangeValue
import ng.tshia.tiggidytaggidy.library.UndoStep
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.list.GroupLabel
import ng.tshia.tiggidytaggidy.shell.list.groupLabel
import ng.tshia.tiggidytaggidy.shell.parts.CardBody
import ng.tshia.tiggidytaggidy.shell.parts.CardSide
import ng.tshia.tiggidytaggidy.shell.parts.UndoCardState
import ng.tshia.tiggidytaggidy.shell.settings.Grouping

/** How many changes the log shows at most (SPEC-settings-tiles 17). */
const val LOG_LIMIT = 300

/** One write of the app as the undo data keeps it: which song, when, and what changed. */
data class LogStep(val id: Long, val uri: Uri, val at: Long, val body: CardBody)

/** The log's step of [step], without the small pictures of a changed cover. */
fun logStep(step: UndoStep): LogStep =
    LogStep(
        step.id,
        step.uri,
        step.createdAt,
        withoutPictures(UndoCardState.bodyOf(ChangeRecord.parse(step.changes))),
    )

private fun withoutPictures(body: CardBody): CardBody =
    if (body !is CardBody.Items) body
    else
        CardBody.Items(
            body.items.map {
                it.copy(before = withoutPicture(it.before), after = withoutPicture(it.after))
            },
        )

private fun withoutPicture(side: CardSide): CardSide {
    val picture = (side as? CardSide.Value)?.value as? ChangeValue.Picture ?: return side
    return CardSide.Value(picture.copy(thumb = null))
}

/** One entry of the log. [title] is null for a song that is [gone] from the phone. */
data class LogEntry(
    val step: LogStep,
    val title: String?,
    val artist: String?,
    val thumbnail: String?,
) {
    /** The song is not on the phone any more: there is nothing to open. */
    val gone: Boolean
        get() = title == null
}

/** The entries of one day, newest first. */
data class LogDay(val label: GroupLabel, val entries: List<LogEntry>)

/**
 * What the log shows: the [days], newest first; whether there are [more] changes than it shows; and
 * whether the last read failed ([unreadable]; what was read before stays).
 */
data class LogState(
    val days: List<LogDay> = emptyList(),
    val more: Boolean = false,
    val unreadable: Boolean = false,
)

/** Where the log's facts come from; each is read off the main thread and may throw. */
class LogSources(
    /** The newest steps, at most as many as asked for. */
    val steps: (limit: Int) -> List<LogStep>,
    /** The songs the index holds. */
    val songs: () -> List<IndexedSong>,
    /** The file names of the songs the app knows, also of those the index does not hold yet. */
    val names: () -> Map<Uri, String>,
)

/** Reads the log's state from [sources]; the days are those of [clock]'s time zone. */
fun readLog(sources: LogSources, clock: Clock, limit: Int = LOG_LIMIT): LogState {
    // One more than is shown says whether there are more.
    val read = sources.steps(limit + 1)
    if (read.isEmpty()) return LogState()
    val songs = sources.songs().associateBy { it.uri }
    val names = sources.names()
    val today = LocalDate.now(clock)
    val days =
        read
            .take(limit)
            .sortedWith(compareByDescending<LogStep> { it.at }.thenByDescending { it.id })
            .groupBy { Instant.ofEpochMilli(it.at).atZone(clock.zone).toLocalDate() }
            .map { (date, steps) ->
                LogDay(
                    groupLabel(Grouping.DAY, date, today),
                    steps.map { entry(it, songs[it.uri], names[it.uri]) },
                )
            }
    return LogState(days, more = read.size > limit)
}

private fun entry(step: LogStep, song: IndexedSong?, name: String?) =
    LogEntry(
        step,
        title = song?.let { it.title?.takeIf(String::isNotBlank) ?: it.displayName } ?: name,
        artist = song?.artist?.takeIf { it.isNotBlank() },
        thumbnail = song?.thumbnail,
    )
