package ng.tshia.tiggidytaggidy.shell.parts

import androidx.annotation.StringRes
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.ChangeItem
import ng.tshia.tiggidytaggidy.library.ChangeRecord
import ng.tshia.tiggidytaggidy.library.ChangeValue
import ng.tshia.tiggidytaggidy.library.EarlierSteps
import ng.tshia.tiggidytaggidy.library.FileVsStep
import ng.tshia.tiggidytaggidy.library.SongUndo

/** One side of an item on the card. */
sealed interface CardSide {
    data object Empty : CardSide

    data object NotRead : CardSide

    data class Value(val value: ChangeValue) : CardSide
}

/** One item of the card: its name and both sides. */
data class CardItem(val item: ChangeItem, val before: CardSide, val after: CardSide) {
    /** The name of the item: the bar's name, or the suggestions' where the bar has none. */
    @get:StringRes
    val name: Int
        get() = nameOf(item)
}

/** What the card says of what changed. */
sealed interface CardBody {
    data class Items(val items: List<CardItem>) : CardBody

    data object NoDetails : CardBody

    data object NothingVisible : CardBody
}

/** The undo card of the song view without Compose (SPEC-changes-shown 3, 5, 7, 8, 9). */
data class UndoCardState(
    val writtenAt: Long,
    val body: CardBody,
    val earlier: EarlierSteps?,
    val maybeChanged: Boolean,
) {
    companion object {
        fun of(undo: SongUndo): UndoCardState =
            UndoCardState(
                undo.step.createdAt,
                bodyOf(undo.record),
                undo.earlier,
                undo.file == FileVsStep.MAYBE_CHANGED,
            )

        /**
         * No record (none kept, one that does not parse, a version this build does not know) and a
         * record of a song the core could not read before, with nothing else in it: no details. A
         * record with no item the owner can see: the file was rewritten, no value differs.
         */
        private fun bodyOf(record: ChangeRecord?): CardBody {
            if (record == null) return CardBody.NoDetails
            val shown =
                ChangeItem.entries
                    .filter { it != ChangeItem.ALBUM_ARTIST }
                    .mapNotNull { kind -> record.items.firstOrNull { it.item == kind } }
                    .map { CardItem(it.item, sideOf(it.before, it.beforeRead), sideOf(it.after)) }
            return when {
                shown.isNotEmpty() -> CardBody.Items(shown)
                record.beforeRead -> CardBody.NothingVisible
                else -> CardBody.NoDetails
            }
        }

        private fun sideOf(value: ChangeValue?, read: Boolean = true): CardSide =
            when {
                !read -> CardSide.NotRead
                value == null -> CardSide.Empty
                else -> CardSide.Value(value)
            }
    }
}

/** The name of an item on the card; the album artist is never shown and has none. */
@StringRes
private fun nameOf(item: ChangeItem): Int =
    when (item) {
        ChangeItem.TITLE -> R.string.bar_item_title
        ChangeItem.ARTIST -> R.string.bar_item_artist
        ChangeItem.ALBUM -> R.string.bar_item_album
        ChangeItem.YEAR -> R.string.bar_item_year
        ChangeItem.TRACK -> R.string.bar_item_track_number
        ChangeItem.COVER -> R.string.bar_item_cover
        ChangeItem.LYRICS -> R.string.song_sugg_item_lyrics
        ChangeItem.GENRE -> R.string.song_tag_genre
        ChangeItem.MOOD -> R.string.bar_item_mood
        ChangeItem.BPM -> R.string.bar_item_bpm
        ChangeItem.EXPLICIT -> R.string.song_explicit
        ChangeItem.LRC -> R.string.song_undo_item_lrc
        ChangeItem.ALBUM_ARTIST -> error("the album artist is never shown")
    }
