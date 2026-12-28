package ng.tshia.tiggidytaggidy.shell.owner

import android.net.Uri
import java.io.IOException
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.CoverArchive
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.cover.FrontResult
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.pipeline.NewName
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Writing what the owner changed in the song view (SPEC-cover 13, SPEC-explicit 5 and 8). */
@RunWith(RobolectricTestRunner::class)
class OwnersWriteTest {
    private val uri = Uri.parse("content://media/external/audio/media/7")
    private val song = Song(uri, "Music/", "07 Gravity.mp3", "audio/mpeg", 1L, 1L)
    private val stamp = FileStamp(1_000, 1_700_000_000, 42)
    private val after = FileStamp(1_100, 1_700_000_100, 43)
    private val current = byteArrayOf(1)

    private val full = mutableMapOf<String, FrontResult>()
    private val fetched = mutableListOf<String>()
    private val archive =
        object : CoverArchive {
            override fun front(groupId: String, releaseId: String) = FrontResult.NoneThere

            override fun small(groupId: String) = FrontResult.NoneThere

            override fun full(path: String): FrontResult {
                fetched += path
                return full[path] ?: FrontResult.NoneThere
            }
        }
    private val kept = mutableListOf<Pair<Uri, ByteArray?>>()
    private val remembered = mutableListOf<Triple<Uri, FileStamp, CoverRecalled>>()
    private val written = mutableListOf<SongResult>()
    private var answer: WriteResult = WriteResult.WRITTEN
    private val followed = mutableListOf<Triple<Uri, FileStamp, FileStamp>>()
    private val tempos = mutableListOf<Triple<Uri, FileStamp, UInt>>()

    private var asked = 0
    private val renamed = mutableListOf<Pair<Song, FileStamp>>()

    private val assignedTo = mutableListOf<Triple<Song, FileStamp, Assigned>>()

    private var keepFails = false
    private var writeFails = false

    private val owners =
        OwnersWrite(
            archive,
            current = {
                asked++
                current
            },
            keepBefore = { u, b ->
                if (keepFails) throw IOException("no space left")
                kept += u to b
            },
            remember = { u, s, r -> remembered += Triple(u, s, r) },
            rememberTempo = { u, s, bpm ->
                // The memory has gone along by then, or its measurement would be lost.
                assertEquals(1, followed.size)
                tempos += Triple(u, s, bpm)
            },
            write = {
                if (writeFails) throw IOException("cannot be opened")
                written += it
                answer to after.takeIf { answer in setOf(WriteResult.WRITTEN, WriteResult.FAILED) }
            },
            // A picture of 9 is too large: it is made the picture 4.
            prepare = { if (it[0] == 9.toByte()) byteArrayOf(4) else it },
            follow = { u, b, a -> followed += Triple(u, b, a) },
            assigned = { s, st, said ->
                assertEquals(1, followed.size)
                assignedTo += Triple(s, st, said)
            },
            newName = { s, st ->
                // What is forgotten is forgotten at the new stamp, after the memories went along.
                assertEquals(1, followed.size)
                renamed += s to st
            },
        )

    private fun keep(candidate: Candidate) = runBlocking {
        owners.keep(song, stamp, OwnersChoice(candidate))
    }

    private fun mark(on: Boolean, cover: Candidate? = null) = runBlocking {
        owners.keep(song, stamp, OwnersChoice(cover, on))
    }

    private val changed = OwnersResult(listOf(ChangedPart.COVER))

    private fun notWritten(why: NotWrittenWhy) =
        OwnersResult(emptyList(), listOf(NotWritten(listOf(ChangedPart.COVER), why)))

    @Test
    fun aPictureFromTheSwipeIsWrittenAndTheSongIsTheOwnersFromThen() {
        assertEquals(changed, keep(Candidate.BeforeApp(byteArrayOf(2))))
        assertArrayEquals(byteArrayOf(2), written.single().cover)
        assertEquals(stamp, written.single().stamp)
        // The cover the song had is kept as the one before the app (rule 9).
        assertEquals(uri, kept.single().first)
        assertArrayEquals(current, kept.single().second)
        assertEquals(Triple(uri, after, CoverRecalled.KeptByOwner), remembered.single())
    }

