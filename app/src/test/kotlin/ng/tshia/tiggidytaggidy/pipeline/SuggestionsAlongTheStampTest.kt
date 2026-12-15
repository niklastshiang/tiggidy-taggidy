package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SafetyRow
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.goneFollow
import ng.tshia.tiggidytaggidy.shell.owner.memoriesFollow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * What waits as a suggestion, and the owner's noes, along every path that moves or ends a file's
 * stamp (SPEC-suggestions 9 and 11 to 13; CLAUDE.md, "Memories"). Everyone who can hold the stamp
 * of a song at the same time is here: the job and the service (through the gate, in both modes),
 * the owner's change, the undo, the settling of a write that did not end, the putting back of a
 * copy, a change from outside, Retry (in `SongRetryTest`) and a song that is gone. The rule over
 * all of them: a change touches only the rows of the stamp its caller holds, and nothing is deleted
 * on the word of a stamp that may be behind.
 */
@RunWith(RobolectricTestRunner::class)
class SuggestionsAlongTheStampTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val suggestions by lazy { Suggestions(db, File(context.filesDir, "suggestions")) }
    private val declined = Declined(db)
    private val song = Song(TestRows.uri(1), "Music/", "a.mp3", "audio/mpeg", 1, 1)
    private val uri: Uri = TestRows.uri(1)
    private val s1 = FileStamp(10, 20, 30)
    private val s2 = FileStamp(11, 21, 31)
    private val s3 = FileStamp(12, 22, 32)

    @After fun tearDown() = db.close()

    private fun suggest(item: SuggestionItem, at: FileStamp, of: Uri = uri) =
        suggestions.put(Suggestion(of, at, item, SuggestionKind.DIFFERS, "x", "y", null, false))

    private fun noes() {
        declined.decline(uri, SuggestionItem.ALBUM, "Other", "Old")
    }

    private fun assertNoesStand() = assertTrue(declined.holds(uri, SuggestionItem.ALBUM, "Old"))

    private fun at(stamp: FileStamp) = suggestions.of(uri, stamp).map { it.item }.toSet()

    private var nowStamp = s1
    private var result = WriteResult.WRITTEN
    private var after: FileStamp? = s2

    private val library =
        object : Library {
            override fun openForReading(song: Song): OpenedSong =
                OpenedSong(
                    song,
                    ParcelFileDescriptor.open(
                        folder.newFile(),
                        ParcelFileDescriptor.MODE_READ_ONLY,
                    ),
                    nowStamp,
                )

            override suspend fun write(batch: List<SongResult>) =
                WriteOutcome(
                    batch.associate { it.song.uri to result },
                    after = batch.mapNotNull { r -> after?.let { r.song.uri to it } }.toMap(),
                )
        }

    private var mode = WriteMode.AUTOMATIC

    private fun gate() =
        GatedLibrary(library, { mode }, SuggestionPlans(suggestions, declined) { null })

    private fun write(stamp: FileStamp) = runBlocking {
        gate()
            .write(
                listOf(
                    SongResult(
                        song,
                        stamp,
                        { error("no edit runs here") },
                        basic = BasicTags(null, null, "Album", null, null),
                    ),
                ),
            )
    }

    @Test
    fun theJobsAndTheServicesWriteMovesWhatWaitsAndNothingElse() {
        suggest(SuggestionItem.GENRE, s1)
        suggest(SuggestionItem.MOOD, s3)
        noes()
        write(s1)
        assertEquals(setOf(SuggestionItem.GENRE), at(s2))
        assertEquals(setOf(SuggestionItem.MOOD), at(s3))
        assertEquals(emptySet<SuggestionItem>(), at(s1))
        assertNoesStand()
    }

    @Test
    fun theCopyThatWentBackAfterAFailedCheckMovesItToo() {
        suggest(SuggestionItem.GENRE, s1)
        noes()
        result = WriteResult.FAILED
        write(s1)
        assertEquals(setOf(SuggestionItem.GENRE), at(s2))
        assertNoesStand()
    }

    @Test
    fun aWriteThatCouldNotBeBegunLeavesTheRowsAlone() {
        suggest(SuggestionItem.GENRE, s1)
        result = WriteResult.NO_ROOM
        after = null
        write(s1)
        assertEquals(setOf(SuggestionItem.GENRE), at(s1))
    }

    @Test
    fun aFileChangedFromOutsideTakesTheCallersRowsAndNotAnotherStampsInBothModes() {
        for (m in WriteMode.entries) {
            mode = m
            suggest(SuggestionItem.GENRE, s1)
            suggest(SuggestionItem.MOOD, s3)
            noes()
            result = WriteResult.CHANGED
            after = null
            // The automatic mode learns it from the library, the manual mode from the file's stamp.
            nowStamp = s2
            write(s1)
            assertEquals("$m", emptySet<SuggestionItem>(), at(s1))
            assertEquals("$m", setOf(SuggestionItem.MOOD), at(s3))
            assertNoesStand()
            suggestions.removeAll(uri, s3)
        }
    }

    @Test
    fun aCallerWhoseStampIsBehindDeletesNothingOfTheNewerStamp() {
        // The service moved the rows to s2 while the job still holds s1: the job's write is told
        // "changed", and what it speaks for (s1) holds nothing, so s2's rows stay, in both modes.
        for (m in WriteMode.entries) {
            mode = m
            suggest(SuggestionItem.GENRE, s2)
            result = WriteResult.CHANGED
            after = null
            nowStamp = s2
            write(s1)
            assertEquals("$m", setOf(SuggestionItem.GENRE), at(s2))
            suggestions.removeAll(uri, s2)
        }
    }

    @Test
    fun theOwnersChangeAndTheSettlingOfAnInterruptedWriteMoveTheRowsAndTheNoesStand() {
        suggest(SuggestionItem.GENRE, s1)
        suggest(SuggestionItem.BPM, s3)
        noes()
        memoriesFollow(db)(uri, s1, s2)
        assertEquals(setOf(SuggestionItem.GENRE), at(s2))
        assertEquals(setOf(SuggestionItem.BPM), at(s3))
        // A write the process died in, settled by the next start: the file has s3 now.
        SongQueue(db).enqueue("external_primary", listOf(song), 1)
        settledFollow(db)(SafetyRow(1, uri, "copy", s2, "writing"), s3)
        assertEquals(setOf(SuggestionItem.GENRE, SuggestionItem.BPM), at(s3))
        assertEquals(emptySet<SuggestionItem>(), at(s2))
        assertNoesStand()
    }

    @Test
    fun anUndoMovesEveryWaitingRowAlongAndLosesNone() {
        // A genre waits; the owner swipes a cover and takes it back: the genre is still there.
        suggest(SuggestionItem.GENRE, s2)
        suggest(SuggestionItem.LYRICS, s2)
        suggest(SuggestionItem.BPM, s3)
        noes()
        undoFollow(db)(uri, s2, s1)
        assertEquals(setOf(SuggestionItem.GENRE, SuggestionItem.LYRICS), at(s1))
        assertEquals(emptySet<SuggestionItem>(), at(s2))
        assertEquals(setOf(SuggestionItem.BPM), at(s3))
        assertNoesStand()
    }

    @Test
    fun aSongThatIsGoneTakesItsSuggestionsAndNoesAndNoOthers() {
        val other = TestRows.uri(2)
        suggest(SuggestionItem.GENRE, s1)
        suggest(SuggestionItem.GENRE, s1, other)
        noes()
        declined.decline(other, SuggestionItem.ALBUM, null, "")
        // Only out of the scope, the file still exists: the owner's noes and the rows stay.
        goneFollow(context, db)(uri, false)
        assertEquals(setOf(SuggestionItem.GENRE), at(s1))
        assertNoesStand()
        goneFollow(context, db)(uri, true)
        assertEquals(emptySet<SuggestionItem>(), at(s1))
        assertTrue(!declined.holds(uri, SuggestionItem.ALBUM, null))
        assertEquals(1, suggestions.all(other).size)
        assertTrue(declined.holds(other, SuggestionItem.ALBUM, null))
    }
}
