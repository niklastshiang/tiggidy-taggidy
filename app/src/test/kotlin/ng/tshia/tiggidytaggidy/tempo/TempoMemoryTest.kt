package ng.tshia.tiggidytaggidy.tempo

import android.content.Context
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.extrasFollow
import ng.tshia.tiggidytaggidy.pipeline.undoFollow
import ng.tshia.tiggidytaggidy.shell.owner.memoriesFollow
import org.junit.After
import org.junit.Assert.assertEquals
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

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        memory = TempoMemory(db)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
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

    /**
     * CLAUDE.md, "Memories": the memory goes along in every path that writes the file. The job's is
     * in `TempoStepTest`, the paths here are the alignment service's, the owner's change with the
     * clean-up, and the undo.
     */
    @Test
    fun everyPathThatWritesTheFileTakesTheMemoryAlong() {
        val paths =
            mapOf(
                "service" to extrasFollow(db),
                "owner, clean-up" to memoriesFollow(db),
                "undo" to undoFollow(db),
            )
        for ((path, follow) in paths) {
            PipelineMemory(db).remember(uri(1), stamp, Memory.Failed)
            IdentityMemory(db).remember(uri(1), stamp, Recalled.Unsure("two"))
            CoverMemory(db).remember(uri(1), stamp, CoverRecalled.KeptByOwner)
            memory.remember(uri(1), stamp, Heard.Measured(98.0))
            follow(uri(1), stamp, written)
            assertEquals(path, Heard.Measured(98.0), memory.recall(uri(1), written).heard)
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
        }
    }

    @Test
    fun theUpgradeFromVersionTwelveKeepsTheSongsAndAddsTheTable() {
        CoverMemory(db).remember(uri(1), stamp, CoverRecalled.KeptByOwner)
        db.writableDatabase.execSQL("DROP TABLE tempo")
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