    @Test
    fun theOtherMemoriesFollowTheOwnersWriteSoTheJobDoesNotStartOver() {
        // Lesson of 2026-12-03: the app's own write must not read as a change from outside.
        keep(Candidate.BeforeApp(byteArrayOf(2)))
        assertEquals(listOf(Triple(uri, stamp, after)), followed)
    }

    @Test
    fun theMemoriesFollowAFailedWriteTooBecauseTheCopyThatWentBackHasANewStamp() {
        answer = WriteResult.FAILED
        assertEquals(
            notWritten(NotWrittenWhy.FAILED),
            keep(Candidate.BeforeApp(byteArrayOf(2))),
        )
        assertEquals(listOf(Triple(uri, stamp, after)), followed)
        // What the owner wanted is not in the file, so it is not remembered as theirs.
        assertEquals(emptyList<Any>(), remembered)
    }

    @Test
    fun anArchivesCoverIsFetchedLargeForTheWrite() {
        full["release/r"] = FrontResult.Found(byteArrayOf(3))
        val change =
            keep(Candidate.FromArchive(byteArrayOf(30), "release/r", "Dirty Wings", 2007, false))
        assertEquals(changed, change)
        assertEquals(listOf("release/r"), fetched)
        assertArrayEquals(byteArrayOf(3), written.single().cover)
    }

    @Test
    fun aLargePictureIsMadeSmallerFirst() {
        keep(Candidate.OwnPicture(byteArrayOf(9)))
        assertArrayEquals(byteArrayOf(4), written.single().cover)
    }

    @Test
    fun withoutTheArchivesPictureNothingIsWritten() {
        full["release/r"] = FrontResult.TryLater("network: down")
        val change =
            keep(Candidate.FromArchive(byteArrayOf(30), "release/r", "Dirty Wings", 2007, false))
        assertEquals(notWritten(NotWrittenWhy.NO_PICTURE), change)
        assertEquals(emptyList<SongResult>(), written)
        assertEquals(emptyList<Any>(), remembered)
    }

    @Test
    fun aWriteThatDidNotHappenSaysWhyAndRemembersNothing() {
        answer = WriteResult.CHANGED
        assertEquals(
            notWritten(NotWrittenWhy.CHANGED),
            keep(Candidate.BeforeApp(byteArrayOf(2))),
        )
        assertEquals(emptyList<Any>(), remembered)
    }

    @Test
    fun withoutRoomForTheCoverBeforeNothingIsWrittenAndTheOwnerIsTold() {
        // Review of release 3, finding 10: the exception ended the app.
        keepFails = true
        assertEquals(
            notWritten(NotWrittenWhy.NO_ROOM),
            keep(Candidate.OwnPicture(byteArrayOf(2))),
        )
        assertEquals(emptyList<SongResult>(), written)
    }

    @Test
    fun aWriteThatThrowsIsToldAsNotWritten() {
        writeFails = true
        assertEquals(
            notWritten(NotWrittenWhy.FAILED),
            keep(Candidate.OwnPicture(byteArrayOf(2))),
        )
        assertEquals(emptyList<Any>(), remembered)
        assertEquals(emptyList<Any>(), followed)
    }

    @Test
    fun theFilesOwnCoverIsNotWrittenAgain() {
        assertNull(keep(Candidate.InFile(current)))
        assertEquals(emptyList<SongResult>(), written)
    }

