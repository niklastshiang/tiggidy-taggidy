package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * What a write brings along inside the transaction of its undo step (`SongResult.alongsideStep`,
 * SPEC-suggestions, library-30): it is true if and only if the step is kept, so that no death
 * between "the step is kept" and "the suggestions are consumed" can exist.
 */
@RunWith(RobolectricTestRunner::class)
class AlongsideTheStepTest {
    private val context = RuntimeEnvironment.getApplication()
    private val dir = Files.createTempDirectory("tiggidy-alongside").toFile()
    private val db = QueueDatabase(context, null)
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val song = Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)
    private val lines = listOf(TimedLine(1_000u, "one"), TimedLine(2_550u, "two"))
    private val file = File(dir, "a.mp3").also { it.writeBytes(silentMp3Bytes()) }
    private val before = file.readBytes()
    private val files = ContentFiles(mutableMapOf(uri to file))
    private val stamp = checkNotNull(files.stamp(uri))
    private var undoRoom = Long.MAX_VALUE
    private val parts = UndoParts(File(dir, "undo")) { undoRoom }
    private val steps = UndoSteps(db)
    private val suggestions = Suggestions(db, File(dir, "suggestions"))
    private val waiting =
        Suggestion(uri, stamp, SuggestionItem.GENRE, SuggestionKind.FILLS, null, "[]", null, true)

    @After
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    private fun library() =
        MediaLibrary(
            files,
            { _, _ -> },
            WriteGuard(
                SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE },
                SafetyRows(db),
                ::inspectWithCore,
                undo = UndoStore(parts, steps),
            ),
            settle = {},
            pause = {},
        )

    private fun write(
        checked: List<TimedLine> = lines,
        alongside: ((android.database.sqlite.SQLiteDatabase) -> Unit)?,
    ) = runBlocking {
        library()
            .write(
                listOf(
                    SongResult(
                        song,
                        stamp,
                        syncedLyricsEdit(lines),
                        lyrics = checked,
                        alongsideStep = alongside,
                    ),
                ),
            )
            .results
            .getValue(uri)
    }

    private val consume: (android.database.sqlite.SQLiteDatabase) -> Unit = {
        Suggestions.consumeIn(it, uri, stamp, listOf(waiting))
        Declined.declineIn(it, uri, SuggestionItem.MOOD, "x", "")
    }

    private fun nothingLeftBehind() {
        assertEquals(emptyList<UndoStep>(), steps.all())
        assertEquals(emptyList<String>(), parts.names())
        assertEquals(emptyList<SafetyRow>(), SafetyRows(db).writing())
        assertEquals(emptyList<String>(), File(dir, "safety").list().orEmpty().toList())
    }

    @Test
    fun aKeptStepAndWhatComesWithItAreOneThing() {
        suggestions.put(waiting)
        assertEquals(WriteResult.WRITTEN, write(alongside = consume))
        assertNotNull(steps.newest(uri))
        // The suggestion was consumed, and the no given, in that transaction.
        assertEquals(emptyList<Suggestion>(), suggestions.all(uri))
        assertTrue(Declined(db).isDeclined(uri, SuggestionItem.MOOD, "x", ""))
    }

    @Test
    fun aWriteThatIsPutBackAfterAFailedCheckRunsNothingOfIt() {
        suggestions.put(waiting)
        assertEquals(
            WriteResult.FAILED,
            write(checked = listOf(TimedLine(1u, "not written")), alongside = consume),
        )
        assertArrayEquals(before, file.readBytes())
        assertEquals(listOf(waiting), suggestions.all(uri))
        assertTrue(!Declined(db).isDeclined(uri, SuggestionItem.MOOD, "x", ""))
        nothingLeftBehind()
    }

    @Test
    fun withoutRoomForTheStepNothingIsWrittenAndNothingIsConsumed() {
        suggestions.put(waiting)
        undoRoom = 0
        assertEquals(WriteResult.NO_ROOM, write(alongside = consume))
        assertArrayEquals(before, file.readBytes())
        assertEquals(listOf(waiting), suggestions.all(uri))
        nothingLeftBehind()
    }

    @Test
    fun whatComesWithTheStepFailingTakesTheStepAndTheWriteBackWithIt() {
        suggestions.put(waiting)
        val result =
            write(
                alongside = {
                    consume(it)
                    throw IllegalStateException("the database")
                },
            )
        assertEquals(WriteResult.NO_ROOM, result)
        // Rolled back whole: the rows are there, the no is not, no step, the file as it was.
        assertArrayEquals(before, file.readBytes())
        assertEquals(listOf(waiting), suggestions.all(uri))
        assertTrue(!Declined(db).isDeclined(uri, SuggestionItem.MOOD, "x", ""))
        assertNull(steps.newest(uri))
        nothingLeftBehind()
    }

    @Test
    fun aRowThatIsNotTheOneThatWasReadIsNotConsumed() {
        // A newer find for the item came between the read and the write: it stays.
        val newer = waiting.copy(after = "[\"x\"]")
        suggestions.put(newer)
        assertEquals(WriteResult.WRITTEN, write(alongside = consume))
        assertEquals(listOf(newer), suggestions.all(uri))
    }

    // ----- a kind of file whose tags the core does not write: the .lrc alone -----------------

    /** The files with a .lrc that exists in memory, as the media store keeps it. */
    private class LrcFiles(private val inner: ContentFiles) : MediaFiles by inner {
        var text: String? = null
        var foreign = false
        private val lrcUri = Uri.parse("content://media/external/file/9")

        override fun findLrc(placement: LrcPlacement): LrcFile? = text?.let {
            LrcFile(lrcUri, !foreign)
        }

        override fun createLrc(placement: LrcPlacement, text: String): Uri? {
            this.text = text
            return lrcUri
        }

        override fun updateLrc(uri: Uri, text: String) {
            this.text = text
        }

        override fun readLrc(uri: Uri): String? = text

        override fun deleteLrc(uri: Uri) {
            text = null
        }
    }

    private val garbage = ng.tshia.tiggidytaggidy.minimalWavBytes()

    private fun lrcOnly(
        files: LrcFiles,
        garbageFile: File,
        alongside: ((android.database.sqlite.SQLiteDatabase) -> Unit)?,
    ): WriteOutcome = runBlocking {
        val at = checkNotNull(files.stamp(uri))
        MediaLibrary(
                files,
                { _, _ -> },
                WriteGuard(
                    SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE },
                    SafetyRows(db),
                    ::inspectWithCore,
                    undo = UndoStore(parts, steps),
                ),
                settle = {},
                pause = {},
            )
            .write(
                listOf(
                    SongResult(
                        song,
                        at,
                        syncedLyricsEdit(lines),
                        lrc = "[00:01.00]one",
                        lyrics = lines,
                        alongsideLrcOnly = alongside,
                    ),
                ),
            )
    }

    private fun garbageWorld(): Pair<LrcFiles, File> {
        val bad = File(dir, "bad.bin").also { it.writeBytes(garbage) }
        return LrcFiles(ContentFiles(mutableMapOf(uri to bad))) to bad
    }

    @Test
    fun anLrcAloneAndWhatComesWithItsStepAreOneThing() {
        suggestions.put(waiting)
        val (files, bad) = garbageWorld()
        val outcome = lrcOnly(files, bad, consume)
        assertEquals(WriteResult.UNSUPPORTED, outcome.results.getValue(uri))
        assertEquals(LrcResult.CREATED, outcome.lrc.getValue(uri))
        assertArrayEquals(garbage, bad.readBytes())
        val step = checkNotNull(steps.newest(uri))
        assertNull(step.part)
        assertEquals(LrcChange.CREATED, step.lrc)
        assertEquals(emptyList<Suggestion>(), suggestions.all(uri))
        assertTrue(Declined(db).isDeclined(uri, SuggestionItem.MOOD, "x", ""))
    }

    @Test
    fun whatComesWithAnLrcStepFailingTakesTheLrcAndTheStepBackWithIt() {
        suggestions.put(waiting)
        val (files, bad) = garbageWorld()
        val outcome =
            lrcOnly(
                files,
                bad,
                {
                    consume(it)
                    throw IllegalStateException("the database")
                },
            )
        assertEquals(LrcResult.FAILED, outcome.lrc.getValue(uri))
        assertNull(files.text)
        assertNull(steps.newest(uri))
        assertEquals(listOf(waiting), suggestions.all(uri))
        assertTrue(!Declined(db).isDeclined(uri, SuggestionItem.MOOD, "x", ""))
    }

    @Test
    fun anLrcThatIsNotTheAppsOwnIsNotPlacedAndNothingIsConsumed() {
        suggestions.put(waiting)
        val (files, bad) = garbageWorld()
        files.text = "someone else's"
        files.foreign = true
        val outcome = lrcOnly(files, bad, consume)
        assertEquals(LrcResult.KEPT_FOREIGN, outcome.lrc.getValue(uri))
        assertEquals("someone else's", files.text)
        assertNull(steps.newest(uri))
        assertEquals(listOf(waiting), suggestions.all(uri))
    }

    @Test
    fun theLrcOnlyHookDoesNotRunWhenTheTagsWereWritten() {
        suggestions.put(waiting)
        var ran = 0
        val result = runBlocking {
            library()
                .write(
                    listOf(
                        SongResult(
                            song,
                            stamp,
                            syncedLyricsEdit(lines),
                            lyrics = lines,
                            alongsideLrcOnly = { ran++ },
                        ),
                    ),
                )
        }
        assertEquals(WriteResult.WRITTEN, result.results.getValue(uri))
        assertEquals(0, ran)
    }

    @Test
    fun aSongThatIsHeldIsToldSoAndNotAsWithoutRoom() {
        val active = ActiveWrites()
        assertTrue(active.claimWrite(uri))
        val held =
            MediaLibrary(
                files,
                { _, _ -> },
                WriteGuard(
                    SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE },
                    SafetyRows(db),
                    ::inspectWithCore,
                    active = active,
                    undo = UndoStore(parts, steps),
                ),
                settle = {},
                pause = {},
            )
        val outcome = runBlocking {
            held.write(listOf(SongResult(song, stamp, syncedLyricsEdit(lines), lyrics = lines)))
        }
        assertEquals(WriteResult.NO_ROOM, outcome.results.getValue(uri))
        assertEquals(setOf(uri), outcome.claimRefused)
        assertArrayEquals(before, file.readBytes())
    }
}
