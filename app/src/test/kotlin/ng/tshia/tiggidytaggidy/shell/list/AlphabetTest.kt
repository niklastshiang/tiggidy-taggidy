package ng.tshia.tiggidytaggidy.shell.list

import java.util.Locale
import kotlin.random.Random
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The order of A–Z and its letters (SPEC-long-list 10 and 11). */
@RunWith(RobolectricTestRunner::class)
class AlphabetTest {
    private var ids = 0

    private fun song(artist: String?, title: String?, file: String = "file.mp3") =
        TestRows.bare(++ids).copy(artist = artist, title = title, displayName = file)

    private fun name(song: IndexedSong) =
        listOfNotNull(song.artist, song.title ?: song.displayName).joinToString(" - ")

    private fun order(vararg songs: IndexedSong) =
        alphabetical(songs.toList()) { it }.map { (letter, song) -> "$letter ${name(song)}" }

    @Test
    fun byArtistThenTitleWhateverTheCase() {
        assertEquals(
            listOf("A abba - B", "A ABBA - Waterloo", "A abba - Z", "B Blur - A"),
            order(
                song("Blur", "A"),
                song("abba", "Z"),
                song("ABBA", "Waterloo"),
                song("abba", "B"),
            ),
        )
    }

    @Test
    fun aSongWithoutAnArtistStandsWhereItsTitleOrFileNameDoes() {
        assertEquals(
            listOf("A Angel", "B Blur - Z", "T track07.mp3", "Z  - Zoo"),
            order(
                song(null, null, "track07.mp3"),
                song(" ", "Zoo").copy(artist = ""),
                song("Blur", "Z"),
                song(null, "Angel"),
            ),
        )
    }

    @Test
    fun anUmlautStandsNextToItsLetterAlsoOnASwedishPhone() {
        val before = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("sv-SE"))
        try {
            assertEquals(
                listOf("A Abba - x", "A Ärzte - x", "A Azad - x", "O Öz - x", "Z ZZ Top - x"),
                order(
                    song("ZZ Top", "x"),
                    song("Öz", "x"),
                    song("Azad", "x"),
                    song("Ärzte", "x"),
                    song("Abba", "x"),
                ),
            )
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun theIsNotSkipped() {
        assertEquals(
            listOf("B Beck - x", "T The Beatles - x"),
            order(song("The Beatles", "x"), song("Beck", "x")),
        )
    }

    @Test
    fun digitsSignsAndOtherScriptsStandTogetherAtTheEndAfterTheCyrillicLetters() {
        val letters =
            order(
                    song("宇多田ヒカル", "x"),
                    song("50 Cent", "x"),
                    song("Zedd", "x"),
                    song("!!!", "x"),
                    song("Кино", "x"),
                )
                .map { it.first() }
        assertEquals(listOf('Z', 'К', '#', '#', '#'), letters)
    }

    @Test
    fun anAccentCountsAsItsLetter() {
        for ((text, letter) in
            listOf(
                "Émilie" to 'E',
                "ßa" to 'S',
                "Ørsted" to 'O',
                "Łona" to 'L',
                "İz" to 'I',
                "E\u0301milie" to 'E',
                "(What's the Story)" to '#',
                "" to '#',
                "їжак" to 'Ї',
                "И\u0306орж" to 'Й',
                "Ёлка" to 'Е',
                "Ґанок" to 'Ґ',
                "Αλφα" to '#',
            )) {
            assertEquals(text, letter, letterOf(text))
        }
    }

    @Test
    fun theUkrainianLettersStandInTheOrderOfTheirAlphabet() {
        val alphabet = "АБВГҐДЕЄЖЗИІЇЙКЛМНОПРСТУФХЦЧШЩЬЮЯ"
        val songs = alphabet.map { song("${it}а", "x") }.shuffled(Random(3))
        assertEquals(alphabet, alphabetical(songs) { it }.map { it.first }.joinToString(""))
    }

    @Test
    fun everySongIsThereOnceAndALetterIsOneRun() {
        val random = Random(11)
        val latin = listOf("Ä", "a", "Đ", "ð", "þ", "Œ", "z", "ı", "I", "É")
        val some = latin + listOf(null, "", "9", "ж", "й", "и", "Ї", "ё", "ґ")
        repeat(100) {
            val songs = List(30) { song(some.random(random), some.random(random)) }
            val sorted = alphabetical(songs) { it }
            assertEquals(songs.toSet(), sorted.map { it.second }.toSet())
            assertEquals(songs.size, sorted.size)
            val runs =
                sorted.map { it.first }.filterIndexed { i, c -> i == 0 || sorted[i - 1].first != c }
            assertEquals(runs.distinct(), runs)
            // The order does not depend on the one before.
            assertEquals(sorted, alphabetical(songs.shuffled(random)) { it })
        }
    }
}
