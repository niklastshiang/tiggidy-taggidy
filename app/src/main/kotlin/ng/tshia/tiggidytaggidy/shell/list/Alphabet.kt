package ng.tshia.tiggidytaggidy.shell.list

import android.icu.text.CollationKey
import android.icu.text.Collator
import java.util.Locale
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong

/** The songs of one [letter] in A–Z; [OTHER] holds what starts with no letter from A to Z. */
data class LetterGroup(val letter: Char, val rows: List<SongRow>)

/** The letter of digits, signs and other scripts; it stands at the end. */
const val OTHER = '#'

/**
 * [songs] in the order of A–Z with the letter each stands under (SPEC-long-list 10 and 11): by
 * artist, then title; a song without an artist by its title, one without a title by its file name.
 * Case does not matter, an accent only between words that are otherwise the same.
 */
internal fun <T> alphabetical(songs: List<T>, of: (T) -> IndexedSong): List<Pair<Char, T>> =
    songs
        .map { item ->
            val song = of(item)
            val title = (song.title?.takeIf { it.isNotBlank() } ?: song.displayName).trim()
            val first = song.artist?.takeIf { it.isNotBlank() }?.trim() ?: title
            val letter = letterOf(first)
            val place =
                Place(letter, order.getCollationKey(first), order.getCollationKey(title), song)
            place to item
        }
        .sortedWith(compareBy(byPlace) { it.first })
        .map { (place, item) -> place.letter to item }

private class Place(
    val letter: Char,
    val first: CollationKey,
    val title: CollationKey,
    val song: IndexedSong,
)

private val byPlace =
    compareBy<Place> { it.letter == OTHER }
        .thenBy { it.letter }
        .thenBy { it.first }
        .thenBy { it.title }
        .thenBy { it.song.uri.toString() }

/**
 * The comparison of English and of German, the app's languages: both take Unicode's own order as it
 * is. The phone's language would put ä behind z on a Swedish phone, under an English interface.
 */
private val order: Collator =
    Collator.getInstance(Locale.ROOT).apply { strength = Collator.SECONDARY }.freeze()

/** The letter [text] stands under: its first one, without its accent. */
internal fun letterOf(text: String): Char =
    foldForSearch(text.take(2)).firstOrNull()?.uppercaseChar()?.takeIf { it in 'A'..'Z' } ?: OTHER
