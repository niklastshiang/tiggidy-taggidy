package ng.tshia.tiggidytaggidy.shell.cleanup

import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.LineChange
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.readTags
import ng.tshia.tiggidytaggidy.core.writeSyncedLyrics
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.flacWithComments
import ng.tshia.tiggidytaggidy.library.ActiveWrites
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.LrcFile
import ng.tshia.tiggidytaggidy.library.LrcPlacement
import ng.tshia.tiggidytaggidy.library.MediaFiles
import ng.tshia.tiggidytaggidy.library.MediaIndex
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.MediaRow
import ng.tshia.tiggidytaggidy.library.MediaSource
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.QueueState
import ng.tshia.tiggidytaggidy.library.ReplacedLyrics
import ng.tshia.tiggidytaggidy.library.SafetyCopies
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.TakeBackResult
import ng.tshia.tiggidytaggidy.library.UndoParts
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.library.UndoStore
import ng.tshia.tiggidytaggidy.library.UndoTaker
import ng.tshia.tiggidytaggidy.library.WriteGuard
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.library.inspectWithCore
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import ng.tshia.tiggidytaggidy.pipeline.Pipeline
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.gated
import ng.tshia.tiggidytaggidy.pipeline.ownersItemsEnd
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.owner.memoriesFollow
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private const val CREDIT = "Written by Jane Doe"

