package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllEnd
import ng.tshia.tiggidytaggidy.shell.owner.SongEnd

/**
 * The words of "Accept all" for how a run ended and what became of its songs: one true sentence for
 * every [AcceptAllEnd] and every [SongEnd] (SPEC-suggestions 10; the tables of library-32). The
 * `when`s have no else: a new end does not compile until it has its sentence.
 */

/** The heading of an end; [written] says whether the run wrote anything. */
@Composable
internal fun AcceptAllEnd.title(written: Int): String =
    stringResource(
        when (this) {
            AcceptAllEnd.DONE ->
                if (written > 0) R.string.list_accept_end_done
                else R.string.list_accept_end_done_none
            AcceptAllEnd.CANCELLED -> R.string.list_accept_end_cancelled
            AcceptAllEnd.NO_WRITE_ACCESS -> R.string.list_accept_end_no_write_access
            AcceptAllEnd.NO_ROOM -> R.string.list_accept_end_no_room
            AcceptAllEnd.BATTERY_LOW -> R.string.list_accept_end_battery_low
            AcceptAllEnd.UNREADABLE -> R.string.list_accept_end_unreadable
            AcceptAllEnd.INTERRUPTED -> R.string.list_accept_end_interrupted
        },
    )

/** Why the run ended as it did, in a sentence. */
@Composable
internal fun AcceptAllEnd.sentence(): String =
    stringResource(
        when (this) {
            AcceptAllEnd.DONE -> R.string.list_accept_why_done
            AcceptAllEnd.CANCELLED -> R.string.list_accept_why_cancelled
            AcceptAllEnd.NO_WRITE_ACCESS -> R.string.list_accept_why_no_write_access
            AcceptAllEnd.NO_ROOM -> R.string.list_accept_why_no_room
            AcceptAllEnd.BATTERY_LOW -> R.string.list_accept_why_battery_low
            AcceptAllEnd.UNREADABLE -> R.string.list_accept_why_unreadable
            AcceptAllEnd.INTERRUPTED -> R.string.list_accept_why_interrupted
        },
    )

/** What became of [count] songs that ended like this, in a sentence of its own. */
@Composable
internal fun SongEnd.sentence(count: Int): String =
    pluralStringResource(
        when (this) {
            SongEnd.WRITTEN -> R.plurals.list_accept_song_written
            SongEnd.LRC_ONLY -> R.plurals.list_accept_song_lrc_only
            SongEnd.NOTHING_WAITING -> R.plurals.list_accept_song_nothing_waiting
            SongEnd.CARD_CHANGED -> R.plurals.list_accept_song_card_changed
            SongEnd.FILE_CHANGED -> R.plurals.list_accept_song_file_changed
            SongEnd.GONE -> R.plurals.list_accept_song_gone
            SongEnd.REFUSED -> R.plurals.list_accept_song_refused
            SongEnd.BUSY -> R.plurals.list_accept_song_busy
            SongEnd.BEHIND -> R.plurals.list_accept_song_behind
            SongEnd.NO_ROOM -> R.plurals.list_accept_song_no_room
            SongEnd.FAILED -> R.plurals.list_accept_song_failed
            SongEnd.UNCLEAR -> R.plurals.list_accept_song_unclear
            SongEnd.UNSUPPORTED -> R.plurals.list_accept_song_unsupported
        },
        count,
        count,
    )

/** What a tap on "Accept all" that began no run came to. */
@Composable
internal fun AcceptAllNote.text(): String =
    stringResource(
        when (this) {
            AcceptAllNote.ALREADY_RUNNING -> R.string.list_accept_note_already_running
            AcceptAllNote.NOTHING_TO_WRITE -> R.string.list_accept_note_nothing_to_write
            AcceptAllNote.COULD_NOT_START -> R.string.list_accept_note_could_not_start
            AcceptAllNote.COULD_NOT_ASK -> R.string.list_accept_note_could_not_ask
            AcceptAllNote.RUN_NOT_LAST -> R.string.list_accept_note_run_not_last
        },
    )
