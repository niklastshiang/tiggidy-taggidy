package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.formatLrc
import ng.tshia.tiggidytaggidy.core.parseLrc
import ng.tshia.tiggidytaggidy.minimalFlacBytes
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import ng.tshia.tiggidytaggidy.sineFlacBytes
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The guard on the real core (the binding is real, `libtiggidy_core`): what `sameAudio` and `holds`
 * compare is what the core reads from a file it has just written.
 */
@RunWith(RobolectricTestRunner::class)
class WriteGuardCoreTest {
    private val context = RuntimeEnvironment.getApplication()
    private val dir = Files.createTempDirectory("tiggidy-guard").toFile()
    private val db = QueueDatabase(context, null)
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val lines =
        listOf(
            TimedLine(1_000u, "one"),
            TimedLine(2_550u, "two, a longer line"),
            TimedLine(null, "a plain line"),
            TimedLine(4_001u, ""),
        )

    @After
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    /** Writes [inFile] into the song and declares [lines] as its lyrics. */
    private fun written(
        bytes: ByteArray,
        name: String,
        inFile: List<TimedLine> = lines,
    ): Pair<WriteResult, File> {
        val song = File(dir, name).also { it.writeBytes(bytes) }
        val files = ContentFiles(mutableMapOf(uri to song))
        val guard =
            WriteGuard(
                SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE },
                SafetyRows(db),
                ::inspectWithCore,
            )
        val library = MediaLibrary(files, { _, _ -> }, guard, settle = {}, pause = {})
        val outcome = runBlocking {
            library
                .write(
                    listOf(
                        SongResult(
                            Song(uri, "Music/", name, "audio/mpeg", 1, 1),
                            files.stamp(uri)!!,
                            syncedLyricsEdit(inFile),
                            lyrics = lines,
                        ),
                    ),
                )
                .results
                .getValue(uri)
        }
        return outcome to song
    }

    private val songs
        get() = listOf(silentMp3Bytes() to "a.mp3", minimalFlacBytes() to "a.flac")

    @Test
    fun anMp3WrittenByTheCoreReadsBackAsWritten() {
        val (outcome, song) = written(silentMp3Bytes(), "a.mp3")
        assertEquals(WriteResult.WRITTEN, outcome)
        // The line without a time too (SPEC-untimed-lines 3), and the `SYLT`'s milliseconds.
        assertEquals(lines, readTags(song).lyrics.synced)
        assertEquals(
            emptyList<String>(),
            File(context.filesDir, "safety").list().orEmpty().toList(),
        )
    }

    @Test
    fun aFlacWrittenByTheCoreReadsBackAsWritten() {
        val (outcome, song) = written(minimalFlacBytes(), "a.flac")
        assertEquals(WriteResult.WRITTEN, outcome)
        assertEquals(
            listOf(1_000u, 2_550u, null, 4_000u),
            readTags(song).lyrics.synced.orEmpty().map { it.startMs },
        )
    }

    @Test
    fun aSongThatLacksALineOfItsLyricsIsRefusedAndStaysAsItWas() {
        // SPEC-untimed-lines 4: every line of the field counts, the ones without a time too.
        val plain = lines.filter { it.startMs == null }
        for (missing in listOf(plain, listOf(lines.first()), listOf(lines.last()))) {
            for ((bytes, name) in songs) {
                val (outcome, song) = written(bytes, name, inFile = lines - missing.toSet())
                assertEquals("$name without $missing", WriteResult.FAILED, outcome)
                assertArrayEquals(name, bytes, song.readBytes())
            }
        }
    }

    @Test
    fun aLineThatReadsAsTwoIsComparedAsTheTextItBecomes() {
        // A line break inside a line: the file's text has two lines, and no time is theirs alone.
        val odd = listOf(TimedLine(1_000u, "one\n[00:02.00]two"))
        val read = LyricsState(parseLrc(formatLrc(odd))!!.lines, null, false)
        assertEquals(2, read.synced!!.size)
        assertTrue(holds(read, odd))
        assertTrue(!holds(read, odd + TimedLine(null, "more")))
    }

    @Test
    fun aSongWithALineTooManyIsRefused() {
        for ((bytes, name) in songs) {
            val more = lines + TimedLine(null, "one more")
            assertEquals(name, WriteResult.FAILED, written(bytes, name, inFile = more).first)
        }
    }

    @Test
    fun aFileTheCoreDoesNotWriteIsRefusedAndStaysAsItWas() {
        val bytes = ByteArray(2_000) { (it * 31).toByte() }
        val (outcome, song) = written(bytes, "a.bin")
        // The core cannot even read it: the edit fails, the copy is written back.
        assertTrue("$outcome", outcome == WriteResult.FAILED || outcome == WriteResult.UNSUPPORTED)
        assertEquals(bytes.toList(), song.readBytes().toList())
    }

    @Test
    fun aSongTheCoreWroteWholeIsLeftAloneByTheRestoreAndADamagedOneGetsItsCopy() = runBlocking {
        val song = File(dir, "b.mp3").also { it.writeBytes(silentMp3Bytes()) }
        val before = song.readBytes()
        val files = ContentFiles(mutableMapOf(uri to song))
        // A new process every time: its own list of live writes.
        fun guard() =
            WriteGuard(
                SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE },
                SafetyRows(db),
                ::inspectWithCore,
                active = ActiveWrites(),
            )
        // The write went through, the process died before the row went.
        guard().begin(uri, files.openWrite(uri)!!, files.stamp(uri)!!)
        syncedLyricsEdit(lines)(files.openWrite(uri)!!)
        val written = song.readBytes()
        assertTrue(!written.contentEquals(before))
        guard().restoreInterrupted(files)
        assertEquals(written.toList(), song.readBytes().toList())
        assertEquals(emptyList<SafetyRow>(), SafetyRows(db).writing())

        // The write died half way: the file does not open, the copy goes back.
        song.writeBytes(before)
        guard().begin(uri, files.openWrite(uri)!!, files.stamp(uri)!!)
        song.writeBytes(before.copyOf(40))
        guard().restoreInterrupted(files)
        assertEquals(before.toList(), song.readBytes().toList())
    }

    @Test
    fun aLyricsWriteThatDiedWhileTheCoreRewroteAFlacGetsItsCopyAndAWholeOneStays() = runBlocking {
        val song = File(dir, "c.flac").also { it.writeBytes(sineFlacBytes()) }
        val before = song.readBytes()
        // What the edit makes of the file when it ends: `lofty` writes the whole FLAC again,
        // because the new comment block does not fit in front of the audio.
        val whole = File(dir, "whole.flac").also { it.writeBytes(before) }
        android.os.ParcelFileDescriptor.open(
                whole,
                android.os.ParcelFileDescriptor.MODE_READ_WRITE,
            )
            .use { syncedLyricsEdit(lines)(it) }
        val rewritten = whole.readBytes()
        assertTrue(rewritten.size > before.size)
        val files = ContentFiles(mutableMapOf(uri to song))
        fun guard() =
            WriteGuard(
                SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE },
                SafetyRows(db),
                ::inspectWithCore,
                active = ActiveWrites(),
            )

        // The process dies with 60 % of the rewritten file written.
        guard().begin(uri, files.openWrite(uri)!!, files.stamp(uri)!!)
        song.writeBytes(rewritten.copyOf(rewritten.size * 60 / 100))
        guard().restoreInterrupted(files)
        assertArrayEquals(before, song.readBytes())
        assertEquals(emptyList<SafetyRow>(), SafetyRows(db).writing())

        // The process dies after the edit ended, before the row learnt its checksum: the file
        // decodes to its end and stays.
        guard().begin(uri, files.openWrite(uri)!!, files.stamp(uri)!!)
        song.writeBytes(rewritten)
        guard().restoreInterrupted(files)
        assertArrayEquals(rewritten, song.readBytes())
        assertEquals(emptyList<SafetyRow>(), SafetyRows(db).writing())
    }

    private fun readTags(file: File) =
        android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
            .use { ng.tshia.tiggidytaggidy.core.readTags(it.fd) }

    @Test
    fun aCoverTheCoreRefusesAfterTheLyricsAndTagsAreInPutsTheCopyBack() {
        // Review of release 3, finding 1: the refusal of the third part was taken for a file that
        // was not touched; lyrics and tags stayed in it without a check and without an undo step.
        val song = File(dir, "a.flac").also { it.writeBytes(minimalFlacBytes()) }
        val before = song.readBytes()
        val files = ContentFiles(mutableMapOf(uri to song))
        val guard =
            WriteGuard(
                SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE },
                SafetyRows(db),
                ::inspectWithCore,
            )
        val library = MediaLibrary(files, { _, _ -> }, guard, settle = {}, pause = {})
        val tags = BasicTags("Song", "Band", "LP", 1990u, 3u)
        val webp = "RIFF\u0000\u0000\u0000\u0000WEBP".toByteArray()
        val result =
            SongResult(
                Song(uri, "Music/", "a.flac", "audio/flac", 1, 1),
                files.stamp(uri)!!,
                songEdit(lines, tags, webp),
                lyrics = lines,
                basic = tags,
                cover = webp,
            )
        val outcome = runBlocking { library.write(listOf(result)).results.getValue(uri) }
        assertEquals(WriteResult.FAILED, outcome)
        assertArrayEquals(before, song.readBytes())
        assertEquals(emptyList<String>(), File(dir, "safety").list().orEmpty().toList())
    }
}
