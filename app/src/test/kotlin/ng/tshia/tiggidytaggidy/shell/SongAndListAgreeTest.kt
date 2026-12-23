package ng.tshia.tiggidytaggidy.shell

import android.content.Context
import java.io.File
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WaitingKind
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.list.ListInput
import ng.tshia.tiggidytaggidy.shell.list.ListStateBuilder
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.song.SongStateBuilder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Review fix F6 (SPEC-standings): one truth for "meets the bar". The list's row and the song view
 * are built over the same real stores and the same switches, and say the same: a fill or a mend
 * that waits makes the song miss the bar in both, whether or not a no is on the song, and a cover
 * row the switches do not want makes it miss nothing in either.
 */
@RunWith(RobolectricTestRunner::class)
class SongAndListAgreeTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }
    private val declined = Declined(db)
    private val berlin = ZoneId.of("Europe/Berlin")
    private val clock =
        Clock.fixed(LocalDateTime.of(2026, 12, 2, 12, 0).atZone(berlin).toInstant(), berlin)

    @After fun tearDown() = db.close()

    private fun suggest(row: IndexedSong, item: SuggestionItem, kind: SuggestionKind) {
        // The list reads what waits for a song of the index that the queue knows.
        ng.tshia.tiggidytaggidy.shell.index.SongIndex(db).put(row)
        ng.tshia.tiggidytaggidy.library
            .SongQueue(db)
            .enqueue("v", listOf(Song(row.uri, "Music/", row.displayName, "audio/flac", 1, 1)), 1)
        suggestions.put(
            Suggestion(row.uri, row.stamp, item, kind, null, "x", null, true),
            cover = if (item == SuggestionItem.COVER) byteArrayOf(1) else null,
        )
    }

    private fun settings(fill: Boolean, improve: Boolean) =
        SettingsSnapshot(writeMode = WriteMode.MANUAL, coverFill = fill, coverImprove = improve)

    private fun listSays(row: IndexedSong, settings: SettingsSnapshot): Boolean {
        val input =
            ListInput(
                listOf(row),
                emptySet(),
                settings,
                emptyList(),
                null,
                onlyMissing = false,
                existingFolded = false,
                answers = Answers(suggestions.waitingKinds(), declined.all()),
            )
        val state = ListStateBuilder({ _, _ -> Memory.New }, clock) { _, _ -> false }.build(input)
        return state.newSongs.flatMap { it.rows }.single().meetsBar
    }

    private fun songSays(row: IndexedSong, settings: SettingsSnapshot): Boolean =
        SongStateBuilder(
                declined = declined::of,
                waiting = { song ->
                    suggestions.of(song.uri, song.stamp).map {
                        WaitingKind(it.uri, it.stamp, it.item, it.kind)
                    }
                },
            ) { _, _ ->
                Memory.New
            }
            .build(
                row,
                Song(row.uri, "Music/", row.displayName, "audio/flac", 1, 1),
                false,
                settings,
            )
            .meetsBar

    private fun agree(row: IndexedSong, fill: Boolean, improve: Boolean): Boolean {
        val s = settings(fill, improve)
        val list = listSays(row, s)
        assertEquals("$fill/$improve", list, songSays(row, s))
        return list
    }

    @Test
    fun aMendThatWaitsMakesBothSayTheSongMissesTheBar() {
        val row = TestRows.complete(1)
        suggest(row, SuggestionItem.NAME, SuggestionKind.MENDS)
        assertFalse(agree(row, fill = true, improve = true))
    }

    @Test
    fun aMendThatWaitsAndANoOnAnotherItemStillMakeBothSayTheSongMissesTheBar() {
        val row = TestRows.complete(1).copy(album = null)
        declined.decline(row.uri, SuggestionItem.ALBUM, null, "")
        suggest(row, SuggestionItem.NAME, SuggestionKind.MENDS)
        assertFalse(agree(row, fill = true, improve = true))
    }

    @Test
    fun aCoverRowAgreesInAllFourPairsOfSwitches() {
        val mended = TestRows.complete(1)
        suggest(mended, SuggestionItem.COVER, SuggestionKind.MENDS)
        for (fill in listOf(true, false)) {
            for (improve in listOf(true, false)) {
                // A mend waits only for the owner who wants covers improved.
                assertEquals("$fill/$improve", !improve, agree(mended, fill, improve))
            }
        }
    }
}
