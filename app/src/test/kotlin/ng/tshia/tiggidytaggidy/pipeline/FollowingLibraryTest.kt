package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The alignment service's write takes the memories along (SPEC-identify 8, SPEC-cover 11). */
@RunWith(RobolectricTestRunner::class)
class FollowingLibraryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val covers = CoverMemory(db)
    private val song = Song(TestRows.uri(1), "Music/", "a.mp3", "audio/mpeg", 1, 1)
    private val before = FileStamp(1_000, 1, 1)
    private val after = FileStamp(1_200, 2, 2)
    private var answer = WriteOutcome(mapOf(song.uri to WriteResult.WRITTEN))

    private val inner =
        object : Library {
            override fun openForReading(song: Song): OpenedSong = error("not read here")

            override suspend fun write(batch: List<SongResult>) = answer
        }

    private fun write(): WriteOutcome = runBlocking {
        FollowingLibrary(inner, covers::follow).write(listOf(SongResult(song, before, {})))
    }

    private fun remembered(stamp: FileStamp) = covers.recall(song.uri, stamp)

    @After fun tearDown() = db.close()

    @Test
    fun aCoverTheOwnerChoseIsStillTheirsAfterTheSongWasAligned() {
        covers.remember(song.uri, before, CoverRecalled.KeptByOwner)
        answer = answer.copy(after = mapOf<Uri, FileStamp>(song.uri to after))
        assertEquals(answer, write())
        assertEquals(CoverRecalled.KeptByOwner, remembered(after))
    }

    @Test
    fun aFailedWriteMovesThemTooBecauseTheCopyThatWentBackHasANewStamp() {
        covers.remember(song.uri, before, CoverRecalled.KeptByOwner)
        answer =
            WriteOutcome(mapOf(song.uri to WriteResult.FAILED), after = mapOf(song.uri to after))
        assertEquals(answer, write())
        assertEquals(CoverRecalled.KeptByOwner, remembered(after))
        assertEquals(CoverRecalled.New, remembered(before))
    }

    @Test
    fun withoutAStampAfterTheWriteTheMemoryStaysWhereItIs() {
        covers.remember(song.uri, before, CoverRecalled.KeptByOwner)
        assertEquals(answer, write())
        assertEquals(CoverRecalled.KeptByOwner, remembered(before))
    }
}
