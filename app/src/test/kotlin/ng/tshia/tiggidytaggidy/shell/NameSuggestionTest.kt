package ng.tshia.tiggidytaggidy.shell

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Suggestion
import ng.tshia.tiggidytaggidy.core.SuggestionKind
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind as LibraryKind
import ng.tshia.tiggidytaggidy.library.WaitingRow
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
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
    private val waiting = mutableListOf<WaitingRow>()
    private val wrong = WrongNames { waiting }

    private fun row(
        song: IndexedSong,
        item: SuggestionItem = SuggestionItem.NAME,
        kind: LibraryKind = LibraryKind.DIFFERS,
        stamp: FileStamp = song.stamp,
    ) = WaitingRow(song.uri, stamp, item, kind, "{}")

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
    fun theSongsThatMayHaveAWrongNameAreThoseWithANameThatDiffersWaiting() {
        val songs = (1..6).map(::song)
        waiting += row(songs[0])
        // A name the app only tidies up is no wrong name.
        waiting += row(songs[1], kind = LibraryKind.MENDS)
        // Another item that differs.
        waiting += row(songs[2], item = SuggestionItem.YEAR)
        // A row of a stamp the file no longer has.
        waiting += row(songs[3], stamp = songs[3].stamp.copy(size = 7))
        // A song the index no longer has.
        waiting +=
            WaitingRow(
                TestRows.uri(99),
                songs[0].stamp,
                SuggestionItem.NAME,
                LibraryKind.DIFFERS,
                "{}",
            )
        assertEquals(setOf(songs[0].uri), wrong.of(songs))
    }

    @Test
    fun aSongStopsCountingWhenItsRowIsAnsweredOrGone() {
        val songs = (1..2).map(::song)
        waiting += row(songs[0])
        waiting += row(songs[1])
        assertEquals(setOf(songs[0].uri, songs[1].uri), wrong.of(songs))
        // Accepted, or a no: the row is consumed, and the line follows at once.
        waiting.removeAt(0)
        assertEquals(setOf(songs[1].uri), wrong.of(songs))
    }
}