    @Test
    fun theMarkAloneIsOneWriteThatLeavesTheCoverAsItWas() {
        assertEquals(OwnersResult(listOf(ChangedPart.MARKED_EXPLICIT)), mark(true))
        assertEquals(true, written.single().explicit)
        assertNull(written.single().cover)
        assertEquals(listOf(Triple(uri, stamp, after)), followed)
        // The cover is neither the owner's choice now nor kept as one before the app.
        assertEquals(emptyList<Any>(), remembered)
        assertEquals(emptyList<Any>(), kept)
        assertEquals(0, asked)
        assertEquals(OwnersResult(listOf(ChangedPart.UNMARKED_EXPLICIT)), mark(false))
        assertEquals(false, written.last().explicit)
    }

    @Test
    fun theTempoIsWrittenWithTheRestAndIsTheOwnersFromThen() {
        val choice = OwnersChoice(explicit = true, bpm = 98u)
        assertEquals(
            OwnersResult(listOf(ChangedPart.MARKED_EXPLICIT, ChangedPart.BPM)),
            runBlocking { owners.keep(song, stamp, choice) },
        )
        assertEquals(98u, written.single().bpm)
        assertEquals(true, written.single().explicit)
        assertEquals(listOf(Triple(uri, after, 98u)), tempos)
    }

    @Test
    fun aTempoThatWasNotWrittenIsNotTheOwners() {
        answer = WriteResult.FAILED
        assertEquals(
            OwnersResult(
                emptyList(),
                listOf(NotWritten(listOf(ChangedPart.BPM), NotWrittenWhy.FAILED)),
            ),
            runBlocking { owners.keep(song, stamp, OwnersChoice(bpm = 98u)) },
        )
        assertEquals(emptyList<Any>(), tempos)
    }

    @Test
    fun coverAndMarkAreOneWrite() {
        assertEquals(
            OwnersResult(listOf(ChangedPart.COVER, ChangedPart.MARKED_EXPLICIT)),
            mark(true, Candidate.BeforeApp(byteArrayOf(2))),
        )
        assertArrayEquals(byteArrayOf(2), written.single().cover)
        assertEquals(true, written.single().explicit)
        assertEquals(Triple(uri, after, CoverRecalled.KeptByOwner), remembered.single())
        assertEquals(1, followed.size)
    }

    @Test
    fun aWriteOfBothThatDidNotHappenNamesBoth() {
        answer = WriteResult.NO_ROOM
        assertEquals(
            OwnersResult(
                emptyList(),
                listOf(
                    NotWritten(
                        listOf(ChangedPart.COVER, ChangedPart.UNMARKED_EXPLICIT),
                        NotWrittenWhy.NO_ROOM,
                    ),
                ),
            ),
            mark(false, Candidate.BeforeApp(byteArrayOf(2))),
        )
        assertEquals(emptyList<Any>(), followed)
        assertEquals(emptyList<Any>(), remembered)
    }

    @Test
    fun theMarkDoesNotWaitForAPictureThatCannotBeFetched() {
        val lost = Candidate.FromArchive(byteArrayOf(30), "release/r", "Dirty Wings", 2007, false)
        assertEquals(
            OwnersResult(
                listOf(ChangedPart.MARKED_EXPLICIT),
                listOf(NotWritten(listOf(ChangedPart.COVER), NotWrittenWhy.NO_PICTURE)),
            ),
            mark(true, lost),
        )
        assertNull(written.single().cover)
        assertEquals(emptyList<Any>(), remembered)
    }

    @Test
    fun everythingRememberedOfTheSongGoesAlongWithTheOwnersWrite() {
        // Lesson of 2026-12-03: what the job asks before it starts on a song reads the same after
        // the app's own write as before it, so the next run leaves the song alone.
        val database =
            QueueDatabase(RuntimeEnvironment.getApplication(), "owner-${System.nanoTime()}.db")
        val identity =
            Recalled.Found(
                Identity(
                    "r",
                    "Song",
                    "Band",
                    Release("x", "g", "LP", 1990u, 3u),
                    Via.TEXT,
                    emptyList(),
                ),
            )
        PipelineMemory(database).remember(uri, stamp, Memory.Failed)
        IdentityMemory(database).remember(uri, stamp, identity)
        CoverMemory(database).remember(uri, stamp, CoverRecalled.Done("LP"))
        memoriesFollow(database)(uri, stamp, after)
        assertEquals(Memory.Failed, PipelineMemory(database).recall(uri, after))
        assertEquals(identity, IdentityMemory(database).recall(uri, after))
        assertEquals(CoverRecalled.Done("LP"), CoverMemory(database).recall(uri, after))
        // A change from outside is still one.
        assertEquals(CoverRecalled.New, CoverMemory(database).recall(uri, stamp))
        database.close()
    }

