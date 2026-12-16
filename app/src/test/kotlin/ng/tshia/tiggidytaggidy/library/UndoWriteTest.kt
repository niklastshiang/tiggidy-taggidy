package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.minimalFlacBytes
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** A write through the library leaves a step (SPEC-undo, 1 and 2); the core is the real one. */
@RunWith(RobolectricTestRunner::class)
class UndoWriteTest {
    private val context = RuntimeEnvironment.getApplication()
    private val dir = Files.createTempDirectory("tiggidy-undo-write").toFile()
    private val db = QueueDatabase(context, null)
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val lines = listOf(TimedLine(1_000u, "one"), TimedLine(2_550u, "two"))
    private var undoRoom = Long.MAX_VALUE
    private var copyRoom = Long.MAX_VALUE
    private var copiesMade = 0
    private val parts = UndoParts(File(dir, "undo")) { undoRoom }
    private val steps = UndoSteps(db)
    private val short = storageShort(context)

    /** Songs as real files, and an `.lrc` kept in memory. */
    private inner class Disk(song: File) : MediaFiles by ContentFiles(mutableMapOf(uri to song)) {
        var lrc: String? = null
        var lrcIsOurs = true
        private val lrcUri = Uri.parse("content://media/external/file/900")

        override fun findLrc(placement: LrcPlacement): LrcFile? = lrc?.let {
            LrcFile(lrcUri, lrcIsOurs)
        }

        override fun createLrc(placement: LrcPlacement, text: String): Uri? {
            lrc = text
            return lrcUri
        }

        override fun updateLrc(uri: Uri, text: String) {
            lrc = text
        }

        override fun readLrc(uri: Uri): String? = lrc
    }

