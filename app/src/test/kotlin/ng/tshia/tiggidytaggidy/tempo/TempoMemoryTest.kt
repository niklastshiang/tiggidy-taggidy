package ng.tshia.tiggidytaggidy.tempo

import android.content.Context
import android.net.Uri
import java.io.File
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.TrackGain
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.cover.Kept
import ng.tshia.tiggidytaggidy.duplicates.SoundPrintMemory
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.Difference
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SafetyRow
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.library.dropLeftOut
import ng.tshia.tiggidytaggidy.library.dropMoreTags
import ng.tshia.tiggidytaggidy.loudness.LoudnessMemory
import ng.tshia.tiggidytaggidy.loudness.Measured
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.extrasFollow
import ng.tshia.tiggidytaggidy.pipeline.settledFollow
import ng.tshia.tiggidytaggidy.pipeline.undoFollow
import ng.tshia.tiggidytaggidy.quality.Examined
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.owner.memoriesFollow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What `tempo` remembers per song and file (SPEC-tempo rules 10 and 14). */
@RunWith(RobolectricTestRunner::class)
class TempoMemoryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "tempo-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var memory: TempoMemory
    private lateinit var found: CoversFound
    private lateinit var folder: File

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        memory = TempoMemory(db)
        folder = File(context.filesDir, "tempo-found-${System.nanoTime()}")
        found = CoversFound(db, folder)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
        folder.deleteRecursively()
    }

    private fun uri(id: Int) = Uri.parse("content://media/external/audio/media/$id")

    private val stamp = FileStamp(1_000, 1_700_000_000, 42)
    private val written = FileStamp(1_200, 1_700_000_100, 43)
    private val nothing = TempoRecalled()

    @Test
    fun whatWasHeardIsRecalledForTheFileAsItWas() {
        for (heard in listOf(Heard.Measured(97.62), Heard.NoTempo, Heard.Unsupported)) {
            memory.remember(uri(1), stamp, heard)
            assertEquals(TempoRecalled(heard), memory.recall(uri(1), stamp))
        }
        assertEquals(nothing, memory.recall(uri(1), stamp.copy(size = 1)))
        assertEquals(nothing, memory.recall(uri(1), stamp.copy(dateModified = 1)))
        assertEquals(nothing, memory.recall(uri(1), stamp.copy(generationModified = 1)))
        assertEquals(nothing, memory.recall(uri(2), stamp))
    }

    @Test
    fun theOwnersValueAndTheMeasurementStandSideBySide() {
        memory.rememberOwners(uri(1), stamp, 196u)
        assertEquals(TempoRecalled(Heard.NotYet, 196u), memory.recall(uri(1), stamp))
        memory.remember(uri(1), stamp, Heard.Measured(98.0))
        assertEquals(TempoRecalled(Heard.Measured(98.0), 196u), memory.recall(uri(1), stamp))
        memory.rememberOwners(uri(1), stamp, 49u)
        assertEquals(TempoRecalled(Heard.Measured(98.0), 49u), memory.recall(uri(1), stamp))
    }

    @Test
    fun aChangeFromOutsideStartsOver() {
        memory.remember(uri(1), stamp, Heard.Measured(98.0))
        memory.rememberOwners(uri(1), stamp, 196u)
        memory.remember(uri(1), written, Heard.NoTempo)
        assertEquals(TempoRecalled(Heard.NoTempo), memory.recall(uri(1), written))
    }

    @Test
    fun theMemoryGoesAlongFromTheStampItHoldsAndFromNoOther() {
        val recalled = TempoRecalled(Heard.Measured(98.0), 196u)
        memory.remember(uri(1), stamp, recalled.heard)
        memory.rememberOwners(uri(1), stamp, 196u)
        memory.follow(uri(1), stamp, written)
        assertEquals(recalled, memory.recall(uri(1), written))
        memory.follow(uri(1), stamp, FileStamp(5, 5, 5))
        assertEquals(recalled, memory.recall(uri(1), written))
    }

    @Test
    fun retryForgetsTheSongOnly() {
        memory.remember(uri(1), stamp, Heard.NoTempo)
        memory.remember(uri(2), stamp, Heard.NoTempo)
        memory.forget(uri(1))
        assertEquals(nothing, memory.recall(uri(1), stamp))
        assertEquals(TempoRecalled(Heard.NoTempo), memory.recall(uri(2), stamp))
    }

    private fun settle(uri: Uri, before: FileStamp, after: FileStamp) =
        settledFollow(db)(SafetyRow(1, uri, "c", before, SafetyRows.WRITING, "b", "a"), after)

    @Test
    fun aSettledWriteTakesTheLyricsMemoryAndTheKeptStampAlongAndASettledUndoIsAnUndo() {
        val song = Song(uri(1), "Music/", "a.mp3", "audio/mpeg", 1, 1)
        SongQueue(db).enqueue("external_primary", listOf(song), 1)
        // The count of the attempts goes along: a song whose write kills the app is left alone.
        repeat(3) { assertTrue(PipelineMemory(db).beginAttempt(uri(1), stamp)) }
        settle(uri(1), stamp, written)
        assertFalse(PipelineMemory(db).beginAttempt(uri(1), written))
        assertEquals(written, SongQueue(db).keptStamp(uri(1)))

        // The newest step went from "b" to "a"; a row that goes back from "a" to "b" is its undo.
        CoverMemory(db).remember(uri(1), stamp, CoverRecalled.KeptByOwner)
        val _ = UndoSteps(db).add(uri(1), "part", Difference(0, 0, 1, 1, "b", "a"))
        settledFollow(db)(
            SafetyRow(1, uri(1), "c", stamp, SafetyRows.WRITING, "a", "b"),
            written,
        )
        assertEquals(CoverRecalled.New, CoverMemory(db).recall(uri(1), written))
    }

    /**
     * CLAUDE.md, "Memories": the memory goes along in every path that writes the file. The job's is
     * in `TempoStepTest`, the paths here are the alignment service's, the owner's change with the
     * clean-up, the undo, and the settling of a write that did not end.
     */
    @Test
    fun everyPathThatWritesTheFileTakesTheMemoryAlong() {
        val gain = Measured.Loudness(TrackGain(-650, 988_553u))
        val paths =
            mapOf(
                "service" to extrasFollow(db),
                "owner, clean-up" to memoriesFollow(db),
                "undo" to undoFollow(db),
                "settling" to { uri, before, after -> settle(uri, before, after) },
            )
        for ((path, follow) in paths) {
            PipelineMemory(db).remember(uri(1), stamp, Memory.Failed)
            IdentityMemory(db).remember(uri(1), stamp, Recalled.Unsure("two"))
            CoverMemory(db).remember(uri(1), stamp, CoverRecalled.KeptByOwner)
            memory.remember(uri(1), stamp, Heard.Measured(98.0))
            LoudnessMemory(db).remember(uri(1), stamp, gain)
            QualityMemory(db).remember(uri(1), stamp, DeepCheck.Checked(16_100u, 2u, false))
            SoundPrintMemory(db).remember(uri(1), stamp, byteArrayOf(1, 2, 3, 4))
            found.remember(
                uri(1),
                stamp,
                listOf(Kept(Candidate.FromArchive(byteArrayOf(1), "release/r", "A", null, false))),
            )
            follow(uri(1), stamp, written)
            // SPEC-cover 13, from release 6 on: the covers found go along, an undo's included.
            assertEquals(path, 1, found.recall(uri(1), written).size)
            assertEquals(path, 0, found.recall(uri(1), stamp).size)
            assertEquals(path, Heard.Measured(98.0), memory.recall(uri(1), written).heard)
            // SPEC-more-tags 11: so does the loudness, and nothing is left behind.
            assertEquals(path, gain, LoudnessMemory(db).recall(uri(1), written))
            assertEquals(path, Measured.NotYet, LoudnessMemory(db).recall(uri(1), stamp))
            // SPEC-duplicates 11: the fingerprint, too.
            assertTrue(path, SoundPrintMemory(db).knows(uri(1), written))
            assertFalse(path, SoundPrintMemory(db).knows(uri(1), stamp))
            // SPEC-quality-check 5: the deep check's verdict goes along as well.
            assertEquals(
                path,
                Examined.Done(DeepCheck.Checked(16_100u, 2u, false)),
                QualityMemory(db).recall(uri(1), written),
            )
            assertEquals(
                path,
                Recalled.Unsure("two"),
                IdentityMemory(db).recall(uri(1), written),
            )
            // The undo leaves the cover's behind on purpose (SPEC-cover 11).
            assertEquals(
                path,
                if (path == "undo") CoverRecalled.New else CoverRecalled.KeptByOwner,
                CoverMemory(db).recall(uri(1), written),
            )
            CoverMemory(db).forget(uri(1))
            found.drop(uri(1))
            QualityMemory(db).forget(uri(1))
        }
    }

    @Test
    fun theUpgradeFromVersionTwelveKeepsTheSongsAndAddsTheTable() {
        CoverMemory(db).remember(uri(1), stamp, CoverRecalled.KeptByOwner)
        db.writableDatabase.execSQL("DROP TABLE tempo")
        db.writableDatabase.execSQL("DROP TABLE genre_mood")
        db.writableDatabase.execSQL("DROP TABLE suggestions")
        db.writableDatabase.execSQL("DROP TABLE declined")
        db.writableDatabase.execSQL("DROP TABLE run_journal")
        db.writableDatabase.execSQL("ALTER TABLE undo DROP COLUMN changes")
        db.writableDatabase.execSQL("ALTER TABLE songs DROP COLUMN requeues")
        dropLeftOut(db.writableDatabase)
        dropMoreTags(db.writableDatabase)
        db.writableDatabase.execSQL("DROP TABLE quality_check")
        db.writableDatabase.execSQL("DROP TABLE covers_found")
        db.writableDatabase.execSQL("ALTER TABLE pipeline DROP COLUMN later_failures")
        db.writableDatabase.execSQL("ALTER TABLE pipeline DROP COLUMN later_day")
        db.writableDatabase.version = 12
        db.close()
        db = QueueDatabase(context, name)
        memory = TempoMemory(db)
        assertEquals(CoverRecalled.KeptByOwner, CoverMemory(db).recall(uri(1), stamp))
        assertEquals(nothing, memory.recall(uri(1), stamp))
        memory.remember(uri(1), stamp, Heard.Measured(98.0))
        assertEquals(Heard.Measured(98.0), memory.recall(uri(1), stamp).heard)
    }
}
