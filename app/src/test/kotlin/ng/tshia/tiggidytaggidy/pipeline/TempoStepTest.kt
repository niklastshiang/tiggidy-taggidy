package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.TempoException
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.tempo.Heard
import ng.tshia.tiggidytaggidy.tempo.TempoMemory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The tempo in the job (SPEC-tempo 1 to 3, 7, 8, 10 to 14), with a fake measurement. */
@RunWith(RobolectricTestRunner::class)
class TempoStepTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val memory = TempoMemory(db)
    private val pipelineMemory = PipelineMemory(db)
    private val song = Song(TestRows.uri(1), "Music/", "a.mp3", "audio/mpeg", 1, 1)
    private val before = FileStamp(1_000, 1, 1)
    private val after = FileStamp(1_200, 2, 2)

    private var bar = setOf(BarItem.BPM)
    private var plugged = true
    private var heard: () -> Double? = { 97.6 }
    private var measured = 0
    private var empty = true
    private var broken: TagsException? = null
    private val index = mutableListOf<IndexedSong>()
    private var othersDue = listOf<Uri>()

    private val others =
        object : SongExtras {
            var pending: PendingExtras? = null
            var wanted = false
            val written = mutableListOf<ExtrasFound.Write?>()

            override fun wanted() = wanted

            val names = mutableListOf<NewNames?>()

            override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?) =
                pending.also {
                    this.names += names
                }

            override fun written(
                song: Song,
                before: FileStamp,
                after: FileStamp?,
                found: ExtrasFound.Write?,
            ) {
                written += found
            }
        }

    private val due =
        TempoDue(
            memory,
            { index },
            { uri, stamp -> pipelineMemory.recall(uri, stamp) == Memory.Failed },
            { bar },
        )

    private val atWork = SongAtWork()

    private val step =
        TempoStep(
            others,
            { othersDue },
            due,
            memory,
            { plugged },
            measure = {
                measured++
                heard()
            },
            isOpen = {
                broken?.let { throw it }
                empty
            },
            atWork = atWork,
        )

    @After fun tearDown() = db.close()

    private fun find() = step.read(song, before, 7)?.find()

    private fun remembered(stamp: FileStamp = before) = memory.recall(song.uri, stamp).heard

    @Test
    fun anEmptyFieldGetsTheMeasurementAsAWholeNumber() {
        assertEquals(98u, (find() as ExtrasFound.Write).bpm)
        assertEquals(Heard.Measured(97.6), remembered())
    }

    @Test
    fun aFieldWithAValueIsMeasuredAndNeverWritten() {
        empty = false
        assertNull(find())
        assertEquals(Heard.Measured(97.6), remembered())
    }

    @Test
    fun aMeasuredSongIsNotMeasuredAgainAndItsValueIsStillWritten() {
        // As after a run that could not write it.
        memory.remember(song.uri, before, Heard.Measured(120.4))
        assertEquals(120u, (find() as ExtrasFound.Write).bpm)
        assertEquals(0, measured)
    }

    @Test
    fun theTempoGoesWithWhatTheOthersFound() {
        val basic = BasicTags(null, null, "LP", null, null)
        val album = listOf(TestRows.uri(2))
        val cover = byteArrayOf(1)
        others.pending = PendingExtras {
            ExtrasFound.Write(basic, cover, "Hits", album, null, "LP")
        }
        val found = find() as ExtrasFound.Write
        assertEquals(98u, found.bpm)
        assertEquals(basic, found.basic)
        assertSame(cover, found.cover)
        assertEquals("Hits", found.replaced)
        assertEquals("LP", found.standIn)
        assertEquals(album, found.album)
    }

    @Test
    fun theGenreAndTheMoodOfTheOthersGoThroughTheTempoStep() {
        others.pending = PendingExtras {
            ExtrasFound.Write(
                null,
                null,
                null,
                emptyList(),
                genres = listOf("Hardstyle"),
                moods = listOf("Dark"),
            )
        }
        val found = find() as ExtrasFound.Write
        assertEquals(98u, found.bpm)
        assertEquals(listOf("Hardstyle"), found.genres)
        assertEquals(listOf("Dark"), found.moods)
    }

    @Test
    fun whenAServiceHasNoAnswerNowTheTempoIsWrittenAnywayAndTheRestStaysDue() {
        others.pending = PendingExtras { ExtrasFound.TryLater("MusicBrainz: HTTP 503") }
        val found = find() as ExtrasFound.Write
        assertEquals(98u, found.bpm)
        assertEquals("MusicBrainz: HTTP 503", found.later)
        assertEquals(Heard.Measured(97.6), remembered())
    }

    @Test
    fun whatTheOthersFoundAndWhatIsStillDueGoThroughTheTempoStepAsTheyAre() {
        others.pending = PendingExtras {
            ExtrasFound.Write(
                BasicTags(null, null, "LP", null, null),
                null,
                null,
                emptyList(),
                later = "Cover Art Archive: HTTP 503",
            )
        }
        val found = find() as ExtrasFound.Write
        assertEquals(98u, found.bpm)
        assertEquals("LP", found.basic?.album)
        assertEquals("Cover Art Archive: HTTP 503", found.later)
    }

    @Test
    fun withoutTheChargerNothingIsMeasuredOrWrittenAndTheOthersGoOn() {
        plugged = false
        others.pending = PendingExtras { ExtrasFound.Nothing }
        memory.remember(song.uri, before, Heard.Measured(120.0))
        assertSame(others.pending, step.read(song, before, 7))
        memory.forget(song.uri)
        assertSame(others.pending, step.read(song, before, 7))
        assertEquals(0, measured)
        assertFalse(step.wanted())
        // Read again for every song.
        plugged = true
        assertTrue(step.wanted())
        assertEquals(98u, (find() as ExtrasFound.Write).bpm)
    }

    @Test
    fun withBpmOffTheBarNothingIsMeasured() {
        bar = setOf(BarItem.COVER)
        assertNull(find())
        assertEquals(0, measured)
        assertFalse(step.wanted())
        others.wanted = true
        assertTrue(step.wanted())
    }

    @Test
    fun aSongThatCannotBeMeasuredIsRememberedAndNotTriedAgain() {
        for ((answer, expected) in
            listOf<Pair<() -> Double?, Heard>>(
                { null } to Heard.NoTempo,
                { throw TempoException.Damaged("no frame") } to Heard.NoTempo,
                { throw TempoException.Unsupported("opus") } to Heard.Unsupported,
            )) {
            memory.forget(song.uri)
            measured = 0
            heard = answer
            assertNull(find())
            assertNull(find())
            assertEquals(expected, remembered())
            assertEquals(1, measured)
        }
    }

    @Test
    fun aMeasurementThatBreaksIsLeftToTheCountOfAttempts() {
        heard = { error("a panic in the core") }
        assertThrows(IllegalStateException::class.java) { step.read(song, before, 7) }
        assertEquals(Heard.NotYet, remembered())
    }

    @Test
    fun aTagThatCannotBeWalkedCostsTheSongItsTempoOnly() {
        // Thrown on, it would mark the whole song as failed, its lyrics too.
        broken = TagsException.Unreadable("a broken frame")
        assertNull(find())
        assertEquals(Heard.Measured(97.6), remembered())
        broken = TagsException.Io("read error")
        assertThrows(TagsException.Io::class.java) { step.read(song, before, 7) }
    }

    private fun row(id: Int, origin: Origin = Origin.NEW) =
        TestRows.complete(id).copy(origin = origin).also { index += it }

    @Test
    fun everySongNotMeasuredYetIsDueWithAChargerOnly() {
        val new = row(1)
        val old = row(2, Origin.BACKLOG)
        val done = row(3)
        memory.remember(done.uri, done.stamp, Heard.NoTempo)
        othersDue = listOf(old.uri, TestRows.uri(9))
        assertEquals(listOf(old.uri, TestRows.uri(9), new.uri), step.due())
        plugged = false
        assertEquals(othersDue, step.due())
        // What waits for a charger does not depend on one, and existing songs only when wanted.
        assertEquals(listOf(new.uri, old.uri), due.songs())
        assertEquals(listOf(new.uri), due.songs(includeBacklog = false))
        bar = emptySet()
        assertEquals(emptyList<Uri>(), due.songs())
    }

    @Test
    fun aSongTheJobLeavesAloneIsNotDue() {
        val failed = row(1)
        val takenBack = row(2)
        pipelineMemory.remember(failed.uri, failed.stamp, Memory.Failed)
        pipelineMemory.rememberTakenBack(takenBack.uri, takenBack.stamp)
        assertEquals(emptyList<Uri>(), step.due())
    }

    private inner class Files : Library {
        var stamp = before
        var result = WriteResult.WRITTEN
        val batches = mutableListOf<SongResult>()

        override fun openForReading(song: Song): OpenedSong {
            val file = File(folder.root, "song.mp3").apply { writeBytes(byteArrayOf(1)) }
            val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            return OpenedSong(song, descriptor, stamp)
        }

        override suspend fun write(batch: List<SongResult>): WriteOutcome {
            batches += batch
            if (result != WriteResult.WRITTEN) return WriteOutcome(mapOf(song.uri to result))
            stamp = after
            empty = false
            return WriteOutcome(mapOf(song.uri to result), after = mapOf(song.uri to after))
        }
    }

    private fun process(files: Files) = runBlocking {
        Pipeline(
                gated(files),
                { _, _, _, _, _ -> LookupResult.NoQuery },
                pipelineMemory,
                readTags = {
                    SongTags("Song", "Band", null, null, 200_000u, LyricsState(null, null, false))
                },
                lyricsWanted = { false },
                extras = step,
            )
            .process(song)
    }

    @Test
    fun theAppsOwnWriteOfTheTempoDoesNotMakeTheSongBeMeasuredAgain() {
        val files = Files()
        val _ = process(files)
        assertEquals(98u, files.batches.single().bpm)
        assertEquals(Heard.Measured(97.6), remembered(after))
        assertEquals(1, others.written.size)
        // The index read the file again after the write; the next run finds nothing to do.
        index += TestRows.complete(1).copy(uri = song.uri, stamp = after)
        assertEquals(emptyList<Uri>(), step.due())
        val _ = process(files)
        assertEquals(1, measured)
        assertEquals(1, files.batches.size)
    }

    @Test
    fun aValueThatCouldNotBeWrittenIsWrittenByTheNextRunWithoutMeasuring() {
        val files = Files().apply { result = WriteResult.NO_ROOM }
        val _ = process(files)
        files.result = WriteResult.WRITTEN
        val _ = process(files)
        assertEquals(listOf<UInt?>(98u, 98u), files.batches.map { it.bpm })
        assertEquals(1, measured)
    }

    @Test
    fun aSongTheOwnerTookBackIsNotMeasured() {
        pipelineMemory.rememberTakenBack(song.uri, before)
        val files = Files()
        val _ = process(files)
        assertEquals(0, measured)
        assertTrue(files.batches.isEmpty())
    }

    @Test
    fun theNamesOfTheRunsWriteArePassedOnToTheOthers() {
        val names = NewNames("Song", null)
        step.read(song, before, -1, names)
        assertEquals(listOf<NewNames?>(names), others.names)
    }

    @Test
    fun theViewIsToldThatTheTempoIsMeasuredAndWhetherOneWasFound() {
        var meanwhile: Map<WorkStep, StepState>? = null
        heard = {
            meanwhile = atWork.current.value?.steps
            97.6
        }
        val found = atWork.during(song) { find() }
        assertEquals(mapOf(WorkStep.BPM to StepState.RUNNING), meanwhile)
        assertEquals(mapOf(WorkStep.BPM to StepState.FOUND), found)
        // Measured already: the step does not come, so it is not shown.
        assertEquals(emptyMap<WorkStep, StepState>(), atWork.during(song) { find() })
        memory.forget(song.uri)
        heard = { null }
        assertEquals(
            mapOf(WorkStep.BPM to StepState.NOTHING),
            atWork.during(song) { find() },
        )
    }
}
