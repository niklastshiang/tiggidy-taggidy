package ng.tshia.tiggidytaggidy.shell

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Suggestion
import ng.tshia.tiggidytaggidy.core.SuggestionKind
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Which songs have a name to suggest (SPEC-names 8 and 9). */
@RunWith(RobolectricTestRunner::class)
class NameSuggestionTest {
    private fun song(id: Int) = TestRows.complete(id).copy(title = "Band", artist = "Song")

    private val suggestion = Suggestion("Song", "Band", SuggestionKind.SWAPPED)
    private val suggested = Recalled.NotFound(1u, 20_000, suggestion)
    private val heard =
        Recalled.Found(Identity("r", "Song", "Band", null, Via.FINGERPRINT, emptyList()))
    private val keptNames = mutableSetOf<Triple<Uri, String, String>>()
    private val kept = { uri: Uri, title: String, artist: String ->
        Triple(uri, title, artist) in keptNames
    }
    private val remembered = mutableMapOf<Uri, Pair<FileStamp, Recalled>>()
    private val wrong = WrongNames({ remembered }, kept)

    @Test
    fun aSongIsOfferedTheNameRememberedForIt() {
        assertEquals(suggestion, suggestionFor(song(1), suggested, kept))
        assertEquals(
            Suggestion("Song", "Band", SuggestionKind.HEARD),
            suggestionFor(song(1), heard, kept),
        )
        assertNull(suggestionFor(song(1), Recalled.NotFound(1u, 20_000), kept))
        assertNull(suggestionFor(song(1), Recalled.New, kept))
    }

    @Test
    fun aKeptNameAndAFileThatCannotBeWrittenAreOfferedNone() {
        keptNames += Triple(song(1).uri, "Band", "Song")
        assertNull(suggestionFor(song(1), suggested, kept))
        val other = song(2).let { it.copy(file = it.file.copy(codec = Codec.OTHER)) }
        assertNull(suggestionFor(other, suggested, kept))
    }

    @Test
    fun theSongsThatMayHaveAWrongNameAreThoseWithANameToSuggest() {
        val songs = (1..6).map(::song)
        remembered[songs[0].uri] = songs[0].stamp to suggested
        remembered[songs[1].uri] = songs[1].stamp to heard
        // The file changed since: what is remembered is not of this file.
        remembered[songs[2].uri] = songs[2].stamp.copy(size = 7) to suggested
        // The owner kept the name.
        remembered[songs[3].uri] = songs[3].stamp to suggested
        keptNames += Triple(songs[3].uri, "Band", "Song")
        // Heard under the name its tags have.
        val same = songs[4].copy(title = "song", artist = "BAND")
        remembered[same.uri] = same.stamp to heard
        // A song the index no longer has.
        remembered[TestRows.uri(99)] = songs[0].stamp to suggested
        val all = songs.take(4) + same + songs[5]
        assertEquals(setOf(songs[0].uri, songs[1].uri), wrong.of(all))
    }
}
