package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.IOException
import java.util.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.Completeness
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.TimedLine
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class WriteGuardTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val dbName = "guard-test-${System.nanoTime()}.db"
    private val dbs = mutableListOf<QueueDatabase>()
    private lateinit var safety: File
    private lateinit var song: File
    private lateinit var original: ByteArray
    private lateinit var files: ContentFiles
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val short by lazy {
        StorageShort(context.getSharedPreferences("guard-test-${dbName}", Context.MODE_PRIVATE))
    }

    @Before
    fun setUp() {
        safety = File(folder.root, "safety")
        song = folder.newFile("a.mp3")
        // Larger than one copying buffer, and not all zeros.
        original = ByteArray(3_000_000).also { Random(7).nextBytes(it) }
        song.writeBytes(original)
        files = ContentFiles(mutableMapOf(uri to song))
    }

    @After
    fun tearDown() {
        dbs.forEach { it.close() }
        context.deleteDatabase(dbName)
    }

    /**
     * A fresh set of objects on the same database and folder: what a new process has. The test's
     * songs are not audio; what decoding them to their end says is [judge]'s answer, by default
     * that it cannot tell (as for Opus), so the copy's audio facts decide.
     */
    private fun guard(
        free: () -> Long = { Long.MAX_VALUE },
        inspect: (ParcelFileDescriptor) -> SongDetails = { fixedDetails },
        active: ActiveWrites = ActiveWrites(),
        copiesFolder: File = safety,
        judge: (ParcelFileDescriptor) -> Completeness = { Completeness.UNKNOWN },
        settled: (SafetyRow, FileStamp) -> Unit = { _, _ -> },
    ): WriteGuard {
        val db = QueueDatabase(context, dbName).also { dbs += it }
        return WriteGuard(
            SafetyCopies(copiesFolder, free),
            SafetyRows(db),
            inspect,
            short,
            active,
            judge = judge,
            settled = settled,
        )
    }

    private fun sha(bytes: ByteArray) =
        java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            "%02x".format(it)
        }

    private fun rows() = SafetyRows(QueueDatabase(context, dbName).also { dbs += it }).writing()

    private fun library(guard: WriteGuard) = MediaLibrary(files, { _, _ -> }, guard, settle = {})

    private fun result(
        lyrics: List<TimedLine>? = null,
        lrc: String? = null,
        edit: (ParcelFileDescriptor) -> Unit,
    ) =
        SongResult(
            Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1),
            FileStamp(original.size.toLong(), 1, 1),
            edit,
            lrc,
            lyrics,
        )

    private fun write(guard: WriteGuard, r: SongResult) = runBlocking {
        library(guard).write(listOf(r)).results.getValue(uri)
    }

    /** What an edit that really changes the file does: appends and rewrites the first bytes. */
    private fun damage(descriptor: ParcelFileDescriptor) {
        java.io.FileOutputStream(descriptor.fileDescriptor).channel.apply {
            position(0)
            write(java.nio.ByteBuffer.wrap(ByteArray(10) { 9 }))
            position(size())
            write(java.nio.ByteBuffer.wrap(ByteArray(4_000) { 5 }))
        }
    }

    /**
     * The inspection by what the bytes are: a file whose first byte is 9 (what [damage] writes)
     * does not open; any other opens as [fixedDetails], or as [facts] says.
     */
    private fun byBytes(descriptor: ParcelFileDescriptor): SongDetails =
        byBytes(descriptor) {
            fixedDetails
        }

    private fun byBytes(
        descriptor: ParcelFileDescriptor,
        facts: (ByteArray) -> SongDetails,
    ): SongDetails {
        val bytes =
            java.io.FileInputStream(descriptor.fileDescriptor).channel.let { channel ->
                val buffer = java.nio.ByteBuffer.allocate(channel.size().toInt())
                channel.read(buffer, 0)
                buffer.array()
            }
        if (bytes.isEmpty() || bytes[0] == 9.toByte()) throw TagsException.Unreadable("damaged")
        return facts(bytes)
    }

    /** Leaves a row behind: the edit damages the file (appends, rewrites the start) and dies. */
    private fun killedInTheEdit(edit: (ParcelFileDescriptor) -> Unit = ::damage) {
        val _ = runCatching {
            write(
                guard(),
                result { descriptor ->
                    edit(descriptor)
                    throw Error("killed")
                },
            )
        }
        assertEquals(1, rows().size)
    }

    private fun appended() = ByteArray(4_000) { 5 }

    private fun assertOriginal() = assertArrayEquals(original, song.readBytes())

    private fun assertNothingLeft() {
        assertEquals(emptyList<SafetyRow>(), rows())
        assertEquals(emptyList<String>(), SafetyCopies(safety) { Long.MAX_VALUE }.names())
    }

    @Test
    fun theCopyAndTheRowExistBeforeTheEditStartsAndAreGoneAfterTheCheck() {
        var seen = false
        val outcome =
            write(
                guard(),
                result { descriptor ->
                    val row = rows().single()
                    assertEquals(uri, row.uri)
                    assertEquals(SafetyRows.WRITING, row.state)
                    assertEquals(FileStamp(original.size.toLong(), 1, 1), row.stamp)
                    assertArrayEquals(original, File(safety, row.copy).readBytes())
                    assertOriginal() // the edit has not begun
                    damage(descriptor)
                    seen = true
                },
            )
        assertTrue(seen)
        assertEquals(WriteResult.WRITTEN, outcome)
        assertNothingLeft()
        assertNotEquals(original.size, song.length().toInt()) // the edit stays
        assertFalse(short.isShort)
    }

    @Test
    fun anEditThatThrowsAfterDamagingTheFileIsWrittenBackOverIt() {
        val outcome =
            write(
                guard(),
                result { descriptor ->
                    damage(descriptor)
                    throw IOException("disk full")
                },
            )
        assertEquals(WriteResult.FAILED, outcome)
        assertOriginal()
        assertNothingLeft()
    }

    @Test
    fun aFileThatChangedInTheAudioFactsIsWrittenBack() {
        val reads = mutableListOf(details(), details(sampleRate = 22_050u))
        val outcome = write(guard(inspect = { reads.removeAt(0) }), result { damage(it) })
        assertEquals(WriteResult.FAILED, outcome)
        assertOriginal()
        assertNothingLeft()
    }

    @Test
    fun everyAudioFactIsComparedAfterTheWrite() {
        val changed =
            listOf(
                details(codec = Codec.FLAC),
                details(durationMs = 2_000u),
                details(sampleRate = 48_000u),
                details(channels = 1u),
                details(channels = null),
            )
        for (after in changed) {
            val reads = mutableListOf(details(), after)
            val outcome = write(guard(inspect = { reads.removeAt(0) }), result { damage(it) })
            assertEquals("$after", WriteResult.FAILED, outcome)
            assertOriginal()
        }
    }

    @Test
    fun aRawAacMayLookAShadeLongerAfterTheWriteButNotMuchLongerNorShorter() {
        val aac = { ms: ULong -> details(codec = Codec.AAC, durationMs = ms) }
        for ((after, expected) in
            listOf(
                1_000uL to WriteResult.WRITTEN,
                1_008uL to WriteResult.WRITTEN,
                1_100uL to WriteResult.WRITTEN,
                1_101uL to WriteResult.FAILED,
                999uL to WriteResult.FAILED,
            )) {
            song.writeBytes(original)
            val reads = mutableListOf(aac(1_000uL), aac(after))
            val outcome = write(guard(inspect = { reads.removeAt(0) }), result { damage(it) })
            assertEquals("$after", expected, outcome)
        }
    }

    @Test
    fun aFileThatDoesNotOpenAfterTheWriteIsWrittenBack() {
        var calls = 0
        val outcome =
            write(
                guard(
                    inspect = {
                        if (calls++ == 0) fixedDetails else throw TagsException.Unreadable("x")
                    },
                ),
                result { damage(it) },
            )
        assertEquals(WriteResult.FAILED, outcome)
        assertOriginal()
        assertNothingLeft()
    }

    @Test
    fun aFileThatCouldNotBeReadBeforeIsStillCheckedAfterTheWrite() {
        var calls = 0
        val outcome =
            write(
                guard(
                    inspect = { if (calls++ == 0) throw TagsException.Io("x") else fixedDetails },
                ),
                result { damage(it) },
            )
        assertEquals(WriteResult.WRITTEN, outcome)
        assertNothingLeft()
    }

    @Test
    fun theLyricsReadBackMustBeTheOnesWritten() {
        val lines =
            listOf(TimedLine(1_000u, "one "), TimedLine(2_554u, "two"), TimedLine(null, "plain"))
        val plain = TimedLine(null, "plain")
        // An MP3: the exact milliseconds of its SYLT, the line without a time from its text
        // (SPEC-untimed-lines 3, 4).
        val sylt =
            details(synced = listOf(TimedLine(1_000u, "one"), TimedLine(2_554u, "two"), plain))
        assertEquals(
            WriteResult.WRITTEN,
            write(guard(inspect = { sylt }), result(lines) { damage(it) }),
        )
        // An LRC text: centiseconds, and the line without a time.
        val lrc =
            details(synced = listOf(TimedLine(1_000u, "one"), TimedLine(2_550u, "two"), plain))
        song.writeBytes(original)
        assertEquals(
            WriteResult.WRITTEN,
            write(guard(inspect = { lrc }), result(lines) { damage(it) }),
        )
        // Until release 4 the line without a time was in no tag; now a song without it is refused.
        val timedOnly = details(synced = listOf(TimedLine(1_000u, "one"), TimedLine(2_554u, "two")))
        song.writeBytes(original)
        val reads = mutableListOf(details(), timedOnly)
        assertEquals(
            WriteResult.FAILED,
            write(guard(inspect = { reads.removeAt(0) }), result(lines) { damage(it) }),
        )
        assertOriginal()
    }

    @Test
    fun lyricsThatAreNotThereOrDifferAreWrittenBack() {
        val lines = listOf(TimedLine(1_000u, "one"))
        for (read in
            listOf(
                details(synced = null),
                details(synced = listOf(TimedLine(1_000u, "other"))),
                details(synced = listOf(TimedLine(1_500u, "one"))),
                details(synced = listOf(TimedLine(1_000u, "one"), TimedLine(2_000u, "more"))),
            )) {
            val reads = mutableListOf(details(), read)
            val outcome =
                write(guard(inspect = { reads.removeAt(0) }), result(lines) { damage(it) })
            assertEquals("$read", WriteResult.FAILED, outcome)
            assertOriginal()
            assertNothingLeft()
        }
    }

    @Test
    fun aRefusalOfTheCoreLeavesTheFileAloneAndTheLrcIsStillWritten() {
        val before = song.lastModified()
        val outcome =
            write(
                guard(),
                result(lrc = "[00:01.00]a") { throw TagsException.Unsupported("a field") },
            )
        assertEquals(WriteResult.UNSUPPORTED, outcome)
        assertOriginal()
        assertEquals(before, song.lastModified())
        assertNothingLeft()
        assertEquals(1, files.lrcs)
    }

    @Test
    fun withoutRoomNothingIsWrittenNothingIsLeftAndTheFactIsKept() {
        var edited = false
        val needed = original.size + SafetyCopies.RESERVE_BYTES
        val outcome = write(guard(free = { needed - 1 }), result { edited = true })
        assertEquals(WriteResult.NO_ROOM, outcome)
        assertFalse(edited)
        assertOriginal()
        assertNothingLeft()
        assertTrue(short.isShort)
        // Exactly enough room is enough, and the next write that ends well clears the fact.
        assertEquals(WriteResult.WRITTEN, write(guard(free = { needed }), result { damage(it) }))
        assertFalse(short.isShort)
    }

    @Test
    fun aWriteThatEndsInAFailureLeavesTheFactAlone() {
        short.isShort = true
        write(guard(), result { error("no") })
        assertTrue(short.isShort)
    }

    @Test
    fun aCopyThatCannotBeMadeAlthoughThereIsRoomIsAnErrorOfTheSongNotOfTheStorage() {
        val notAFolder = folder.newFile("not-a-folder")
        var edited = false
        val thrown = runCatching {
            write(guard(copiesFolder = notAFolder), result { edited = true })
        }
            .exceptionOrNull()
        assertTrue("$thrown", thrown is CopyFailed)
        assertFalse(edited)
        assertOriginal()
        assertEquals(emptyList<SafetyRow>(), rows())
        assertFalse(short.isShort)
    }

    @Test
    fun aCopyThatFailsBecauseTheRoomWentWhileCopyingIsStillNoRoom() {
        val notAFolder = folder.newFile("not-a-folder")
        var asked = 0
        // Enough at the first look, nothing at the second: the disk filled up meanwhile.
        val free = { if (asked++ == 0) Long.MAX_VALUE else 0L }
        val outcome = write(guard(free = free, copiesFolder = notAFolder), result { damage(it) })
        assertEquals(WriteResult.NO_ROOM, outcome)
        assertOriginal()
        assertTrue(short.isShort)
    }

    @Test
    fun aFailedWriteReportsTheStampTheFileHasAfterItsCopyWentBack() = runBlocking {
        var generation = 1L
        val moving =
            object : MediaFiles by files {
                override fun stamp(uri: Uri): FileStamp? =
                    files.stamp(uri)?.copy(generationModified = generation)
            }
        val library = MediaLibrary(moving, { _, _ -> }, guard(), settle = {})
        val failing = result { descriptor ->
            damage(descriptor)
            generation = 2 // what the edit and the copy written back do to the index row
            error("no")
        }
        val outcome = library.write(listOf(failing))
        assertEquals(WriteResult.FAILED, outcome.results.getValue(uri))
        assertOriginal()
        assertEquals(FileStamp(original.size.toLong(), 1, 2), outcome.after[uri])
    }

    @Test
    fun aRowWhoseSongCannotBeSeenKeepsItsCopyUntilTheSongsCanBeSeenAgain() = runBlocking {
        killedInTheEdit()
        val damaged = song.readBytes()
        // The read permission was taken away: the index answers nothing for any song.
        files.visible = false
        guard(inspect = ::byBytes).restoreInterrupted(files)
        assertEquals(1, rows().size)
        assertTrue(File(safety, rows().single().copy).isFile)
        assertArrayEquals(damaged, song.readBytes())

        files.visible = true
        guard(inspect = ::byBytes).restoreInterrupted(files)
        assertOriginal()
        assertNothingLeft()
    }

    @Test
    fun aProcessThatDiesInTheEditLeavesWhatTheRestoreNeeds() = runBlocking {
        val died = runCatching {
            write(
                guard(),
                result { descriptor ->
                    damage(descriptor)
                    throw Error("killed")
                },
            )
        }
        assertTrue(died.exceptionOrNull() is Error)
        assertNotEquals(original.size, song.length().toInt())
        assertEquals(1, rows().size)

        // The new process: fresh objects on the same database and the same folder.
        guard(inspect = ::byBytes).restoreInterrupted(files)

        assertOriginal()
        assertNothingLeft()
        // A second call finds nothing to do.
        guard(inspect = ::byBytes).restoreInterrupted(files)
        assertOriginal()
    }

    @Test
    fun aRowWhoseFileIsWholeAndAlreadyCarriesTheWriteLeavesTheFileAlone() = runBlocking {
        // The write went through; the process died before the row was deleted.
        killedInTheEdit { descriptor ->
            java.io.FileOutputStream(descriptor.fileDescriptor).channel.apply {
                position(size())
                write(java.nio.ByteBuffer.wrap(appended()))
            }
        }
        val written = song.readBytes()
        assertEquals(original.size + 4_000, written.size)
        val lyrics = listOf(TimedLine(1_000u, "new"))
        val reads = mutableListOf<SongDetails>()
        guard(
                inspect = {
                    byBytes(it) { bytes ->
                        // The file holds the new lyrics, the copy does not.
                        details(synced = lyrics.takeIf { bytes.size > original.size }).also {
                            reads += it
                        }
                    }
                },
            )
            .restoreInterrupted(files)
        assertEquals(2, reads.size)
        assertArrayEquals(written, song.readBytes())
        assertNothingLeft()
    }

    @Test
    fun aRowWhoseFileWasChangedByAnotherAppSinceLeavesTheFileAlone() = runBlocking {
        killedInTheEdit { /* the edit never began */ }
        // Someone else retagged the song: other bytes, the same audio.
        val other = ByteArray(2_000_000) { 3 }
        song.writeBytes(other)
        guard(inspect = ::byBytes).restoreInterrupted(files)
        assertArrayEquals(other, song.readBytes())
        assertNothingLeft()
    }

    @Test
    fun aRowWhoseFileDoesNotOpenGetsTheCopyBack() = runBlocking {
        killedInTheEdit()
        song.writeBytes(original.copyOf(1_000).also { it[0] = 9 }) // truncated, does not open
        guard(inspect = ::byBytes).restoreInterrupted(files)
        assertOriginal()
        assertNothingLeft()
    }

    @Test
    fun aRowWhoseFileOpensWithOtherAudioFactsGetsTheCopyBack() = runBlocking {
        killedInTheEdit { descriptor ->
            // Opens, but as another audio: the first byte stays, the rest is rewritten.
            java.io.FileOutputStream(descriptor.fileDescriptor).channel.apply {
                position(1)
                write(java.nio.ByteBuffer.wrap(ByteArray(10) { 7 }))
            }
        }
        assertNotEquals(original.toList(), song.readBytes().toList())
        guard(
                inspect = {
                    byBytes(it) { bytes ->
                        if (bytes.contentEquals(original)) fixedDetails
                        else details(sampleRate = 22_050u)
                    }
                },
            )
            .restoreInterrupted(files)
        assertOriginal()
        assertNothingLeft()
    }

    @Test
    fun aCopyThatCannotBeReadDoesNotGoOverAFileThatOpens() = runBlocking {
        killedInTheEdit { /* the edit never began */ }
        val broken = File(safety, rows().single().copy)
        broken.writeBytes(ByteArray(100) { 9 })
        guard(inspect = ::byBytes).restoreInterrupted(files)
        assertOriginal()
        assertNothingLeft()
    }

    @Test
    fun aCopyThatCannotBeReadIsStillWrittenOverAFileThatDoesNotOpenEither() = runBlocking {
        killedInTheEdit()
        val bad = ByteArray(100) { 9 }
        File(safety, rows().single().copy).writeBytes(bad)
        guard(inspect = ::byBytes).restoreInterrupted(files)
        assertArrayEquals(bad, song.readBytes())
        assertNothingLeft()
    }

    @Test
    fun aProcessThatDiesBeforeTheEditLeavesAnUntouchedFileAndTheRestoreKeepsItSo() = runBlocking {
        val live = ActiveWrites()
        guard(active = live)
            .begin(uri, files.openWrite(uri)!!, FileStamp(original.size.toLong(), 1, 1))
        assertEquals(1, rows().size)
        guard(inspect = ::byBytes).restoreInterrupted(files)
        assertOriginal()
        assertNothingLeft()
    }

    @Test
    fun theRestoreLeavesAWriteThatIsGoingOnInThisProcessAlone() = runBlocking {
        val live = ActiveWrites()
        val ticket =
            guard(active = live)
                .begin(uri, files.openWrite(uri)!!, FileStamp(original.size.toLong(), 1, 1))!!
        damage(files.openWrite(uri)!!)
        val damaged = song.readBytes()

        guard(active = live).restoreInterrupted(files)
        assertArrayEquals(damaged, song.readBytes())
        assertEquals(1, rows().size)
        ticket.done()
        assertNothingLeft()
    }

    /** What a settling tells of the file that [leave] left after a write that did not end. */
    private fun settledAfter(leave: (WriteGuard.Ticket, ParcelFileDescriptor) -> Unit) =
        runBlocking {
            song.writeBytes(original)
            val before = FileStamp(original.size.toLong(), 1, 1)
            val descriptor = files.openWrite(uri)!!
            leave(guard().begin(uri, descriptor, before)!!, descriptor)
            val now = FileStamp(original.size.toLong(), 2, 2)
            val moved =
                object : MediaFiles by files {
                    override fun stamp(uri: Uri): FileStamp? = now
                }
            val told = mutableListOf<Triple<Uri, FileStamp, FileStamp>>()
            guard(
                    inspect = ::byBytes,
                    settled = { row, after -> told += Triple(row.uri, row.stamp, after) },
                )
                .restoreInterrupted(moved)
            assertEquals(emptyList<SafetyRow>(), rows())
            told to listOf(Triple(uri, before, now))
        }

    @Test
    fun aSettlingTellsTheStampItGaveTheFileSoThatTheMemoriesGoAlong() {
        // The copy goes back.
        val (back, expected) = settledAfter { _, descriptor -> damage(descriptor) }
        assertEquals(expected, back)
        // The write was through, only its bookkeeping was not.
        val (through, _) =
            settledAfter { ticket, descriptor ->
                java.io.FileOutputStream(descriptor.fileDescriptor).channel.apply {
                    position(size())
                    write(java.nio.ByteBuffer.wrap(appended()))
                }
                ticket.edited(descriptor)
            }
        assertEquals(expected, through)
    }

    @Test
    fun aSettlingTellsNothingOfAFileSomeoneElseChangedSince() {
        val (told, _) =
            settledAfter { _, _ -> song.writeBytes(original.reversedArray().also { it[0] = 1 }) }
        assertEquals(emptyList<Any>(), told)
    }

    @Test
    fun aSongThatIsGoneNeedsNoRestore() = runBlocking {
        val _ = runCatching {
            write(
                guard(),
                result { descriptor ->
                    damage(descriptor)
                    throw Error("killed")
                },
            )
        }
        song.delete()
        files.opened.clear()
        guard(inspect = ::byBytes).restoreInterrupted(files)
        assertNothingLeft()
        assertEquals(emptyList<Uri>(), files.opened)
    }

    @Test
    fun aSongThatCannotBeOpenedYetKeepsItsRowForTheNextStart() = runBlocking {
        val _ = runCatching {
            write(
                guard(),
                result { descriptor ->
                    damage(descriptor)
                    throw Error("killed")
                },
            )
        }
        files.granted = false
        files.opened.clear()
        val pauses = mutableListOf<Long>()
        guard(inspect = ::byBytes).restoreInterrupted(files) { pauses += it }
        assertEquals(1, rows().size)
        // It waits nowhere and sends no request: no grant, the row and the copy stay.
        assertEquals(emptyList<Long>(), pauses)
        assertEquals(emptyList<List<Uri>>(), files.requests)
        assertEquals(emptyList<Uri>(), files.opened)
        assertNotEquals(original.size, song.length().toInt())

        files.granted = true
        guard(inspect = ::byBytes).restoreInterrupted(files)
        assertOriginal()
        assertNothingLeft()
    }

    @Test
    fun theRepairNeverSendsAWriteRequestWithAGrantOrWithout() = runBlocking {
        val _ = runCatching {
            write(
                guard(),
                result { descriptor ->
                    damage(descriptor)
                    throw Error("killed")
                },
            )
        }
        files.granted = false
        guard(inspect = ::byBytes).restoreInterrupted(files)
        assertEquals(emptyList<List<Uri>>(), files.requests)
        files.granted = true
        guard(inspect = ::byBytes).restoreInterrupted(files)
        assertOriginal()
        assertNothingLeft()
        assertEquals(emptyList<List<Uri>>(), files.requests)
    }

    @Test
    fun aRowWhoseCopyIsMissingIsDroppedWithoutTouchingTheFile() = runBlocking {
        val _ = runCatching {
            write(
                guard(),
                result { descriptor ->
                    damage(descriptor)
                    throw Error("killed")
                },
            )
        }
        File(safety, rows().single().copy).delete()
        val damaged = song.readBytes()
        guard(inspect = ::byBytes).restoreInterrupted(files)
        assertEquals(emptyList<SafetyRow>(), rows())
        assertArrayEquals(damaged, song.readBytes())
    }

    @Test
    fun aCopyThatCannotBeWrittenBackStaysForTheNextStart() = runBlocking {
        val _ = runCatching {
            write(
                guard(),
                result { descriptor ->
                    damage(descriptor)
                    throw Error("killed")
                },
            )
        }
        val copy = File(safety, rows().single().copy)
        val bytes = copy.readBytes()
        // A read-only descriptor: writing back fails.
        val readOnly =
            object : MediaFiles by files {
                override fun openWrite(uri: Uri) = files.openRead(uri)
            }
        guard(inspect = ::byBytes).restoreInterrupted(readOnly)
        assertEquals(1, rows().size)
        assertArrayEquals(bytes, copy.readBytes())
    }

    @Test
    fun aCopyThatCouldNotBeWrittenBackIsWrittenBackByTheNextRestoreOfTheSameProcess() =
        runBlocking {
            val live = ActiveWrites()
            val outcome =
                write(
                    guard(inspect = ::byBytes, active = live),
                    result { descriptor ->
                        damage(descriptor)
                        // The copy cannot be read for a while: writing it back fails.
                        assertTrue(File(safety, rows().single().copy).setReadable(false))
                    },
                )
            assertEquals(WriteResult.FAILED, outcome)
            assertEquals(1, rows().size)
            assertTrue(File(safety, rows().single().copy).setReadable(true))

            guard(inspect = ::byBytes, active = live).restoreInterrupted(files)
            assertOriginal()
            assertNothingLeft()
        }

    @Test
    fun aWriteThatReachesItsCopyWhileItsSongIsTakenBackIsNotMade() {
        val live = ActiveWrites()
        // The undo claimed the song after the library had looked.
        assertTrue(live.claimUndo(uri))
        val ticket =
            guard(active = live)
                .begin(uri, files.openWrite(uri)!!, FileStamp(original.size.toLong(), 1, 1))
        assertEquals(null, ticket)
        assertNothingLeft()
        assertFalse(short.isShort)
        // And an undo cannot claim a song that is being written.
        live.releaseUndo(uri)
        guard(active = live)
            .begin(uri, files.openWrite(uri)!!, FileStamp(original.size.toLong(), 1, 1))
        assertFalse(live.claimUndo(uri))
    }

    @Test
    fun aWriteThatReachesItsCopyWhileItsSongIsWrittenIsNotMade() {
        val live = ActiveWrites()
        val stamp = FileStamp(original.size.toLong(), 1, 1)
        val first = checkNotNull(guard(active = live).begin(uri, files.openWrite(uri)!!, stamp))
        // The second looked before the first had its row; its copy would be of a half-written file.
        assertEquals(null, guard(active = live).begin(uri, files.openWrite(uri)!!, stamp))
        assertEquals(1, rows().size)
        assertFalse(short.isShort)
        // When the first is over, the song can be written again.
        first.untouched()
        assertNothingLeft()
        checkNotNull(guard(active = live).begin(uri, files.openWrite(uri)!!, stamp)).untouched()
    }

    @Test
    fun theRowKnowsTheChecksumOfTheCopyAndOfTheEditedFileBeforeTheCheck() {
        var atTheEdit: SafetyRow? = null
        var atTheCheck: SafetyRow? = null
        var reads = 0
        val outcome =
            write(
                guard(
                    inspect = {
                        // The first read is the one before the edit, the second the check.
                        if (++reads == 2) atTheCheck = rows().single()
                        fixedDetails
                    },
                ),
                result { descriptor ->
                    atTheEdit = rows().single()
                    java.io.FileOutputStream(descriptor.fileDescriptor).channel.apply {
                        position(size())
                        write(java.nio.ByteBuffer.wrap(appended()))
                    }
                },
            )
        assertEquals(WriteResult.WRITTEN, outcome)
        val edit = checkNotNull(atTheEdit)
        val check = checkNotNull(atTheCheck)
        assertEquals(sha(original), edit.shaBefore)
        assertEquals(null, edit.shaAfter)
        assertEquals(sha(original), check.shaBefore)
        assertEquals(sha(original + appended()), check.shaAfter)
    }

    /** Leaves a row behind: the edit appends and ends, and the process dies in the check. */
    private fun killedInTheCheck() {
        var reads = 0
        val _ = runCatching {
            write(
                guard(
                    inspect = {
                        if (++reads == 2) throw Error("killed")
                        fixedDetails
                    },
                ),
                result { descriptor ->
                    java.io.FileOutputStream(descriptor.fileDescriptor).channel.apply {
                        position(size())
                        write(java.nio.ByteBuffer.wrap(appended()))
                    }
                },
            )
        }
        assertEquals(1, rows().size)
    }

    @Test
    fun aFileThatIsByteForByteTheOneAfterTheEditIsWholeWithoutBeingDecoded() = runBlocking {
        killedInTheCheck()
        var judged = 0
        guard(
                inspect = ::byBytes,
                judge = {
                    judged++
                    Completeness.INCOMPLETE
                },
            )
            .restoreInterrupted(files)
        assertArrayEquals(original + appended(), song.readBytes())
        assertEquals(0, judged)
        assertNothingLeft()
    }

    @Test
    fun aFileThatIsByteForByteTheOneBeforeIsWholeWithoutBeingDecoded() = runBlocking {
        killedInTheEdit { /* the edit never began */ }
        var judged = 0
        guard(
                inspect = ::byBytes,
                judge = {
                    judged++
                    Completeness.INCOMPLETE
                },
            )
            .restoreInterrupted(files)
        assertOriginal()
        assertEquals(0, judged)
        assertNothingLeft()
    }

    @Test
    fun aFileThatOpensWithTheCopysFactsButDoesNotDecodeToItsEndGetsTheCopyBack() = runBlocking {
        // The edit rewrote the file and died half way: what is there opens as the song did.
        killedInTheEdit { descriptor ->
            java.io.FileOutputStream(descriptor.fileDescriptor).channel.truncate(1_800_000)
        }
        guard(inspect = ::byBytes, judge = { Completeness.INCOMPLETE }).restoreInterrupted(files)
        assertOriginal()
        assertNothingLeft()
    }

    @Test
    fun aFileChangedOutsideThatDecodesToItsEndIsLeftAloneWhateverItsFacts() = runBlocking {
        killedInTheEdit { /* the edit never began */ }
        // Someone else replaced the song by another of their own while the app was not running.
        val other = ByteArray(2_000_000) { 3 }
        song.writeBytes(other)
        guard(
                inspect = {
                    byBytes(it) { bytes ->
                        if (bytes.contentEquals(original)) fixedDetails
                        else details(sampleRate = 22_050u)
                    }
                },
                judge = { Completeness.COMPLETE },
            )
            .restoreInterrupted(files)
        assertArrayEquals(other, song.readBytes())
        assertNothingLeft()
    }

    @Test
    fun aFileThatDoesNotOpenIsNotWholeEvenWhenItDecodes() = runBlocking {
        killedInTheEdit()
        guard(inspect = ::byBytes, judge = { Completeness.COMPLETE }).restoreInterrupted(files)
        assertOriginal()
        assertNothingLeft()
    }

    @Test
    fun aRowOfAnOlderVersionWithoutChecksumsIsSettledByDecoding() = runBlocking {
        // What version 9 left: a row without checksums, its copy, and a file cut short.
        val db = QueueDatabase(context, dbName).also { dbs += it }
        val copies = SafetyCopies(safety) { Long.MAX_VALUE }
        val name = copies.newName()
        safety.mkdirs()
        copies.file(name).writeBytes(original)
        SafetyRows(db).begin(uri, name, FileStamp(original.size.toLong(), 1, 1))
        song.writeBytes(original.copyOf(1_800_000))
        guard(inspect = ::byBytes, judge = { Completeness.INCOMPLETE }).restoreInterrupted(files)
        assertOriginal()
        assertNothingLeft()
    }

    @Test
    fun aCopyWithoutARowIsDeletedByTheRestore() = runBlocking {
        safety.mkdirs()
        File(safety, "left-over.copy").writeText("x")
        guard(inspect = ::byBytes).restoreInterrupted(files)
        assertEquals(emptyList<String>(), SafetyCopies(safety) { Long.MAX_VALUE }.names())
    }

    @Test
    fun severalRestoresAtOnceLeaveTheFileAsItWas() = runBlocking {
        val _ = runCatching {
            write(
                guard(),
                result { descriptor ->
                    damage(descriptor)
                    throw Error("killed")
                },
            )
        }
        (1..4)
            .map {
                async(Dispatchers.Default) { guard(inspect = ::byBytes).restoreInterrupted(files) }
            }
            .awaitAll()
        assertOriginal()
        assertNothingLeft()
    }

    @Test
    fun aCancelledEditIsWrittenBackBeforeTheCancelGoesOn() {
        val outcome = runCatching {
            write(
                guard(),
                result { descriptor ->
                    damage(descriptor)
                    throw kotlinx.coroutines.CancellationException("stop")
                },
            )
        }
        assertTrue(outcome.exceptionOrNull() is kotlinx.coroutines.CancellationException)
        assertOriginal()
        assertNothingLeft()
    }

    @Test
    fun theCopyIsMadeInPiecesNotInOneArray() {
        // A 40 MB file would not fit a test's heap as three arrays; the copy streams.
        val big = folder.newFile("big.bin")
        java.io.RandomAccessFile(big, "rw").use { it.setLength(40L * 1024 * 1024) }
        val copies = SafetyCopies(safety) { Long.MAX_VALUE }
        val length =
            ParcelFileDescriptor.open(big, ParcelFileDescriptor.MODE_READ_WRITE).use {
                copies.copy(it, "big.copy")
            }
        assertEquals(big.length(), length)
        assertEquals(big.length(), copies.length("big.copy"))
        assertTrue(copies.exists("big.copy"))
        copies.delete("big.copy")
        assertFalse(copies.exists("big.copy"))
    }

    @Test
    @org.robolectric.annotation.Config(shadows = [ShadowRoomStorage::class])
    fun theRoomIsWhatTheVolumeCanGiveAndNothingWhenAndroidCannotSay() {
        ShadowRoomStorage.broken = false
        ShadowRoomStorage.allocatable = 777L
        assertEquals(777L, allocatableBytes(context, safety))
        ShadowRoomStorage.broken = true
        assertEquals(0L, allocatableBytes(context, safety))
        // The real guard asks the same: without room nothing is written.
        assertEquals(WriteResult.NO_ROOM, write(writeGuard(context), result { damage(it) }))
        assertOriginal()
        ShadowRoomStorage.broken = false
    }
}