    @After
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
        short.isShort = false
    }

    private fun library(
        files: MediaFiles,
        moved: (Uri, FileStamp, FileStamp) -> Unit = { _, _, _ -> },
        settle: suspend (Long) -> Unit = {},
    ) =
        MediaLibrary(
            files,
            { _, _ -> },
            WriteGuard(
                object : SafetyCopies(File(dir, "safety"), { copyRoom }) {
                    override fun copy(from: android.os.ParcelFileDescriptor, name: String): Long {
                        copiesMade++
                        return super.copy(from, name)
                    }
                },
                SafetyRows(db),
                ::inspectWithCore,
                short,
                undo = UndoStore(parts, steps),
                moved = moved,
            ),
            settle = settle,
            pause = {},
        )

    private fun write(
        files: MediaFiles,
        name: String,
        lrc: String? = "[00:01.00]one",
        moved: (Uri, FileStamp, FileStamp) -> Unit = { _, _, _ -> },
    ) = runBlocking {
        library(files, moved = moved)
            .write(
                listOf(
                    SongResult(
                        Song(uri, "Music/", name, "audio/mpeg", 1, 1),
                        files.stamp(uri)!!,
                        syncedLyricsEdit(lines),
                        lrc = lrc,
                        lyrics = lines,
                    ),
                ),
            )
    }

    private fun rebuilt(song: File, step: UndoStep): ByteArray {
        val after = song.readBytes()
        val part = parts.file(step.part!!).readBytes()
        val suffix = (step.sizeBefore - step.prefix - part.size).toInt()
        return after.copyOfRange(0, step.prefix.toInt()) +
            part +
            after.copyOfRange(after.size - suffix, after.size)
    }

    @Test
    fun aWrittenSongLeavesAStepThatGivesTheFileBefore() {
        for ((bytes, name) in listOf(silentMp3Bytes() to "a.mp3", minimalFlacBytes() to "a.flac")) {
            val song = File(dir, name).also { it.writeBytes(bytes) }
            val files = Disk(song)
            assertEquals(WriteResult.WRITTEN, write(files, name).results.getValue(uri))
            val step = steps.newest(uri)!!
            assertFalse(bytes.contentEquals(song.readBytes()))
            assertEquals(bytes.toList(), rebuilt(song, step).toList())
            assertEquals(LrcChange.CREATED, step.lrc)
            // The copy went, the part stays.
            assertEquals(emptyList<String>(), File(dir, "safety").list().orEmpty().toList())
            assertTrue(parts.file(step.part!!).isFile)
            steps.delete(step.id)
        }
    }

    @Test
    fun anLrcOfTheAppThatAWriteChangesIsKeptWithItsOldText() {
        val song = File(dir, "a.mp3").also { it.writeBytes(silentMp3Bytes()) }
        val files = Disk(song)
        files.lrc = "[00:09.00]old"
        write(files, "a.mp3")
        val step = steps.newest(uri)!!
        assertEquals(LrcChange.CHANGED, step.lrc)
        assertEquals("[00:09.00]old", step.lrcText)
        assertEquals("[00:01.00]one", files.lrc)
    }

    @Test
    fun aForeignLrcAndNoLrcLeaveTheStepWithoutOne() {
        val song = File(dir, "a.mp3").also { it.writeBytes(silentMp3Bytes()) }
        val files = Disk(song)
        files.lrc = "[00:09.00]theirs"
        files.lrcIsOurs = false
        write(files, "a.mp3")
        assertEquals(LrcChange.NONE, steps.newest(uri)!!.lrc)
        assertEquals("[00:09.00]theirs", files.lrc)
    }

    @Test
    fun aSongIsNotWrittenAgainBeforeTheMediaIndexShowsTheFirstWrite() {
        val song = File(dir, "a.mp3").also { it.writeBytes(silentMp3Bytes()) }
        val old = FileStamp(song.length(), 1, 1)
        var indexed = old
        val files =
            object : MediaFiles by Disk(song) {
                override fun stamp(uri: Uri) = indexed
            }
        fun result(text: String) =
            listOf(TimedLine(1_000u, text)).let { lines ->
                SongResult(
                    Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1),
                    old,
                    syncedLyricsEdit(lines),
                    lyrics = lines,
                )
            }
        // While the first waits for its stamp, the job comes with what it read before.
        var second: WriteResult? = null
        val first = runBlocking {
            library(files) {
                    second = library(files).write(listOf(result("the job"))).results[uri]
                    indexed = FileStamp(song.length(), 2, 2)
                }
                .write(listOf(result("the owner")))
        }
        assertEquals(WriteResult.WRITTEN, first.results[uri])
        assertEquals(WriteResult.NO_ROOM, second)
        assertEquals(1, steps.all().size)
        assertFalse(short.isShort)
        // Afterwards what was read before is no longer the file.
        val third = runBlocking { library(files).write(listOf(result("the job"))) }
        assertEquals(WriteResult.CHANGED, third.results[uri])
    }

    @Test
    fun withoutRoomForTheStepTheSongIsAsItWasAndIsNotWritten() {
        val bytes = silentMp3Bytes()
        val song = File(dir, "a.mp3").also { it.writeBytes(bytes) }
        val disk = Disk(song)
        // The media index counts every change, also one back to the same bytes.
        val files =
            object : MediaFiles by disk {
                override fun stamp(uri: Uri): FileStamp? =
                    disk.stamp(uri)?.copy(generationModified = if (short.isShort) 2 else 1)
            }
        undoRoom = 0
        val outcome = write(files, "a.mp3")
        assertEquals(WriteResult.NO_ROOM, outcome.results.getValue(uri))
        assertEquals(bytes.toList(), song.readBytes().toList())
        // The copy that went back gave the file a new stamp, and the memories are to follow it.
        assertEquals(files.stamp(uri), outcome.after[uri])
        assertNull(steps.newest(uri))
        assertNull(disk.lrc)
        assertTrue(short.isShort)
        assertEquals(emptyList<String>(), File(dir, "safety").list().orEmpty().toList())
    }

    @Test
    fun theCopyThatWentBackForWantOfAStepIsFollowedInsideTheClaimAndLeavesNothing() {
        val song = File(dir, "a.mp3").also { it.writeBytes(silentMp3Bytes()) }
        val disk = Disk(song)
        val files =
            object : MediaFiles by disk {
                override fun stamp(uri: Uri): FileStamp? =
                    disk.stamp(uri)?.copy(generationModified = if (short.isShort) 2 else 1)
            }
        val seen = mutableListOf<Triple<FileStamp, FileStamp, Boolean>>()
        val live = ActiveWrites.PROCESS
        undoRoom = 0
        val outcome =
            write(files, "a.mp3") { u, before, after ->
                seen += Triple(before, after, live.hasUri(u) && SafetyRows(db).writing().size == 1)
            }
        assertEquals(WriteResult.NO_ROOM, outcome.results.getValue(uri))
        // Told once, while the song was held and the row of the copy was still there.
        assertEquals(1, seen.size)
        assertEquals(1L, seen.single().first.generationModified)
        assertEquals(2L, seen.single().second.generationModified)
        assertTrue(seen.single().third)
        assertEquals(emptyList<String>(), File(dir, "safety").list().orEmpty().toList())
        assertEquals(emptyList<SafetyRow>(), SafetyRows(db).writing())
        assertEquals(emptyList<SafetyRow>(), SafetyRows(db).following())
    }

    @Test
    fun aFollowThatThrowsAfterTheCopyWentBackKeepsOnlyTheSmallRowOfTheFileAsItWas() {
        val bytes = silentMp3Bytes()
        val song = File(dir, "a.mp3").also { it.writeBytes(bytes) }
        val disk = Disk(song)
        undoRoom = 0
        val outcome = write(disk, "a.mp3") { _, _, _ -> throw IllegalStateException("db") }
        assertEquals(WriteResult.NO_ROOM, outcome.results.getValue(uri))
        assertEquals(emptyList<String>(), File(dir, "safety").list().orEmpty().toList())
        assertEquals(emptyList<SafetyRow>(), SafetyRows(db).writing())
        val pending = SafetyRows(db).following().single()
        // The file is the one before again: that is what the row will be checked against.
        assertEquals(
            java.io.FileInputStream(song).channel.use { sha256(it) },
            pending.shaAfter,
        )
    }

    @Test
    fun roomForTheCopyAloneIsNotEnoughAndTheSongIsNotEvenCopied() {
        val bytes = silentMp3Bytes()
        val song = File(dir, "a.mp3").also { it.writeBytes(bytes) }
        val files = Disk(song)
        copyRoom = bytes.size + SafetyCopies.RESERVE_BYTES
        val outcome = write(files, "a.mp3")
        assertEquals(WriteResult.NO_ROOM, outcome.results.getValue(uri))
        assertEquals(bytes.toList(), song.readBytes().toList())
        assertTrue(short.isShort)
        assertEquals(0, copiesMade)
        copyRoom = 2L * bytes.size + SafetyCopies.RESERVE_BYTES
        assertEquals(WriteResult.WRITTEN, write(files, "a.mp3").results.getValue(uri))
    }

    @Test
    fun aFileTheCoreRefusesStillGetsItsLrcAndAStepOfItsOwn() {
        // An Ogg page without a stream the core writes: the edit is refused, the `.lrc` written.
        val song = File(dir, "a.mp3").also { it.writeBytes(silentMp3Bytes()) }
        val files = Disk(song)
        val refused = runBlocking {
            library(files)
                .write(
                    listOf(
                        SongResult(
                            Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1),
                            files.stamp(uri)!!,
                            { throw ng.tshia.tiggidytaggidy.core.TagsException.Unsupported("no") },
                            lrc = "[00:01.00]one",
                        ),
                    ),
                )
        }
        assertEquals(WriteResult.UNSUPPORTED, refused.results.getValue(uri))
        val step = steps.newest(uri)!!
        assertNull(step.part)
        assertEquals(LrcChange.CREATED, step.lrc)
    }

    @Test
    fun theStepKnowsTheStampTheSongHadAfterTheWrite() {
        val song = File(dir, "a.mp3").also { it.writeBytes(silentMp3Bytes()) }
        write(Disk(song), "a.mp3")
        val after =
            db.readableDatabase.rawQuery("SELECT after_size FROM undo", null).use {
                it.moveToFirst()
                it.getLong(0)
            }
        assertEquals(song.length(), after)
    }
}
