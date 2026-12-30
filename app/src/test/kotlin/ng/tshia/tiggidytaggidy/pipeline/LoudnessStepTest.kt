package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.LoudnessException
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.TrackGain
import ng.tshia.tiggidytaggidy.cover.CoverOrigin
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.loudness.LoudnessMemory
import ng.tshia.tiggidytaggidy.loudness.Measured
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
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

/** The loudness in the job (SPEC-more-tags 7 to 11), with a fake measurement. */
@RunWith(RobolectricTestRunner::class)
class LoudnessStepTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val memory = LoudnessMemory(db)
    private val pipelineMemory = PipelineMemory(db)
    private val song = Song(TestRows.uri(1), "Music/", "a.mp3", "audio/mpeg", 1, 1)
    private val before = FileStamp(1_000, 1, 1)
    private val after = FileStamp(1_200, 2, 2)
    private val gain = TrackGain(-650, 988_553u)

    private var bar = setOf(BarItem.LOUDNESS)
    private var plugged = true
    private var heard: () -> TrackGain? = { gain }
    private var measured = 0
    private var open = true
    private var broken: TagsException? = null
    private var settled = false
    private val index = mutableListOf<IndexedSong>()
    private var othersDue = listOf<Uri>()

    private val others =
        object : SongExtras {
            var pending: PendingExtras? = null
            var wanted = false
            val written = mutableListOf<ExtrasFound.Write?>()

            override fun wanted() = wanted

            override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?) = pending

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
        LoudnessDue(
            memory,
            { index },
            { uri, stamp -> pipelineMemory.recall(uri, stamp) == Memory.Failed },
            { bar },
            { _, _, item -> settled && item == SuggestionItem.LOUDNESS },
        )

    private val atWork = SongAtWork()

    private val step =
        LoudnessStep(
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
                open
            },
            atWork = atWork,
        )

    @After fun tearDown() = db.close()

    private fun find() = step.read(song, before, 7)?.find()

    private fun remembered(stamp: FileStamp = before) = memory.recall(song.uri, stamp)

    @Test
    fun anEmptyFieldGetsTheMeasurement() {
        assertEquals(gain, (find() as ExtrasFound.Write).trackGain)
        assertEquals(Measured.Loudness(gain), remembered())
    }

    @Test
    fun aFieldWithAnyTextIsNeitherMeasuredNorWrittenAndIsSettled() {
        open = false
        assertNull(find())
        assertEquals(0, measured)
        assertEquals(Measured.None, remembered())
    }

    @Test
    fun aMeasuredSongIsNotMeasuredAgainAndItsValueIsStillWritten() {
        // As after a run that could not write it.
        memory.remember(song.uri, before, Measured.Loudness(gain))
        assertEquals(gain, (find() as ExtrasFound.Write).trackGain)
        assertEquals(0, measured)
        // The field was filled from elsewhere meanwhile: what was measured stays remembered.
        open = false
        assertNull(find())
        assertEquals(Measured.Loudness(gain), remembered())
    }

    @Test
    fun theLoudnessGoesWithWhatTheOthersFoundAndWithWhatIsStillDue() {
        val basic = BasicTags(null, null, "LP", null, null)
        val album = listOf(TestRows.uri(2))
        val cover = byteArrayOf(1)
        others.pending = PendingExtras {
            ExtrasFound.Write(
                basic,
                cover,
                "Hits",
                album,
                98u,
                "Other LP",
                listOf("Hardstyle"),
                listOf("Dark"),
                "Cover Art Archive: HTTP 503",
                coverOrigin = CoverOrigin.ALBUM,
            )
        }
        val found = find() as ExtrasFound.Write
        assertEquals(gain, found.trackGain)
        assertEquals(basic, found.basic)
        assertSame(cover, found.cover)
        assertEquals("Hits", found.replaced)
        assertEquals(album, found.album)
        assertEquals(98u, found.bpm)
        assertEquals("Other LP", found.standIn)
        assertEquals(CoverOrigin.ALBUM, found.coverOrigin)
        assertEquals(listOf("Hardstyle"), found.genres)
        assertEquals(listOf("Dark"), found.moods)
        assertEquals("Cover Art Archive: HTTP 503", found.later)
    }

    @Test
    fun whenAServiceHasNoAnswerNowTheLoudnessIsWrittenAnyway() {
        others.pending = PendingExtras { ExtrasFound.TryLater("MusicBrainz: HTTP 503") }
        val found = find() as ExtrasFound.Write
        assertEquals(gain, found.trackGain)
        assertEquals("MusicBrainz: HTTP 503", found.later)
    }

    @Test
    fun theLaterStepsKeepTheLoudness() {
        val found = (find() as ExtrasFound.Write).withBpm(98u).withLater("later")
        assertEquals(gain, found.trackGain)
        assertEquals(98u, found.bpm)
    }

    @Test
    fun withoutTheChargerNothingIsMeasuredOrWrittenAndTheOthersGoOn() {
        plugged = false
        others.pending = PendingExtras { ExtrasFound.Nothing }
        assertSame(others.pending, step.read(song, before, 7))
        assertEquals(0, measured)
        assertFalse(step.wanted())
        others.wanted = true
        assertTrue(step.wanted())
        // Read again for every song.
        plugged = true
        assertEquals(gain, (find() as ExtrasFound.Write).trackGain)
    }

    @Test
    fun offTheBarNothingIsMeasured() {
        bar = setOf(BarItem.BPM)
        assertNull(find())
        assertEquals(0, measured)
        assertFalse(step.wanted())
    }

    @Test
    fun aWaitingSuggestionOrANoSettlesTheItem() {
        settled = true
        val _ = row(1)
        assertNull(find())
        assertEquals(0, measured)
        assertEquals(emptyList<Uri>(), step.due())
    }

    @Test
    fun aSongThatCannotBeMeasuredIsRememberedAndNotTriedAgain() {
        for ((answer, expected) in
            listOf<Pair<() -> TrackGain?, Measured>>(
                { null } to Measured.None,
                { throw LoudnessException.Damaged("no frame") } to Measured.None,
                { throw LoudnessException.Unsupported("opus") } to Measured.Unsupported,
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
    fun aTagThatCannotBeWalkedCostsTheSongItsLoudnessOnly() {
        broken = TagsException.Unsupported("the ID3 tag cannot be checked")
        assertNull(find())
        assertEquals(Measured.None, remembered())
        memory.forget(song.uri)
        broken = TagsException.Io("read error")
        assertThrows(TagsException.Io::class.java) { step.read(song, before, 7) }
        // A file that could not be read now is no answer: it is asked again.
        assertEquals(Measured.NotYet, remembered())
    }

    private fun row(id: Int, origin: Origin = Origin.NEW) =
        TestRows.complete(id).copy(origin = origin, trackGain = null).also { index += it }

    @Test
    fun everySongWithoutALoudnessIsDueWithAChargerOnly() {
        val new = row(1)
        val old = row(2, Origin.BACKLOG)
        val done = row(3)
        memory.remember(done.uri, done.stamp, Measured.None)
        index += TestRows.complete(4)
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
        pipelineMemory.remember(failed.uri, failed.stamp, Memory.Failed)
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
            open = false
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
    fun theAppsOwnWriteOfTheLoudnessDoesNotMakeTheSongBeMeasuredAgain() {
        val files = Files()
        val _ = process(files)
        assertEquals(gain, files.batches.single().trackGain)
        assertEquals(Measured.Loudness(gain), remembered(after))
        assertEquals(1, others.written.size)
        // The index read the file again after the write; the next run finds nothing to do.
        index += TestRows.complete(1).copy(uri = song.uri, stamp = after, trackGain = -650)
        assertEquals(emptyList<Uri>(), step.due())
        val _ = process(files)
        assertEquals(1, measured)
        assertEquals(1, files.batches.size)
    }

    @Test
    fun aValueThatCouldNotBeWrittenIsWrittenByTheNextRunWithoutMeasuring() {
        val files = Files().apply { result = WriteResult.NO_ROOM }
        index += TestRows.complete(1).copy(uri = song.uri, stamp = before, trackGain = null)
        val _ = process(files)
        // Work left: a song that is not handed over again would keep its gap for good.
        assertEquals(listOf(song.uri), step.due())
        files.result = WriteResult.WRITTEN
        val _ = process(files)
        assertEquals(listOf<TrackGain?>(gain, gain), files.batches.map { it.trackGain })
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
    fun theViewIsToldThatTheLoudnessIsMeasuredAndWhetherOneWasFound() {
        var meanwhile: Map<WorkStep, StepState>? = null
        heard = {
            meanwhile = atWork.current.value?.steps
            gain
        }
        val found = atWork.during(song) { find() }
        assertEquals(mapOf(WorkStep.LOUDNESS to StepState.RUNNING), meanwhile)
        assertEquals(mapOf(WorkStep.LOUDNESS to StepState.FOUND), found)
        assertEquals(emptyMap<WorkStep, StepState>(), atWork.during(song) { find() })
        heard = { null }
        val nothing = atWork.during(song) { step.read(song, after, 7)?.find() }
        assertEquals(mapOf(WorkStep.LOUDNESS to StepState.NOTHING), nothing)
    }
}
