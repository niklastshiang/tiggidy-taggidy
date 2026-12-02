package ng.tshia.tiggidytaggidy.shell

import java.time.LocalDate
import ng.tshia.tiggidytaggidy.core.Memory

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
 * with no memory reads "queued"). Null when there is nothing to say.
 */
fun lyricsLine(memory: Memory, queued: Boolean): LyricsLine? =
    when (memory) {
        is Memory.Waiting -> LyricsLine.WaitingForAlignment
        is Memory.NoLyrics -> LyricsLine.NothingFound(askAgainOn(memory.misses, memory.lastDay))
        is Memory.Failed -> LyricsLine.Failed
        is Memory.New -> if (queued) LyricsLine.Queued else null
    }
