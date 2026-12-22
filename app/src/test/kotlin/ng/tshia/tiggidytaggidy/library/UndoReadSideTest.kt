package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * What the song view's card and the dialog of "Undo the last run" read of the steps
 * (SPEC-changes-shown 5, 7, 8, 11, 14); reading changes nothing.
 */
@RunWith(RobolectricTestRunner::class)
class UndoReadSideTest {
    private val context = RuntimeEnvironment.getApplication()
    private val dir = Files.createTempDirectory("tiggidy-read-side").toFile()
    private val db = QueueDatabase(context, null)
    private val queue = SongQueue(db)
    private val steps = UndoSteps(db) { clock }
    private val parts = UndoParts(File(dir, "undo")) { Long.MAX_VALUE }
    private val copies = SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE }
    private val rows = SafetyRows(db)
    private val active = ActiveWrites()
    private var clock = 100L
    private val uri = uri(1)
    private val left = FileStamp(1_000, 5, 7)

    /** What the media index answers for the song: a stamp, none, or nothing known. */
    private var now: FileStamp? = left
    private var visible = true
    private var gone = false

    private fun uri(n: Int) = Uri.parse("content://media/external/audio/media/$n")

    private val files =
        object : MediaFiles by ContentFiles(mutableMapOf()) {
            override fun stamp(uri: Uri) = now

            override fun canSee() = visible

            override fun isGone(uri: Uri) = gone
        }

    private val taker = UndoTaker(files, steps, parts, copies, rows, queue, active, {}, {})

    @After
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    private fun record(vararg items: ChangedItem) = ChangeRecord(items.toList()).toJson()

    private val year = ChangedItem(ChangeItem.YEAR, null, ChangeValue.Number(1999))

    private fun step(
        song: Uri = uri,
        run: Long,
        changes: String? = record(year),
        after: FileStamp? = left,
    ): Long {
        clock += 10
        val id = steps.add(song, "p$clock", null, run = run, changes = changes)
        after?.let { steps.setAfter(id, it) }
        return id
    }

    @Test
    fun aSongWithoutAStepHasNoCard() {
        assertNull(taker.cardOf(uri))
    }

    @Test
    fun theCardReadsTheNewestStepsRecordAndItsDate() {
        step(run = 1)
        val newer =
            step(
                run = 2,
                changes = record(ChangedItem(ChangeItem.BPM, null, ChangeValue.Number(90))),
            )
        val card = taker.cardOf(uri)!!
        assertEquals(newer, card.step.id)
        assertEquals(listOf(ChangeItem.BPM), card.record!!.items.map { it.item })
        assertEquals(120L, card.step.createdAt)
    }

    @Test
    fun aStepWithoutARecordOrWithOneThatCannotBeReadHasNoRecord() {
        for (changes in listOf(null, "{", """{"v":9,"items":[]}""", "")) {
            steps.all().forEach { steps.delete(it.id) }
            step(run = 1, changes = changes)
            val card = taker.cardOf(uri)!!
            assertNull(changes, card.record)
            assertEquals(changes, FileVsStep.AS_LEFT, card.file)
        }
    }

    @Test
    fun aRecordWithoutItemsIsARecordNotAMissingOne() {
        step(run = 1, changes = record())
        assertEquals(emptyList<ChangedItem>(), taker.cardOf(uri)!!.record!!.items)
    }

    @Test
    fun theEarlierStepsAreCountedWithTheDateOfTheOldest() {
        step(run = 1)
        assertNull(taker.cardOf(uri)!!.earlier)
        step(run = 1)
        assertEquals(EarlierSteps(1, 110), taker.cardOf(uri)!!.earlier)
        step(run = 2)
        step(uri(2), run = 2)
        assertEquals(EarlierSteps(2, 110), taker.cardOf(uri)!!.earlier)
        // After a take-back the next older step shows, with one earlier less.
        steps.delete(steps.newest(uri)!!.id)
        val card = taker.cardOf(uri)!!
        assertEquals(EarlierSteps(1, 110), card.earlier)
        assertEquals(120L, card.step.createdAt)
    }

    @Test
    fun theFileAgainstTheStepIsEachRowOfTheTableAndNoRowForgetsAStep() {
        val id = step(run = 1)
        fun answer(): FileVsStep {
            val card = taker.cardOf(uri)!!
            assertEquals(listOf(id), steps.all().map { it.id })
            return card.file
        }
        assertEquals(FileVsStep.AS_LEFT, answer())
        // Another app or the owner changed the file, or the index is behind.
        now = left.copy(size = 2_000)
        assertEquals(FileVsStep.MAYBE_CHANGED, answer())
        now = left.copy(generationModified = 8)
        assertEquals(FileVsStep.MAYBE_CHANGED, answer())
        // The file is gone, in the trash, pending, or the query failed: nothing can be told.
        now = null
        assertEquals(FileVsStep.UNKNOWN, answer())
        gone = true
        assertEquals(FileVsStep.UNKNOWN, answer())
        visible = false
        assertEquals(FileVsStep.UNKNOWN, answer())
        visible = true
        gone = false
        // A write of the song is open (a safety row) or going on: the file is between two states.
        now = left.copy(size = 3)
        rows.begin(uri, "x.copy", left, null)
        assertEquals(FileVsStep.UNKNOWN, answer())
        rows.writing().forEach { rows.delete(it.id) }
        active.claimWrite(uri)
        assertEquals(FileVsStep.UNKNOWN, answer())
        active.releaseWrite(uri)
        assertEquals(FileVsStep.MAYBE_CHANGED, answer())
    }

    @Test
    fun aStepWhoseStampAfterWasNeverKnownIsNeitherAsLeftNorMaybeChanged() {
        step(run = 1, after = null)
        now = left.copy(size = 5)
        assertEquals(FileVsStep.UNKNOWN, taker.cardOf(uri)!!.file)
        assertNull(steps.newest(uri)!!.after)
    }

    @Test
    fun theListOfARunIsTheNewestStepOfEachSongOfThatRunAndNoOther() {
        step(uri(1), run = 1)
        step(uri(2), run = 1, changes = null)
        step(uri(1), run = 2)
        step(
            uri(3),
            run = 2,
            changes = record(ChangedItem(ChangeItem.MOOD, null, ChangeValue.Text("calm"))),
        )
        // Song 2 is not in the index any more.
        val songOf = { u: Uri ->
            if (u == uri(2)) null else Song(u, "Music/", "a.mp3", "audio/mpeg", 1, 1)
        }
        val last = taker.songsOfLastRunList(songOf)
        assertEquals(setOf(uri(1), uri(3)), last.map { it.uri }.toSet())
        assertEquals(
            listOf(ChangeItem.MOOD),
            last.first { it.uri == uri(3) }.record!!.items.map { it.item },
        )
        assertTrue(last.all { it.known })
        // Run 1 is no longer the last: no list. Song 1 is in run 2 only.
        assertNull(taker.songsOfRunList(1, songOf))
        val two = taker.songsOfRunList(2, songOf)!!
        assertEquals(2, two.size)
        // Taking run 2 back leaves run 2 the last by number: the list is of what is kept of it.
        steps.delete(steps.newest(uri(1))!!.id)
        steps.delete(steps.newest(uri(3))!!.id)
        assertEquals(emptyList<RunSong>(), taker.songsOfLastRunList(songOf))
    }

    @Test
    fun aSongTheIndexDoesNotHoldIsListedAsUnknownAndAStepWithoutARecordHasNone() {
        step(uri(2), run = 1, changes = null)
        step(uri(1), run = 1)
        val list = taker.songsOfLastRunList { u ->
            if (u == uri(2)) null else Song(u, "Music/", "a", "audio/mpeg", 1, 1)
        }
        val gone = list.single { it.uri == uri(2) }
        assertEquals(false, gone.known)
        assertNull(gone.record)
        assertTrue(list.single { it.uri == uri(1) }.known)
        assertEquals(110L + 10, list.single { it.uri == uri(1) }.createdAt)
    }
}