    // ---- "Use" of a suggested name (SPEC-names 8 and 10) ----

    private val names = NewNames("Gravity", "The Band")

    @Test
    fun aNameTakenWithUseIsWrittenWithTheRestAsOneWrite() {
        val choice = OwnersChoice(explicit = true, names = names)
        assertEquals(
            OwnersResult(listOf(ChangedPart.MARKED_EXPLICIT, ChangedPart.NAME)),
            runBlocking { owners.keep(song, stamp, choice) },
        )
        assertEquals(names, written.single().names)
        assertEquals(true, written.single().explicit)
        assertEquals(listOf(song to after), renamed)
    }

    @Test
    fun aNameThatWasNotWrittenStartsNothing() {
        answer = WriteResult.UNSUPPORTED
        assertEquals(
            OwnersResult(
                emptyList(),
                listOf(NotWritten(listOf(ChangedPart.NAME), NotWrittenWhy.UNSUPPORTED)),
            ),
            runBlocking { owners.keep(song, stamp, OwnersChoice(names = names)) },
        )
        assertEquals(emptyList<Any>(), renamed)
    }

    @Test
    fun aWriteWithoutANameIsNoNewName() {
        mark(true)
        assertEquals(emptyList<Any>(), renamed)
    }

    // ---- The count of failed further LRCLIB requests (SPEC-lyrics-artist-fallback 9) ----

    /** The owner's write with the real memories, as the song view wires it. */
    private fun withRealMemories(database: QueueDatabase): OwnersWrite =
        OwnersWrite(
            archive,
            current = { current },
            keepBefore = { _, _ -> },
            remember = { _, _, _ -> },
            rememberTempo = { _, _, _ -> },
            write = { result ->
                written += result
                WriteResult.WRITTEN to after
            },
            follow = memoriesFollow(database),
            newName =
                NewName(
                    PipelineMemory(database),
                    IdentityMemory(database),
                    CoverMemory(database),
                    GenreMoodMemory(database),
                    {},
                    {},
                )::written,
        )

    private fun countedFailures(database: QueueDatabase): Int =
        database.readableDatabase
            .rawQuery("SELECT later_failures FROM pipeline WHERE uri = ?", arrayOf(uri.toString()))
            .use { if (it.moveToFirst()) it.getInt(0) else -1 }

    private fun songWithTwoCountedDays(database: QueueDatabase) {
        val memory = PipelineMemory(database)
        memory.beginAttempt(uri, stamp)
        memory.countFurtherFailure(uri, stamp, 20_000L)
        memory.countFurtherFailure(uri, stamp, 20_001L)
        memory.endAttempt(uri)
        assertEquals(2, countedFailures(database))
    }

    @Test
    fun theOwnersNewTitleOrArtistStartsTheCountOverAtTheStampAfterTheWrite() {
        val database =
            QueueDatabase(RuntimeEnvironment.getApplication(), "owner-${System.nanoTime()}.db")
        songWithTwoCountedDays(database)
        runBlocking { withRealMemories(database).keep(song, stamp, OwnersChoice(names = names)) }
        // The row went along to the new stamp, and was reset there.
        assertEquals(0, countedFailures(database))
        assertEquals(Memory.New, PipelineMemory(database).recall(uri, after))
        database.close()
    }

