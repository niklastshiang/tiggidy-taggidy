package ng.tshia.tiggidytaggidy.shell.owner

import android.net.Uri
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.ReplacedLyrics
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.pipeline.OwnText
import ng.tshia.tiggidytaggidy.pipeline.OwnTextSong
import ng.tshia.tiggidytaggidy.pipeline.OwnTextState
import ng.tshia.tiggidytaggidy.pipeline.OwnersLyrics
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Writing the owner's own text (SPEC-own-lyrics 8 to 10 and its table of ends). */
@RunWith(RobolectricTestRunner::class)
class OwnLyricsWriteTest {
    private val db = QueueDatabase(RuntimeEnvironment.getApplication(), null)
    private val texts = OwnersLyrics(db)
    private val uri = Uri.parse("content://media/external/audio/media/7")
    private val song = Song(uri, "Music/", "7.mp3", "audio/mpeg", 1L, 1L)
    private val stamp = FileStamp(1, 2, 3)
    private val after = FileStamp(4, 5, 6)
    private val lines = listOf(TimedLine(1_000u, "one"), TimedLine(null, "two"))

    private var answer = WriteResult.WRITTEN
    private var lrc: String? = null
    private val written = mutableListOf<SongResult>()
    private val followed = mutableListOf<Pair<FileStamp, FileStamp>>()
    private val ended = mutableListOf<Set<SuggestionItem>>()
    private var read = 0

    private val library =
        object : Library {
            override fun openForReading(song: Song): OpenedSong = error("nothing is read here")

            override suspend fun write(batch: List<SongResult>): WriteOutcome {
                written += batch
                // As the real library: a failed write puts the copy back, a new stamp as well.
                val moved = answer == WriteResult.WRITTEN || answer == WriteResult.FAILED
                val stamps = if (moved) mapOf(uri to after) else emptyMap()
                return WriteOutcome(mapOf(uri to answer), after = stamps)
            }
        }

    private val write =
        OwnLyricsWrite(
            library,
            texts,
            { lrc },
            follow = { _, from, to -> followed += from to to },
            ended = { _, _, items -> ended += items },
            reindex = { read++ },
        )

    @After fun close() = db.close()

    private fun paste(text: String): OwnTextSong {
        SongQueue(db).enqueue("external_primary", listOf(song), 10)
        texts.save(uri, text)
        return OwnTextSong(song, text)
    }

    private fun timed(own: OwnTextSong) = runBlocking { write.timed(own, stamp, lines) }

    private fun plain() = runBlocking { write.plain(song, stamp) }

    @Test
    fun theTimedLinesGoIntoTheFileAndBesideItAndTheTextIsDoneWith() {
        assertEquals(WriteResult.WRITTEN, timed(paste("one\ntwo")))
        val result = written.single()
        assertEquals(stamp, result.stamp)
        assertEquals(lines, result.lyrics)
        assertEquals(formatLrc(lines), result.lrc)
        assertNull(texts.of(uri))
        assertEquals(listOf(stamp to after), followed)
        assertEquals(listOf(setOf(SuggestionItem.LYRICS)), ended)
        assertEquals(1, read)
    }

    @Test
    fun everyOtherEndOfATimedWriteKeepsTheText() {
        val table =
            mapOf(
                WriteResult.CHANGED to OwnTextState.WAITING,
                WriteResult.GONE to OwnTextState.WAITING,
                WriteResult.REFUSED to OwnTextState.WAITING,
                WriteResult.NO_ROOM to OwnTextState.WAITING,
                WriteResult.FAILED to OwnTextState.CANNOT,
                WriteResult.UNSUPPORTED to OwnTextState.CANNOT,
            )
        assertEquals(WriteResult.entries.toSet() - WriteResult.WRITTEN, table.keys)
        for ((result, state) in table) {
            answer = result
            assertEquals(result, timed(paste("one")))
            assertEquals(result.name, OwnText("one", state), texts.of(uri))
        }
        // Only the write that failed moved the stamp; nothing that waited for lyrics ended.
        assertEquals(listOf(stamp to after), followed)
        assertEquals(emptyList<Any>(), ended)
    }

    @Test
    fun aTextChangedWhileItWasTimedIsNotWritten() {
        val old = paste("old")
        paste("new")
        assertNull(timed(old))
        assertEquals(emptyList<SongResult>(), written)
        assertEquals(OwnText("new", OwnTextState.WAITING), texts.of(uri))
    }

    @Test
    fun withoutTimesTheTextIsWrittenAndRememberedAsKept() {
        paste("one\ntwo")
        assertEquals(WriteResult.WRITTEN, plain())
        assertEquals(ReplacedLyrics.Plain("one\ntwo"), written.single().replaced)
        assertNull("no .lrc where the app had none", written.single().lrc)
        assertEquals(OwnText("one\ntwo", OwnTextState.KEPT), texts.of(uri))
    }

    @Test
    fun anLrcOfTheAppGetsTheSameTextAndTimesInItAreLeftOut() {
        lrc = "[00:01.00] before"
        paste("[00:01.00] one\n[00:02.00] two")
        plain()
        assertEquals("one\ntwo", written.single().lrc)
    }

    @Test
    fun aTextThatCouldNotBeKeptWithoutTimesStaysForTheNextTap() {
        for (result in WriteResult.entries - WriteResult.WRITTEN) {
            paste("one")
            texts.settle(uri, "one", OwnTextState.MISFIT)
            answer = result
            assertEquals(result, plain())
            assertEquals(result.name, OwnText("one", OwnTextState.MISFIT), texts.of(uri))
        }
    }

    @Test
    fun withoutATextNothingIsWritten() {
        assertNull(plain())
        assertEquals(emptyList<SongResult>(), written)
    }

    @Test
    fun aPastedTextIsTidied() {
        assertEquals("one\ntwo\n\nthree", tidied("\uFEFF\n one\r\ntwo\r\rthree \n\n"))
    }
}
