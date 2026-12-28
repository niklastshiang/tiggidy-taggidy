package ng.tshia.tiggidytaggidy.shell

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.shell.parts.asLabel
import ng.tshia.tiggidytaggidy.shell.parts.screenLocale

/** The string that names this item of the bar inside a sentence ("track number"). */
@get:StringRes
val BarItem.nameRes: Int
    get() =
        when (this) {
            BarItem.TITLE -> R.string.bar_item_title
            BarItem.ARTIST -> R.string.bar_item_artist
            BarItem.ALBUM -> R.string.bar_item_album
            BarItem.ALBUM_ARTIST -> R.string.bar_item_album_artist
            BarItem.YEAR -> R.string.bar_item_year
            BarItem.TRACK_NUMBER -> R.string.bar_item_track_number
            BarItem.DISC_NUMBER -> R.string.bar_item_disc_number
            BarItem.COVER -> R.string.bar_item_cover
            BarItem.SUBGENRE -> R.string.bar_item_subgenre
            BarItem.MOOD -> R.string.bar_item_mood
            BarItem.BPM -> R.string.bar_item_bpm
            BarItem.LOUDNESS -> R.string.bar_item_loudness
            BarItem.SYNCED_LYRICS -> R.string.bar_item_synced_lyrics
            BarItem.QUALITY -> R.string.bar_item_quality
        }

/** The item's name as a label of its own: the first letter capitalised ("Track number"). */
@Composable fun BarItem.label(): String = asLabel(stringResource(nameRes), screenLocale)