/** The clean-up of one song (SPEC-lyrics-cleanup 13, 14 and 17), on the real core and files. */
@RunWith(RobolectricTestRunner::class)
class LyricsCleanUpTest {
    private val dir = Files.createTempDirectory("tiggidy-clean-up").toFile()
    private val db = QueueDatabase(RuntimeEnvironment.getApplication(), null)
    private val queue = SongQueue(db)
    private val memory = PipelineMemory(db)
    private val covers = CoverMemory(db)
    private val uri = TestRows.uri(1)
    private val song = Song(uri, "Music/", "a.flac", "audio/flac", 1, 1)
    private val file = File(dir, "a.flac")
    private val parts = UndoParts(File(dir, "undo")) { Long.MAX_VALUE }
    private val copies = SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE }
    private val steps = UndoSteps(db)
    private val rows = SafetyRows(db)
    private val reindexed = mutableListOf<Song>()

    /** The song as a real file whose stamp moves with every change, and an `.lrc` in memory. */
    private inner class Disk : MediaFiles {
        var lrc: String? = null
        var lrcIsOurs = true
        private val lrcUri = Uri.parse("content://media/external/file/900")

        override fun stamp(uri: Uri): FileStamp? =
            FileStamp(file.length(), file.readBytes().contentHashCode().toLong(), 1)

        override fun canSee() = true

        override fun openRead(uri: Uri): ParcelFileDescriptor =
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)

        override fun requestWriteAccess(uris: List<Uri>) = Unit

        override fun hasWriteGrant(uris: List<Uri>): Set<Uri> = uris.toSet()

        override fun openWrite(uri: Uri): ParcelFileDescriptor? =
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE)

        override fun findLrc(placement: LrcPlacement) = lrc?.let { LrcFile(lrcUri, lrcIsOurs) }

        override fun createLrc(placement: LrcPlacement, text: String): Uri? {
            lrc = text
            return lrcUri
        }

        override fun updateLrc(uri: Uri, text: String) {
            lrc = text
        }

        override fun readLrc(uri: Uri): String? = lrc
    }

    private val disk = Disk()
    private val library =
        MediaLibrary(
            disk,
            queue,
            WriteGuard(
                copies,
                rows,
                ::inspectWithCore,
                active = ActiveWrites(),
                undo = UndoStore(parts, steps),
            ),
            settle = {},
        )

    private fun cleanUp(library: Library = this.library, known: Song? = song) =
        LyricsCleanUp(
            library,
            { known },
            { ownLrcText(disk, it) },
            memoriesFollow(db),
            memory,
            { reindexed += it },
            ownersItemsEnd(db),
        )

    @After
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    private val stamp
        get() = disk.stamp(uri)!!

    private fun lyrics() = disk.openRead(uri).use { readTags(it.fd) }.lyrics

    /** What the clean-up finds in the file as it is, read as the index reads it. */
    private fun wanted(): SongToClean {
        val lyrics = lyrics()
        val row =
            TestRows.complete(1)
                .copy(stamp = stamp, syncedLines = lyrics.synced, plainText = lyrics.plain)
        return checkNotNull(songToClean(row))
    }

    private fun clean(wanted: SongToClean = wanted()) = runBlocking { cleanUp().clean(wanted) }

    private val synced = "[00:01.00]one\n[Chorus]\n[00:02.00]two\n[00:03.00]$CREDIT"
    private val plain = "one\ntwo\n\n$CREDIT"

    @Test
    fun theSyncedLyricsAreLookedThroughElseThePlainOnes() {
        val lines = listOf(TimedLine(1_000u, "one"), TimedLine(2_000u, CREDIT))
        val row = TestRows.complete(1).copy(syncedLines = lines, plainText = plain)
        val both = checkNotNull(songToClean(row))
        assertEquals(listOf(LineChange(CREDIT, null)), both.changes)
        assertEquals(ReplacedLyrics.Synced(lines.take(1)), both.lyrics)
        assertEquals("Title 1", both.heading)

        val text = row.copy(syncedLines = null, lyrics = LyricsStatus.PLAIN, title = " ")
        assertEquals("one\ntwo", (songToClean(text)?.lyrics as ReplacedLyrics.Plain).text.trim())
        assertEquals("file1.flac", songToClean(text)?.heading)
    }

    @Test
    fun aSongWithNothingToCleanOrThatCannotBeWrittenIsNotOffered() {
        val row = TestRows.complete(1)
        assertNull(songToClean(row))
        assertNull(songToClean(TestRows.bare(1)))
        val other = row.file.copy(codec = Codec.OTHER)
        assertNull(songToClean(row.copy(syncedLines = null, plainText = plain, file = other)))
    }

    @Test
    fun theCleanUpEndsAWaitingLyricsSuggestionAndMovesTheOtherRowsAlong() {
        file.writeBytes(flacWithComments("UNSYNCEDLYRICS" to synced))
        val folder = java.nio.file.Files.createTempDirectory("sug").toFile()
        val suggestions = ng.tshia.tiggidytaggidy.library.Suggestions(db, folder)
        val before = stamp
        for (item in
            listOf(
                ng.tshia.tiggidytaggidy.library.SuggestionItem.LYRICS,
                ng.tshia.tiggidytaggidy.library.SuggestionItem.GENRE,
            )) {
            suggestions.put(
                ng.tshia.tiggidytaggidy.library.Suggestion(
                    uri,
                    before,
                    item,
                    ng.tshia.tiggidytaggidy.library.SuggestionKind.FILLS,
                    null,
                    "x",
                    null,
                    true,
                ),
            )
        }
        assertEquals(WriteResult.WRITTEN, clean())
        assertEquals(
            setOf(ng.tshia.tiggidytaggidy.library.SuggestionItem.GENRE),
            suggestions.of(uri, stamp).map { it.item }.toSet(),
        )
        folder.deleteRecursively()
    }

    @Test
    fun syncedLyricsLoseTheCreditAndKeepTheirLinesWithoutATime() {
        file.writeBytes(flacWithComments("UNSYNCEDLYRICS" to synced))
        assertEquals(WriteResult.WRITTEN, clean())
        val left = listOf(TimedLine(1_000u, "one"), TimedLine(null, "[Chorus]"))
        assertEquals(left + TimedLine(2_000u, "two"), lyrics().synced)
        assertEquals(listOf(song), reindexed)
        // No `.lrc` is made for a song that had none.
        assertNull(disk.lrc)
    }

    @Test
    fun plainLyricsLoseTheCreditAndOneUndoGivesTheFileBackByteForByte() {
        val before = flacWithComments("LYRICS" to plain)
        file.writeBytes(before)
        assertEquals(WriteResult.WRITTEN, clean())
        assertEquals("one\ntwo", lyrics().plain?.trim())
        assertEquals(1, steps.all().size)

        val taker =
            UndoTaker(disk, steps, parts, copies, rows, queue, ActiveWrites(), {}, pause = {})
        val taken = runBlocking { taker.takeBack(song) }
        assertEquals(TakeBackResult.TAKEN_BACK, taken.result)
        assertArrayEquals(before, file.readBytes())
    }

    @Test
    fun whatTheAppWroteIntoAnMp3IsCleanedAndChecked() {
        file.writeBytes(silentMp3Bytes())
        val lines = listOf(TimedLine(1_004u, "one"), TimedLine(2_009u, CREDIT))
        disk.openWrite(uri)!!.use { writeSyncedLyrics(it.fd, lines) }
        assertEquals(WriteResult.WRITTEN, clean())
        assertEquals(lines.take(1), lyrics().synced)
    }

    @Test
    fun theAppsLrcIsCleanedByItsOwnLinesAndAnothersStays() {
        file.writeBytes(flacWithComments("LYRICS" to "[00:01.00]one\n[00:03.00]$CREDIT"))
        disk.lrc = "[00:01.00]one\nonly here\n[00:03.00]$CREDIT\n"
        assertEquals(WriteResult.WRITTEN, clean())
        assertEquals("[00:01.00]one\nonly here\n", disk.lrc)
        assertEquals("[00:01.00]one\nonly here\n[00:03.00]$CREDIT\n", steps.all().single().lrcText)

        file.writeBytes(flacWithComments("LYRICS" to synced))
        disk.lrc = synced
        disk.lrcIsOurs = false
        assertEquals(WriteResult.WRITTEN, clean())
        assertEquals(synced, disk.lrc)
    }

    @Test
    fun aFileThatChangedSinceItWasShownIsLeftOut() {
        file.writeBytes(flacWithComments("LYRICS" to plain))
        val shown = wanted()
        val changed = flacWithComments("LYRICS" to "$plain, John Doe")
        file.writeBytes(changed)
        assertEquals(WriteResult.CHANGED, clean(shown))
        assertArrayEquals(changed, file.readBytes())
        assertEquals(emptyList<Any>(), steps.all())
        // The index learns of the change.
        assertEquals(listOf(song), reindexed)
    }

    @Test
    fun aTextThatWaitsAndACheckToMakeLoseTheCreditToo() {
        queue.enqueue("external_primary", listOf(song), 1)
        file.writeBytes(flacWithComments("LYRICS" to plain))
        memory.remember(uri, stamp, Memory.Waiting(plain))
        assertEquals(WriteResult.WRITTEN, clean())
        val waiting = memory.waiting().single()
        assertEquals(stamp, waiting.stamp)
        assertEquals(lyrics().plain, waiting.text)

        file.writeBytes(flacWithComments("LYRICS" to synced))
        memory.rememberCheck(uri, stamp, lyrics().synced!!)
        assertEquals(WriteResult.WRITTEN, clean())
        val check = memory.checks().single()
        assertEquals(stamp, check.stamp)
        assertEquals(lyrics().synced, check.lines)
    }

    @Test
    fun theNextRunNeitherQueuesTheSongNorAsksLrclib() = runBlocking {
        queue.enqueue("external_primary", listOf(song), 1)
        queue.markDone(song)
        for (text in listOf(plain, synced)) {
            file.writeBytes(flacWithComments("TITLE" to "T", "ARTIST" to "A", "LYRICS" to text))
            memory.remember(uri, stamp, Memory.Waiting(text))
            covers.remember(uri, stamp, CoverRecalled.KeptByOwner)
            assertEquals(WriteResult.WRITTEN, cleanUp().clean(wanted()))
            MediaIndex(media(), queue).refresh()
            assertEquals(QueueState.DONE, queue.state(song))
            assertEquals(CoverRecalled.KeptByOwner, covers.recall(uri, stamp))
            val cleaned = file.readBytes()
            val asked = mutableListOf<String?>()
            val lookup = { title: String?, _: String?, _: String?, _: Long ->
                asked += title
                LookupResult.NoQuery
            }
            Pipeline(gated(library), lookup, memory).process(song)
            assertEquals(emptyList<String?>(), asked)
            assertArrayEquals(cleaned, file.readBytes())
        }
    }

    private fun media() =
        object : MediaSource {
            override fun volumes() = setOf("external_primary")

            override fun generation(volume: String) = 9L

            override fun rowsModifiedAbove(volume: String, generation: Long?) =
                listOf(MediaRow(uri, "Music/", "a.flac", "audio/flac", 1, 1, false, stamp))

            override fun exists(uri: Uri) = true
        }

    @Test
    fun aSongTheOwnerTookBackIsStillTakenBackAfterItsCleanUp() {
        file.writeBytes(flacWithComments("LYRICS" to plain))
        val before = stamp
        memory.rememberTakenBack(uri, before)
        assertEquals(WriteResult.WRITTEN, clean())
        assertNotEquals(before, stamp)
        assertTrue(memory.isTakenBack(uri, stamp))
    }

    /** A library whose write ends as [answer] says. */
    private class Answering(private val answer: () -> WriteOutcome) : Library {
        override fun openForReading(song: Song) = error("not read here")

        override suspend fun write(batch: List<SongResult>) = answer()
    }

    @Test
    fun afterAFailedWriteTheMemoriesFollowTheCopyThatWentBackAsTheyWere() = runBlocking {
        queue.enqueue("external_primary", listOf(song), 1)
        file.writeBytes(flacWithComments("LYRICS" to plain))
        memory.remember(uri, stamp, Memory.Waiting(plain))
        val after = FileStamp(1, 2, 3)
        val failing = Answering {
            WriteOutcome(mapOf(uri to WriteResult.FAILED), after = mapOf(uri to after))
        }
        assertEquals(WriteResult.FAILED, cleanUp(failing).clean(wanted()))
        assertEquals(Memory.Waiting(plain), memory.recall(uri, after))
    }

    @Test
    fun aSongThatIsGoneOrCannotBeOpenedIsSaidSo() = runBlocking {
        file.writeBytes(flacWithComments("LYRICS" to plain))
        assertEquals(WriteResult.GONE, cleanUp(known = null).clean(wanted()))
        val broken = Answering { throw IOException("cannot be opened") }
        assertEquals(WriteResult.FAILED, cleanUp(broken).clean(wanted()))
    }
}
