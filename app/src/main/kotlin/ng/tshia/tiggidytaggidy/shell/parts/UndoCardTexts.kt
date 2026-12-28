package ng.tshia.tiggidytaggidy.shell.parts

import android.content.res.Resources
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.ChangeItem
import ng.tshia.tiggidytaggidy.library.ChangeValue
import ng.tshia.tiggidytaggidy.library.EarlierSteps
import ng.tshia.tiggidytaggidy.library.LyricsKind
import ng.tshia.tiggidytaggidy.loudness.gainText

/** The words of the undo card (SPEC-changes-shown, Texts A), from resources, without Compose. */
object UndoCardTexts {
    /**
     * "Before: …" and "After: …" of [item], in that order. A side that was not read has no before
     * line: it is not guessed.
     */
    fun lines(res: Resources, item: CardItem): List<String> =
        listOfNotNull(
            item.before
                .takeIf { it != CardSide.NotRead }
                ?.let { res.getString(R.string.song_undo_before, words(res, item.item, it)) },
            res.getString(R.string.song_undo_after, words(res, item.item, item.after)),
        )

    /** One side of [item] as words: its value, or the word for nothing that fits the item. */
    fun side(res: Resources, item: ChangeItem, side: CardSide): String = words(res, item, side)

    /** The caption (and content description) of one of the two small pictures of a cover. */
    fun coverCaption(res: Resources, before: Boolean): String =
        res.getString(
            if (before) R.string.song_undo_cover_before else R.string.song_undo_cover_after,
        )

    /** The line about the steps older than the newest, with the oldest one's [date] as text. */
    fun earlier(res: Resources, earlier: EarlierSteps, date: String): String =
        res.getQuantityString(R.plurals.song_undo_earlier, earlier.count, earlier.count, date)

    /** The one sentence a body without items says; null for a body with items. */
    fun note(res: Resources, body: CardBody): String? =
        when (body) {
            is CardBody.Items -> null
            CardBody.NoDetails -> res.getString(R.string.song_undo_no_details)
            CardBody.NothingVisible -> res.getString(R.string.song_undo_nothing_visible)
        }

    /** The line for a file that may have been changed since the step. */
    fun maybeChanged(res: Resources): String = res.getString(R.string.song_undo_maybe_changed)

    private fun words(res: Resources, item: ChangeItem, side: CardSide): String =
        when (side) {
            CardSide.NotRead -> ""
            CardSide.Empty -> emptyWords(res, item)
            is CardSide.Value -> valueWords(res, item, side.value)
        }

    private fun emptyWords(res: Resources, item: ChangeItem): String =
        res.getString(
            when (item) {
                ChangeItem.LYRICS,
                ChangeItem.LRC -> R.string.song_sugg_no_lyrics
                ChangeItem.COVER -> R.string.song_sugg_no_cover
                // An empty explicit mark is a file that does not carry it.
                ChangeItem.EXPLICIT -> R.string.song_undo_explicit_off
                else -> R.string.song_sugg_empty
            },
        )

    private fun valueWords(res: Resources, item: ChangeItem, value: ChangeValue): String =
        when (value) {
            is ChangeValue.Text -> if (value.cut) value.text + "…" else value.text
            is ChangeValue.Number ->
                if (item == ChangeItem.LOUDNESS) gainText(value.value.toInt())
                else value.value.toString()
            is ChangeValue.Mark ->
                res.getString(
                    if (value.on) R.string.song_undo_explicit_on
                    else R.string.song_undo_explicit_off,
                )
            is ChangeValue.Lyrics ->
                when (value.kind) {
                    LyricsKind.SYNCED ->
                        res.getQuantityString(
                            R.plurals.song_lyrics_counts,
                            value.lines,
                            value.lines,
                            value.timed,
                        )
                    LyricsKind.PLAIN ->
                        res.getQuantityString(
                            R.plurals.song_undo_lyrics_plain,
                            value.lines,
                            value.lines,
                        )
                    LyricsKind.INSTRUMENTAL -> res.getString(R.string.song_sugg_lyrics_instrumental)
                }
            // Every line of a .lrc has a time.
            is ChangeValue.Lines ->
                res.getQuantityString(
                    R.plurals.song_lyrics_counts,
                    value.count,
                    value.count,
                    value.count,
                )
            is ChangeValue.Picture ->
                if (value.width != null && value.height != null) {
                    res.getString(R.string.song_sugg_px, value.width, value.height)
                } else {
                    value.mime ?: res.getString(R.string.bar_item_cover)
                }
        }
}
