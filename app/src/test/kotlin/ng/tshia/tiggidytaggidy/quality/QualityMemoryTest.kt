package ng.tshia.tiggidytaggidy.quality

import android.content.Context
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.library.Difference
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SafetyRow
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.extrasFollow
import ng.tshia.tiggidytaggidy.pipeline.settledFollow
import ng.tshia.tiggidytaggidy.pipeline.undoFollow
import ng.tshia.tiggidytaggidy.shell.owner.memoriesFollow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What `quality` remembers per song and file (SPEC-quality-check rules 1, 5 and 6). */
@RunWith(RobolectricTestRunner::class)
class QualityMemoryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "quality-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var memory: QualityMemory

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        memory = QualityMemory(db)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun uri(id: Int) = Uri.parse("content://media/external/audio/media/$id")

    private val stamp = FileStamp(1_000, 1_700_000_000, 42)
    private val written = FileStamp(1_200, 1_700_000_100, 43)
    private val fake = DeepCheck.Checked(16_100u, 0u, false)

    @Test
    fun whatWasFoundIsRecalledForTheFileAsItWasAndForNoOther() {
        for (found in
            listOf(fake, DeepCheck.Checked(null, 12u, false), DeepCheck.Checked(null, 0u, true))) {
            memory.remember(uri(1), stamp, found)
            assertEquals(Examined.Done(found), memory.recall(uri(1), stamp))
            assertEquals(found, memory.deep(uri(1), stamp))
        }
        assertEquals(Examined.NotYet, memory.recall(uri(1), stamp.copy(size = 1)))
        assertEquals(Examined.NotYet, memory.recall(uri(1), stamp.copy(dateModified = 1)))
        assertEquals(Examined.NotYet, memory.recall(uri(1), stamp.copy(generationModified = 1)))
        assertEquals(Examined.NotYet, memory.recall(uri(2), stamp))
        assertEquals(DeepCheck.NotChecked, memory.deep(uri(2), stamp))
    }

    @Test
    fun aFormatThatCannotBeCheckedIsRememberedAsSuchAndGivesNoCheck() {
        memory.rememberUnsupported(uri(1), stamp)
        assertEquals(Examined.Unsupported, memory.recall(uri(1), stamp))
        assertEquals(DeepCheck.NotChecked, memory.deep(uri(1), stamp))
        memory.remember(uri(1), stamp, fake)
        assertEquals(Examined.Done(fake), memory.recall(uri(1), stamp))
    }

    @Test
    fun aChangeFromOutsideReadsAsNothingRemembered() {
        memory.remember(uri(1), stamp, fake)
        assertEquals(Examined.NotYet, memory.recall(uri(1), written))
    }

    @Test
    fun theMemoryGoesAlongFromTheStampItHoldsAndFromNoOther() {
        memory.remember(uri(1), stamp, fake)
        memory.follow(uri(1), stamp, written)
        assertEquals(Examined.Done(fake), memory.recall(uri(1), written))
        assertEquals(Examined.NotYet, memory.recall(uri(1), stamp))
        memory.follow(uri(1), FileStamp(5, 5, 5), stamp)
        assertEquals(Examined.NotYet, memory.recall(uri(1), stamp))
    }

    @Test
    fun forgettingTouchesTheSongOnly() {
        memory.remember(uri(1), stamp, fake)
        memory.remember(uri(2), stamp, fake)
        memory.forget(uri(1))
        assertEquals(Examined.NotYet, memory.recall(uri(1), stamp))
        assertEquals(Examined.Done(fake), memory.recall(uri(2), stamp))
    }

    /**
     * CLAUDE.md, "Memories": the memory goes along in every path that writes the file. The job's is
     * in `TagsAndCoverTest`; the paths here are the alignment service's, the owner's change with
     * the clean-up, the undo, and the settling of a write that did not end, a settled undo's
     * included.
     */
    @Test
    fun everyPathThatWritesTheFileTakesTheMemoryAlong() {
        val settling = { uri: Uri, before: FileStamp, after: FileStamp ->
            settledFollow(db)(SafetyRow(1, uri, "c", before, SafetyRows.WRITING, "b", "a"), after)
        }
        val settledUndo = { uri: Uri, before: FileStamp, after: FileStamp ->
            val _ = UndoSteps(db).add(uri, "part", Difference(0, 0, 1, 1, "b", "a"))
            settledFollow(db)(SafetyRow(1, uri, "c", before, SafetyRows.WRITING, "a", "b"), after)
        }
        val paths =
            mapOf(
                "service" to extrasFollow(db),
                "owner, clean-up" to memoriesFollow(db),
                "undo" to undoFollow(db),
                "settling" to settling,
                "settled undo" to settledUndo,
            )
        for ((path, follow) in paths) {
            PipelineMemory(db).remember(uri(1), stamp, ng.tshia.tiggidytaggidy.core.Memory.Failed)
            memory.remember(uri(1), stamp, fake)
            follow(uri(1), stamp, written)
            assertEquals(path, Examined.Done(fake), memory.recall(uri(1), written))
            assertEquals(path, Examined.NotYet, memory.recall(uri(1), stamp))
            memory.forget(uri(1))
            UndoSteps(db).all().forEach { UndoSteps(db).delete(it.id) }
        }
    }
}
