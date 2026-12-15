package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.os.ParcelFileDescriptor
import java.io.File
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.QualityException
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import ng.tshia.tiggidytaggidy.quality.Examined
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * A song the job leaves alone, because it failed or the owner took its change back, is still
 * checked for damage and fake quality, once per file stamp, with no lookup, no write and no change
 * to its state (SPEC-quality-check 8). The job's real `Pipeline`, `QualityStep` and memories; the
 * check and the file are fakes.
 */
@RunWith(RobolectricTestRunner::class)
class QualityLeftAloneTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val pipelineMemory = PipelineMemory(db)
    private val qualityMemory = QualityMemory(db)
    private val stamp = FileStamp(10, 20, 30)
    private val song = Song(TestRows.uri(1), "Download/", "a.flac", "audio/flac", 1, 1)
    private val fake = DeepCheck.Checked(16_100u, 2u, false)

    private var plugged = true
    private var checks = 0
    private var answer: () -> DeepCheck = { fake }
    private var opened = 0
    private val batches = mutableListOf<List<SongResult>>()
    private var lookups = 0

    private val others =
        object : SongExtras {
            var reads = 0
            var writtenCalls = 0

            override fun read(
                song: Song,
                stamp: FileStamp,
                fd: Int,
                names: NewNames?,
            ): PendingExtras? {
                reads++
                return null
            }

            override fun written(
                song: Song,
                before: FileStamp,
                after: FileStamp?,
                found: ExtrasFound.Write?,
            ) {
                writtenCalls++
            }
        }

    private val index = mutableListOf<IndexedSong>()
    private val due = QualityDue(qualityMemory, { index })

    private val step =
        QualityStep(
            others,
            { emptyList() },
            due,
            qualityMemory,
            { plugged },
            check = {
                checks++
                answer()
            },
        )

    private val library =
        object : Library {
            override fun openForReading(song: Song): OpenedSong {
                opened++
                val file = File(folder.root, "song.flac").apply { writeBytes(byteArrayOf(1)) }
                val descriptor =
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                return OpenedSong(song, descriptor, stamp)
            }

            override suspend fun write(batch: List<SongResult>): WriteOutcome {
                batches += batch
                return WriteOutcome(emptyMap())
            }
        }

    private val pipeline =
        Pipeline(
            gated(library),
            { _, _, _, _ ->
                lookups++
                LookupResult.Answer(Found.NotFound)
            },
            pipelineMemory,
            extras = step,
        )

    @After fun tearDown() = db.close()

    private fun indexed() {
        index += TestRows.complete(1).copy(stamp = stamp)
    }

    private fun runTwice() = runBlocking {
        assertEquals(SinkResult.SKIPPED, pipeline.process(song))
        assertEquals(SinkResult.SKIPPED, pipeline.process(song))
    }

    private fun assertLeftAloneAsBefore() {
        assertEquals(0, lookups)
        assertTrue("no write", batches.isEmpty())
        assertEquals(0, others.reads)
        assertEquals(0, others.writtenCalls)
    }

    @Test
    fun aFailedSongIsCheckedOnceAndStaysFailed() {
        pipelineMemory.remember(song.uri, stamp, Memory.Failed)
        indexed()
        assertEquals(listOf(song.uri), due.songs())
        runTwice()
        assertEquals(1, checks)
        assertEquals(Examined.Done(fake), qualityMemory.recall(song.uri, stamp))
        assertEquals(Memory.Failed, pipelineMemory.recall(song.uri, stamp))
        assertEquals(emptyList<android.net.Uri>(), due.songs())
        assertLeftAloneAsBefore()
    }

    @Test
    fun aTakenBackSongIsCheckedOnceAndStaysTakenBack() {
        pipelineMemory.rememberTakenBack(song.uri, stamp)
        indexed()
        assertEquals(listOf(song.uri), due.songs())
        runTwice()
        assertEquals(1, checks)
        assertEquals(Examined.Done(fake), qualityMemory.recall(song.uri, stamp))
        assertTrue(pipelineMemory.isTakenBack(song.uri, stamp))
        assertEquals(emptyList<android.net.Uri>(), due.songs())
        assertLeftAloneAsBefore()
    }

    @Test
    fun aTakingBackThatHasNoStampYetIsSettledAndCheckedToo() {
        pipelineMemory.rememberTakingBack(song.uri)
        indexed()
        runTwice()
        assertEquals(1, checks)
        assertTrue(pipelineMemory.isTakenBack(song.uri, stamp))
        assertLeftAloneAsBefore()
    }

    @Test
    fun unpluggedNothingIsCheckedAndTheSongStaysDue() {
        plugged = false
        pipelineMemory.remember(song.uri, stamp, Memory.Failed)
        indexed()
        runTwice()
        assertEquals(0, checks)
        assertEquals(Examined.NotYet, qualityMemory.recall(song.uri, stamp))
        assertEquals(listOf(song.uri), due.songs())
        // Plugged in again, the next run checks it.
        plugged = true
        runTwice()
        assertEquals(1, checks)
        assertLeftAloneAsBefore()
    }

    @Test
    fun aFileThatCannotBeReadIsSettledForItsStampAndNotDueAgain() {
        answer = { throw QualityException.Io("read error") }
        pipelineMemory.remember(song.uri, stamp, Memory.Failed)
        indexed()
        runTwice()
        assertEquals(1, checks)
        assertEquals(Examined.Unsupported, qualityMemory.recall(song.uri, stamp))
        assertEquals(emptyList<android.net.Uri>(), due.songs())
        assertEquals(Memory.Failed, pipelineMemory.recall(song.uri, stamp))
        assertLeftAloneAsBefore()
    }

    @Test
    fun aCheckThatThrowsIsSettledForItsStampAndNotDueAgain() {
        answer = { error("a panic in the core") }
        pipelineMemory.rememberTakenBack(song.uri, stamp)
        indexed()
        runTwice()
        assertEquals(1, checks)
        assertEquals(Examined.Unsupported, qualityMemory.recall(song.uri, stamp))
        assertEquals(emptyList<android.net.Uri>(), due.songs())
        assertTrue(pipelineMemory.isTakenBack(song.uri, stamp))
        assertLeftAloneAsBefore()
    }

    /** Stands for the process dying within the check: nothing after the check's call runs. */
    private class ProcessDied : Error("the process died")

    @Test
    fun aCheckThatKillsTheProcessIsNotRunAgainByTheNextStepOverTheSameDatabase() {
        answer = { throw ProcessDied() }
        pipelineMemory.remember(song.uri, stamp, Memory.Failed)
        indexed()
        // Nothing after the check runs: the error is not caught, as a death is not.
        assertThrows(ProcessDied::class.java) { runBlocking { pipeline.process(song) } }
        assertEquals(1, checks)
        // The song was settled before the check began, so it is not due and nothing waits for it.
        assertEquals(Examined.Unsupported, qualityMemory.recall(song.uri, stamp))
        assertEquals(emptyList<android.net.Uri>(), due.songs())
        // The next run: a new step and new memories over the same database.
        val againMemory = QualityMemory(db)
        val againStep =
            QualityStep(
                others,
                { emptyList() },
                QualityDue(againMemory, { index }),
                againMemory,
                { true },
                check = {
                    checks++
                    fake
                },
            )
        val again =
            Pipeline(
                gated(library),
                { _, _, _, _ -> LookupResult.Answer(Found.NotFound) },
                PipelineMemory(db),
                extras = againStep,
            )
        runBlocking { assertEquals(SinkResult.SKIPPED, again.process(song)) }
        assertEquals(1, checks)
        assertEquals(Memory.Failed, pipelineMemory.recall(song.uri, stamp))
        assertLeftAloneAsBefore()
    }

    @Test
    fun aFormatThatCannotBeCheckedIsSettledAsForEveryOtherSong() {
        answer = { throw QualityException.Unsupported("opus") }
        pipelineMemory.remember(song.uri, stamp, Memory.Failed)
        indexed()
        runTwice()
        assertEquals(1, checks)
        assertEquals(Examined.Unsupported, qualityMemory.recall(song.uri, stamp))
    }

    @Test
    fun aChangeFromOutsideMakesTheSongDueAgain() {
        pipelineMemory.remember(song.uri, stamp, Memory.Failed)
        indexed()
        runTwice()
        index.clear()
        index += TestRows.complete(1).copy(stamp = stamp.copy(generationModified = 99))
        assertEquals(listOf(song.uri), due.songs())
    }
}
