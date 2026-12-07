package ng.tshia.tiggidytaggidy.shell.list

import kotlin.random.Random
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the search finds (SPEC-long-list 1 and 2). */
@RunWith(RobolectricTestRunner::class)
class SongSearchTest {
    private fun song(
        id: Int,
        title: String?,
        artist: String? = null,
        album: String? = null,
        file: String = "file$id.mp3",
    ) =
        ListedSong(
            row(id, title ?: file, artist),
            searchedText(
                TestRows.bare(id)
                    .copy(title = title, artist = artist, album = album, displayName = file),
            ),
        )

    private val songs =
        listOf(
            song(1, "Numb", "Linkin Park", "Meteora"),
            song(2, "Park Life", "Someone"),
            song(3, "Halo", "Beyoncé"),
            song(4, "Für Elise", "Straße"),
            song(5, null, null, file = "track07_final.mp3"),
            song(6, "  ", null, file = "blank title.mp3"),
        )

    private fun hits(typed: String) =
        songs.matching(typed)?.map { it.uri.lastPathSegment!!.toInt() }

    @Test
    fun everyWordMustOccurInOneOfTheFieldsInAnyOrder() {
        assertEquals(listOf(1), hits("park numb"))
        assertEquals(listOf(1, 2), hits("park"))
        assertEquals(listOf(1), hits("linkin meteora"))
        assertEquals(emptyList<Int>(), hits("park halo"))
    }

    @Test
    fun aWordIsFoundInsideAnother() {
        assertEquals(listOf(1), hits("inki"))
    }

    @Test
    fun aWordDoesNotReachAcrossTwoFields() {
        // "Numb" and "Linkin Park" stand next to each other in what is searched.
        assertEquals(emptyList<Int>(), hits("numblinkin"))
    }

    @Test
    fun caseAndAccentsDoNotMatter() {
        assertEquals(listOf(3), hits("beyonce"))
        assertEquals(listOf(3), hits("BEYONCÉ"))
        assertEquals(listOf(4), hits("fur"))
        assertEquals(listOf(4), hits("für"))
        // An accent typed as a sign of its own.
        assertEquals(listOf(4), hits("für"))
    }

    @Test
    fun sharpSIsSs() {
        assertEquals(listOf(4), hits("strasse"))
        assertEquals(listOf(4), hits("straße"))
        assertEquals(listOf(4), hits("STRAẞE"))
    }

    @Test
    fun theFileNameIsSearchedOnlyWithoutATitle() {
        assertEquals(listOf(5), hits("track07"))
        assertEquals(listOf(6), hits("blank"))
        assertEquals(emptyList<Int>(), hits("file1"))
    }

    @Test
    fun withoutAWordNothingIsSearchedFor() {
        assertNull(hits(""))
        assertNull(hits("  \t "))
        // An accent alone is no word either.
        assertNull(hits("́"))
    }

    @Test
    fun lettersWithoutAnAccentOfTheirOwnAreTheirPlainOnes() {
        assertEquals("mo", foldForSearch("MØ"))
        assertEquals("lodz", foldForSearch("Łódź"))
        assertEquals("dorde", foldForSearch("Đorđe"))
        assertEquals("aeoe", foldForSearch("ÆŒ"))
        assertEquals("οδοσ", foldForSearch("ΟΔΟΣ"))
        assertEquals("οδοσ", foldForSearch("οδος"))
    }

    @Test
    fun theTurkishIsAreOneI() {
        for (i in listOf("i", "I", "ı", "İ")) assertEquals("i", foldForSearch(i))
    }

    @Test
    fun everyApostropheIsTheKeyboards() {
        for (a in "’‘´`ʼ'") assertEquals("don't", foldForSearch("Don${a}t"))
    }

    @Test
    fun theHitsKeepTheOrderOfTheSongsAndEachIsThereOnce() {
        val random = Random(7)
        val words = listOf("Über", "park", "ß", "Numb", "é", "a")
        repeat(200) {
            val some =
                List(8) { id ->
                    song(
                        id,
                        List(2) { words.random(random) }.joinToString(" "),
                        words.random(random),
                    )
                }
            val typed = words.random(random)
            val found = some.matching(typed)!!
            assertEquals(some.map { it.row }.filter { it in found }, found)
            assertTrue(found.size == found.distinct().size)
            // A song is always found by a whole word of its own title.
            for (song in some) {
                assertTrue(song.row in some.matching(song.row.title.substringBefore(' '))!!)
            }
        }
    }
}
