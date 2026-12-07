package ng.tshia.tiggidytaggidy.shell.list

import java.text.Normalizer
import java.util.Locale
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong

/**
 * A song as the search sees it: its [row], and [searched], what the search looks into, folded
 * ([foldForSearch]) when the list is built, so that typing only compares.
 */
data class ListedSong(val row: SongRow, val searched: String)

/**
 * Title, artist and album of [song], and its file name when it has no title (SPEC-long-list 1). One
 * per line: a word typed never has a line break, so it cannot match across two of them.
 */
internal fun searchedText(song: IndexedSong): String =
    listOf(song.title?.takeIf { it.isNotBlank() } ?: song.displayName, song.artist, song.album)
        .joinToString("\n") { foldForSearch(it.orEmpty()) }

/**
 * The songs that contain every word of [typed], each anywhere in one of the fields, in the order
 * they have; null when [typed] holds no word, so nothing is searched for.
 */
fun List<ListedSong>.matching(typed: String): List<SongRow>? {
    val words = foldForSearch(typed).split(Blank).filter { it.isNotEmpty() }
    if (words.isEmpty()) return null
    return filter { song -> words.all { it in song.searched } }.map { it.row }
}

/**
 * [text] without case and accents, ß as ss (SPEC-long-list 2). Letters that Unicode does not take
 * apart into a letter and an accent are named in [Letters]; so are the apostrophes, of which a
 * keyboard offers one and a tag may hold any.
 */
internal fun foldForSearch(text: String): String {
    val whole = buildString { for (c in text) append(Apostrophes[c] ?: c) }
    val bare =
        Normalizer.normalize(whole, Normalizer.Form.NFKD).filterNot {
            Character.getType(it) == Character.NON_SPACING_MARK.toInt()
        }
    return buildString { for (c in bare.lowercase(Locale.ROOT)) append(Letters[c] ?: c) }
}

private val Blank = Regex("\\s+")

private val Apostrophes = "’‘´`ʼ".associateWith { '\'' }

private val Letters =
    mapOf(
        'ß' to "ss",
        'ı' to "i",
        'ø' to "o",
        'ł' to "l",
        'đ' to "d",
        'æ' to "ae",
        'œ' to "oe",
        'ς' to "σ",
    )
