package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.parts.motionAllowed

/** How long a song that just became done keeps its highlighted surface. */
internal const val HIGHLIGHT_MS = 4_000L

/**
 * The songs that became done from [before] to [now], each with the segments that are newly met: a
 * song that is listed in both, did not meet the bar and now does (SPEC-expressive-look, 12). A song
 * seen for the first time is not one of them, however complete it is.
 */
internal fun becameDone(before: Map<Uri, SongRow>, now: List<SongRow>): Map<Uri, Set<Int>> =
    now.mapNotNull { row ->
            val old = before[row.uri]
            if (old == null || old.meetsBar || !row.meetsBar) {
                null
            } else {
                row.uri to
                    row.marks.indices
                        .filter {
                            row.marks[it].state == MarkState.MET &&
                                old.marks.getOrNull(it)?.state != MarkState.MET
                        }
                        .toSet()
            }
        }
        .toMap()

/** Remembers the rows of the last state and which songs are shown as "just became done". */
internal class DoneTracker {
    private var seen: Map<Uri, SongRow> = emptyMap()
    private val started = mutableListOf<Set<Uri>>()

    /** The songs shown as just done, with their newly met segments. */
    val active = mutableStateMapOf<Uri, Set<Int>>()

    /** Takes in the [rows] of a new state; with [moving], songs that became done start. */
    fun advance(rows: List<SongRow>, moving: Boolean) {
        val fresh = if (moving) becameDone(seen, rows) else emptyMap()
        seen = rows.associateBy { it.uri }
        if (fresh.isNotEmpty()) {
            active.putAll(fresh)
            started += fresh.keys
        }
    }

    /** The groups of songs that started since the last call; each ends on its own. */
    fun takeStarted(): List<Set<Uri>> = started.toList().also { started.clear() }

    fun end(songs: Set<Uri>) = songs.forEach(active::remove)
}

/**
 * The songs of [state] that just became done while the list was on screen ([onTop]), for
 * [HIGHLIGHT_MS] each. Nothing starts while the list is under another screen or the system removes
 * animations: the rows then simply show their new state.
 */
@Composable
internal fun rememberJustDone(state: ListState, onTop: Boolean): Map<Uri, Set<Int>> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tracker = remember { DoneTracker() }
    val active =
        remember(state) {
            val rows =
                state.letters?.flatMap { it.rows }
                    ?: (state.newSongs + state.existing.groups).flatMap { it.rows }
            tracker.advance(rows, moving = onTop && motionAllowed(context))
            tracker.active
        }
    SideEffect {
        for (songs in tracker.takeStarted()) {
            scope.launch {
                delay(HIGHLIGHT_MS)
                tracker.end(songs)
            }
        }
    }
    return active
}
