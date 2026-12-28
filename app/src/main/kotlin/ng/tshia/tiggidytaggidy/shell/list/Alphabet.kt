package ng.tshia.tiggidytaggidy.shell.list

import android.icu.text.CollationKey
import android.icu.text.Collator
import java.text.Normalizer
import java.util.Locale
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong

/** The songs of one [letter] in A–Z; [OTHER] holds what starts with no Latin or Cyrillic letter. */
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
                Place(
                    letter,
                    order.getCollationKey("$letter"),
                    order.getCollationKey(first),
                    order.getCollationKey(title),
                    song,
                )
            place to item
        }
        .sortedWith(compareBy(byPlace) { it.first })
        .map { (place, item) -> place.letter to item }

private class Place(
    val letter: Char,
    val group: CollationKey,
    val first: CollationKey,
    val title: CollationKey,
    val song: IndexedSong,
)

/**
 * The letters stand as the collator has them: Latin before Cyrillic, and the Ukrainian Ґ, Є, І and
 * Ї in their places of the alphabet, which their character codes are not.
 */
private val byPlace =
    compareBy<Place> { it.letter == OTHER }
        .thenBy { it.group }
        .thenBy { it.letter }
        .thenBy { it.first }
        .thenBy { it.title }
        .thenBy { it.song.uri.toString() }

/**
 * Unicode's own order, as English, German and most of the app's languages take it. It is the same
 * whatever the language: the phone's would put ä behind z on a Swedish phone, and the letters of
 * Polish or Turkish that have a place of their own would no longer stand with their header.
 */
private val order: Collator =
    Collator.getInstance(Locale.ROOT).apply { strength = Collator.SECONDARY }.freeze()

/**
 * The letter [text] stands under: its first one, Latin or Cyrillic, without its accent. Й and Ї are
 * letters of their own and not accents.
 */
internal fun letterOf(text: String): Char {
    val start = text.take(2)
    val whole =
        Normalizer.normalize(start, Normalizer.Form.NFC).firstOrNull()?.uppercaseChar()
            ?: return OTHER
    if (whole == 'Й' || whole == 'Ї') return whole
    val bare = foldForSearch(start).firstOrNull()?.uppercaseChar() ?: return OTHER
    return if (bare in 'A'..'Z' || bare.isCyrillicLetter()) bare else OTHER
}

private fun Char.isCyrillicLetter() =
    isLetter() && Character.UnicodeBlock.of(this) == Character.UnicodeBlock.CYRILLIC
