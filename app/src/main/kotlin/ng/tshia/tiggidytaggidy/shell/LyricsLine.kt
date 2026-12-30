package ng.tshia.tiggidytaggidy.shell

import java.time.LocalDate
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.pipeline.OwnTextState

/**
 * What a song's lyrics are doing, from `pipeline`'s memory (SPEC-app-shell, *A row*); the screen
 * turns it into words. A song without one of these shows nothing special.
 */
sealed interface LyricsLine {
    /** The song waits for alignment. */
    data object WaitingForAlignment : LyricsLine

    /**
     * Nothing was found. [askedAgainOn] is the day LRCLIB is asked again, null when it is not asked
     * any more.
     */
    data class NothingFound(val askedAgainOn: LocalDate?) : LyricsLine

    /** The file could not be read. */
    data object Failed : LyricsLine

    /** The song is queued again (after Retry) and waits for the next run. */
    data object Queued : LyricsLine

    /** The owner's own text waits for its times (SPEC-own-lyrics). */
    data object OwnWaiting : LyricsLine

    /** The owner's own text is not what the song sings. */
    data object OwnMisfit : LyricsLine

    /** The phone cannot set the times of the owner's own text. */
    data object OwnCannot : LyricsLine

    /** The owner took the app's write back: the app leaves the song alone (SPEC-undo, 9). */
    data object TakenBack : LyricsLine
}

/**
 * The line for a song with a text of the owner's own in [state] (SPEC-own-lyrics 12); null for one
 * he saved without times: the file says what it has.
 */
fun ownLyricsLine(state: OwnTextState): LyricsLine? =
    when (state) {
        OwnTextState.WAITING -> LyricsLine.OwnWaiting
        OwnTextState.MISFIT -> LyricsLine.OwnMisfit
        OwnTextState.CANNOT -> LyricsLine.OwnCannot
        OwnTextState.KEPT -> null
    }

/**
 * The day LRCLIB is asked again after [misses] misses, the last on epoch day [lastDay]: after the
 * first miss 7 days later, after the second 30, after the third never. Mirrors `wait_after` in
 * `core/src/pipeline/mod.rs` (SPEC-pipeline, decision 4), which is private to the core; a test
 * checks both against `nextStep`.
 */
fun askAgainOn(misses: UInt, lastDay: Long): LocalDate? =
    when (misses) {
        0u -> 0L
        1u -> 7L
        2u -> 30L
        else -> null
    }?.let { LocalDate.ofEpochDay(lastDay + it) }

/**
 * The line for a song with [memory]; [queued] says the song waits in `library`'s queue (so a song
 * with no memory reads "queued"). [takenBack] says the memory is the one of a write the owner took
 * back, which `pipeline` reads as failed. Null when there is nothing to say.
 */
fun lyricsLine(memory: Memory, queued: Boolean, takenBack: Boolean = false): LyricsLine? =
    when (memory) {
        is Memory.Waiting,
        is Memory.WaitingOther -> LyricsLine.WaitingForAlignment
        is Memory.NoLyrics -> LyricsLine.NothingFound(askAgainOn(memory.misses, memory.lastDay))
        is Memory.Failed -> if (takenBack) LyricsLine.TakenBack else LyricsLine.Failed
        is Memory.New -> if (queued) LyricsLine.Queued else null
    }