    @Test
    fun everyOtherChangeOfTheOwnerKeepsTheCountAtTheNewStamp() {
        // The app's own write of anything but a name must not start the count over (CLAUDE.md,
        // "Triggers"): the cover, the tempo and the explicit mark, alone and together.
        val choices =
            listOf(
                OwnersChoice(cover = Candidate.BeforeApp(byteArrayOf(2))),
                OwnersChoice(bpm = 120u),
                OwnersChoice(explicit = true),
                OwnersChoice(Candidate.BeforeApp(byteArrayOf(2)), true, 120u),
            )
        for ((index, choice) in choices.withIndex()) {
            val database =
                QueueDatabase(RuntimeEnvironment.getApplication(), "owner-${System.nanoTime()}.db")
            songWithTwoCountedDays(database)
            runBlocking { withRealMemories(database).keep(song, stamp, choice) }
            assertEquals("choice $index", 2, countedFailures(database))
            // The row is at the new stamp: it moved along, and the same day counts nothing.
            assertEquals(null, PipelineMemory(database).countFurtherFailure(uri, after, 20_001L))
            database.close()
        }
    }

    private val chosen = Identity("r1", "Song", "Band", null, Via.TEXT, emptyList())

    private fun assign(assigned: Assigned, cover: Candidate? = null) = runBlocking {
        val names = NewNames("Song", "Band")
        owners.keep(song, stamp, OwnersChoice(cover, names = names, assigned = assigned))
    }

    @Test
    fun aMatchIsWrittenInOneWriteAndRememberedAtTheNewStamp() {
        full["release-group/g"] = FrontResult.Found(byteArrayOf(3))
        val tags = BasicTags(null, null, "LP", 2019u, 3u)
        val front = Candidate.FromArchive(byteArrayOf(30), "release-group/g", "LP", 2019, false)
        val result = assign(Assigned(chosen, tags), front)
        assertEquals(
            OwnersResult(listOf(ChangedPart.COVER, ChangedPart.NAME, ChangedPart.ALBUM)),
            result,
        )
        assertEquals(tags, written.single().basic)
        assertArrayEquals(byteArrayOf(3), written.single().cover)
        assertEquals(listOf(Triple(song, after, Assigned(chosen, tags))), assignedTo)
        // The name's own follow-up is part of it, not a second one.
        assertEquals(emptyList<Any>(), renamed)
    }

    @Test
    fun aCoverThatCannotBeHadDoesNotHoldBackTheRestOfAMatch() {
        full["release-group/g"] = FrontResult.TryLater("network: down")
        val front = Candidate.FromArchive(byteArrayOf(30), "release-group/g", "LP", 2019, false)
        val result = assign(Assigned(chosen), front)!!
        assertEquals(listOf(ChangedPart.NAME), result.written)
        assertEquals(
            listOf(NotWritten(listOf(ChangedPart.COVER), NotWrittenWhy.NO_PICTURE)),
            result.not,
        )
        assertEquals(1, assignedTo.size)
    }

    @Test
    fun aMatchThatWasNotWrittenIsNotRemembered() {
        answer = WriteResult.CHANGED
        val result = assign(Assigned(null))!!
        assertEquals(
            listOf(NotWritten(listOf(ChangedPart.NAME), NotWrittenWhy.CHANGED)),
            result.not,
        )
        assertEquals(emptyList<Any>(), assignedTo)
    }

    @Test
    fun aChoiceForAFileThatIsNotTheOneShownIsNotWritten() {
        val front = Candidate.OwnPicture(byteArrayOf(2))
        val choice =
            OwnersChoice(
                front,
                names = NewNames("Song", null),
                assigned = Assigned(chosen, BasicTags(null, null, "LP", null, null)),
            )
        val parts = listOf(ChangedPart.COVER, ChangedPart.NAME, ChangedPart.ALBUM)
        assertEquals(
            OwnersResult(emptyList(), listOf(NotWritten(parts, NotWrittenWhy.CHANGED))),
            owners.behind(choice),
        )
        assertEquals(emptyList<SongResult>(), written)
    }
}
