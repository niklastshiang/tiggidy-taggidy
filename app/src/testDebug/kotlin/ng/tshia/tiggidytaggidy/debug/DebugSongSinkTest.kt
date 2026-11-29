package ng.tshia.tiggidytaggidy.debug

import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.File
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.core.readTags
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.LrcResult
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.minimalFlacBytes
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

private val STAMP = FileStamp(4, 5, 6)

private class FakeLibrary(
    private val folder: File,
    private val outcome: (Uri) -> WriteOutcome,
    private val openFails: Boolean = false,
) : Library {
    var opened = 0
    val batches = mutableListOf<List<SongResult>>()

    override fun openForReading(song: Song): OpenedSong {
        opened++
        check(!openFails) { "gone" }
        val file = File(folder, "a.mp3").apply { writeBytes(byteArrayOf(1)) }
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return OpenedSong(song, descriptor, STAMP)
    }

    override suspend fun write(batch: List<SongResult>): WriteOutcome {
        batches += batch
        return outcome(batch.single().song.uri)
    }
}

@RunWith(RobolectricTestRunner::class)
class DebugSongSinkTest {
    @get:Rule val folder = TemporaryFolder()

    private fun song(name: String) =
        Song(Uri.parse("content://media/audio/1"), "Music/", name, "audio/mpeg", 1000, 1)

    private fun outcome(write: WriteResult, lrc: LrcResult? = null) = { uri: Uri ->
        WriteOutcome(mapOf(uri to write), lrc?.let { mapOf(uri to it) } ?: emptyMap())
    }

    private fun run(
        name: String,
        write: WriteResult = WriteResult.WRITTEN,
        openFails: Boolean = false,
    ): Pair<SinkResult, FakeLibrary> {
        val library = FakeLibrary(folder.root, outcome(write, LrcResult.CREATED), openFails)
        val result = runBlocking { DebugSongSink(library).process(song(name)) }
        return result to library
    }

    @Test
    fun aNonTestFileStopsTheRunAndNothingIsTouched() {
        listOf("track.mp3", "Tiggidy-test.mp3", "my-tiggidy-test.mp3").forEach { name ->
            val (result, library) = run(name)
            assertEquals(name, SinkResult.NOT_READY, result)
            assertEquals(0, library.opened)
            assertTrue(library.batches.isEmpty())
        }
        val log = ShadowLog.getLogsForTag("TiggidySink").first()
        assertEquals(Log.INFO, log.type)
        assertTrue(log.msg, log.msg.startsWith("debug sink: not a test file, stopping: "))
    }

    @Test
    fun aTestFileIsWrittenWithTheStampTheEditAndTheLrc() {
        val (result, library) = run("tiggidy-test-1.mp3")
        assertEquals(SinkResult.DONE, result)
        val sent = library.batches.single().single()
        assertEquals(STAMP, sent.stamp)
        assertEquals(formatLrc(TEST_LINES), sent.lrc)
        assertEquals("[00:00.00]Tiggidy-Taggidy debug sink\n[00:02.00]second line\n", sent.lrc)
        assertEquals("tiggidy-test-1.mp3", sent.song.displayName)
        assertNotNull(sent.edit)
        val logs = ShadowLog.getLogsForTag("TiggidySink").map { it.msg }
        assertTrue(logs.toString(), logs.any { "WRITTEN" in it && "CREATED" in it })
    }

    private fun sentEditApplied(
        mime: String,
        bytes: ByteArray = silentMp3Bytes(),
    ): ByteArray {
        val library = FakeLibrary(folder.root, outcome(WriteResult.WRITTEN))
        val song = song("tiggidy-test.mp3").copy(mimeType = mime)
        runBlocking { DebugSongSink(library).process(song) }
        val file = folder.newFile().apply { writeBytes(bytes) }
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE).use {
            library.batches.single().single().edit(it)
        }
        return file.readBytes()
    }

    @Test
    fun theEditOfAnMp3WritesTheSyncedLyrics() {
        val file = folder.newFile().apply { writeBytes(sentEditApplied("audio/mpeg")) }
        val tags =
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
                readTags(it.fd)
            }
        assertEquals(TEST_LINES, tags.lyrics.synced)
    }

    @Test
    fun theEditOfAFlacWritesTheSyncedLyricsToo() {
        val file =
            folder.newFile().apply { writeBytes(sentEditApplied("audio/flac", minimalFlacBytes())) }
        val tags =
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
                readTags(it.fd)
            }
        assertEquals(TEST_LINES, tags.lyrics.synced)
    }

    @Test
    fun theLrcResultIsLoggedAsNoneWhenNoneWasAttempted() {
        val library = FakeLibrary(folder.root, outcome(WriteResult.CHANGED))
        runBlocking { DebugSongSink(library).process(song("tiggidy-test.mp3")) }
        assertTrue(ShadowLog.getLogsForTag("TiggidySink").any { "CHANGED" in it.msg })
    }

    @Test
    fun resultsMapToSinkResults() {
        mapOf(
                WriteResult.WRITTEN to SinkResult.DONE,
                WriteResult.CHANGED to SinkResult.SKIPPED,
                WriteResult.GONE to SinkResult.SKIPPED,
                WriteResult.REFUSED to SinkResult.NOT_READY,
                WriteResult.FAILED to SinkResult.NOT_READY,
            )
            .forEach { (write, expected) ->
                assertEquals(write.name, expected, run("tiggidy-test.mp3", write).first)
            }
    }

    @Test
    fun aSongThatIsGoneWhenOpenedIsSkipped() {
        val (result, library) = run("tiggidy-test.mp3", openFails = true)
        assertEquals(SinkResult.SKIPPED, result)
        assertTrue(library.batches.isEmpty())
    }
}
