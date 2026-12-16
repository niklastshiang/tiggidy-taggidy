package ng.tshia.tiggidytaggidy.shell

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Suggestion
import ng.tshia.tiggidytaggidy.core.SuggestionKind
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.identify.Recalled
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Which name a song is offered (SPEC-names 8); the list's count is `BarStandingBatchTest`. */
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
}
