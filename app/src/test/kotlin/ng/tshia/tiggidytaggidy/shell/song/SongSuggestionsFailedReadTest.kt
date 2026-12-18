package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A build of the song view whose reading of the card's rows fails (identify-17 review): the card
 * and the state a screen draws are of the same file, so a failed reading never leaves the lines of
 * another file beside the new state. The lines of the very file stay (they are still true).
 */
@RunWith(RobolectricTestRunner::class)
class SongSuggestionsFailedReadTest {
    private val job = SupervisorJob()
    private var row: IndexedSong = TestRows.complete(1).copy(title = "Old Title")
    private val entry
        get() = Song(row.uri, "Music/", row.displayName, "audio/flac", 1L, 1L)

    private val waiting = mutableListOf<Suggestion>()
    @Volatile private var failing = false

    @After fun tearDown() = runBlocking { job.cancelAndJoin() }

    private val controller by lazy {
        SongController(
            scope = CoroutineScope(Dispatchers.Unconfined + job),
            io = Dispatchers.IO,
            uri = row.uri,
            sources = SongSources({ row }, { entry }, { false }, { SettingsSnapshot() }),
            builder = SongStateBuilder { _: Uri, _: FileStamp -> Memory.New },
            covers =
                object : CoverSource {
                    override suspend fun cover(song: Song) = null
                },
            decode = { _, _ -> ImageBitmap(1, 1) },
            retry = {},
            desk =
                SuggestionDesk(
                    rows = { _, stamp ->
                        check(!failing) { "the database is busy" }
                        waiting.filter { it.stamp == stamp }
                    },
                    keyOf = { it.after },
                    picture = { null },
                    accept = { _, _, _ -> error("not tapped") },
                    declineAll = { _, _, _ -> error("not tapped") },
                ),
        )
    }

    private fun <T> waitFor(what: () -> Flow<T>, until: (T) -> Boolean) = runBlocking {
        withTimeout(60_000) { what().first(until) }
    }

    private fun genre(stamp: FileStamp) =
        Suggestion(
            row.uri,
            stamp,
            SuggestionItem.GENRE,
            SuggestionKind.FILLS,
            null,
            """["Hardstyle"]""",
            "musicbrainz",
            true,
        )

    /** The view shows "Old Title" with one line, for the file as it is. */
    private fun opened() {
        waiting += genre(row.stamp)
        controller.show(1080)
        waitFor({ controller.suggestions }) { it != null && it.lines.isNotEmpty() }
        waitFor({ controller.state }) { it?.heading == "Old Title" }
    }

    @Test
    fun theLinesOfAnotherFileNeverStandBesideTheNewState() {
        opened()
        // The file was written: another stamp, another title; the reading of its rows fails.
        failing = true
        row = row.copy(title = "New Title", stamp = row.stamp.copy(generationModified = 43))
        controller.show(1080)
        waitFor({ controller.state }) { it?.heading == "New Title" }
        assertEquals(
            emptyList<SuggestionItem>(),
            controller.suggestions.value?.lines?.map { it.item }.orEmpty(),
        )
    }

    @Test
    fun theLinesOfTheSameFileStayWhenAReadingFails() {
        opened()
        failing = true
        row = row.copy(title = "Same File Again")
        controller.show(1080)
        waitFor({ controller.state }) { it?.heading == "Same File Again" }
        assertEquals(
            listOf(SuggestionItem.GENRE),
            controller.suggestions.value!!.lines.map { it.item },
        )
    }

    @Test
    fun theOwnersChangesAreJudgedAgainAgainstTheNewStateWhenAReadingFails() {
        opened()
        controller.setTempo(TempoChoice(240))
        assertEquals(true, controller.suggestions.value?.ownChanges)
        // The file now has the very tempo the owner chose: nothing of his is left to write.
        failing = true
        row = row.copy(bpm = 240u)
        controller.show(1080)
        waitFor({ controller.state }) { it?.tags?.bpm == 240 }
        // The state is shown before the owner's changes are judged against it (the controller
        // does both in one step, in that order): wait for the card's end, not the state's.
        waitFor({ controller.suggestions }) { it?.ownChanges == false }
        assertEquals(false, controller.suggestions.value?.ownChanges)
    }

    @Test
    fun theNextBuildReadsAgainAndTheCardGoesWithTheNewState() {
        opened()
        failing = true
        val next = row.stamp.copy(generationModified = 43)
        row = row.copy(title = "New Title", stamp = next)
        controller.show(1080)
        waitFor({ controller.state }) { it?.heading == "New Title" }
        failing = false
        waiting.clear()
        waiting += genre(next).copy(after = """["Trance"]""")
        controller.show(1080)
        val card =
            waitFor({ controller.suggestions }) {
                it != null && it.stamp == next && it.lines.isNotEmpty()
            }
        assertEquals(next, card!!.stamp)
        assertNull(controller.suggestions.value?.note)
    }
}
