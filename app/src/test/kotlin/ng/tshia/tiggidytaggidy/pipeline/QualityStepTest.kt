package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.QualityException
import ng.tshia.tiggidytaggidy.duplicates.SoundPrintMemory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.quality.Examined
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The deep quality check in the job (SPEC-quality-check 1, 5, 6, 7), with a fake check. */
@RunWith(RobolectricTestRunner::class)
class QualityStepTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val memory = QualityMemory(db)
    private val pipelineMemory = PipelineMemory(db)
    private val song = Song(TestRows.uri(1), "Music/", "a.flac", "audio/flac", 1, 1)
    private val before = FileStamp(1_000, 1, 1)
    private val after = FileStamp(1_200, 2, 2)
    private val fake = DeepCheck.Checked(16_100u, 0u, false)

    private var plugged = true
    private var answer: () -> DeepCheck = { fake }
    private var checked = 0
    private val index = mutableListOf<IndexedSong>()
    private var othersDue = listOf<android.net.Uri>()

    private val others =
        object : SongExtras {
            val pending = PendingExtras { ExtrasFound.Nothing }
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

    private val due = QualityDue(memory, { index })

    private val atWork = SongAtWork()

    private val step =
        QualityStep(
            others,
            { othersDue },
            due,
            memory,
            { plugged },
            check = {
                checked++
                answer()
            },
            atWork = atWork,
        )

    @After fun tearDown() = db.close()

    private fun row(id: Int, origin: Origin = Origin.NEW) =
        TestRows.complete(id).copy(origin = origin).also { index += it }

    @Test
    fun aSongIsCheckedAtTheChargerOnceAndTheVerdictIsRememberedAtOnce() {
        assertSame(others.pending, step.read(song, before, 7))
        assertEquals(Examined.Done(fake), memory.recall(song.uri, before))
        assertEquals(1, checked)
        // Once per song and file: the next run of the same file does not listen again.
        assertSame(others.pending, step.read(song, before, 7))
        assertEquals(1, checked)
    }

    @Test
    fun withoutTheChargerNothingIsCheckedAndTheOthersGoOn() {
        plugged = false
        assertSame(others.pending, step.read(song, before, 7))
        assertEquals(0, checked)
        assertEquals(Examined.NotYet, memory.recall(song.uri, before))
        assertFalse(step.wanted())
        others.wanted = true
        assertTrue(step.wanted())
        // Read again for every song.
        others.wanted = false
        plugged = true
        assertTrue(step.wanted())
    }

    @Test
    fun aFormatThatCannotBeCheckedIsRememberedAndNotTriedAgain() {
        answer = { throw QualityException.Unsupported("opus") }
        val queued = row(1)
        assertEquals(listOf(queued.uri), due.songs())
        assertSame(others.pending, step.read(song, queued.stamp, 7))
        assertSame(others.pending, step.read(song, queued.stamp, 7))
        assertEquals(Examined.Unsupported, memory.recall(song.uri, queued.stamp))
        assertEquals(1, checked)
        assertEquals(emptyList<android.net.Uri>(), due.songs())
    }

    @Test
    fun aFileThatCouldNotBeReadStaysDueAndIsTriedAgainByALaterRun() {
        answer = { throw QualityException.Io("read error") }
        assertSame(others.pending, step.read(song, before, 7))
        assertEquals(Examined.NotYet, memory.recall(song.uri, before))
        val queued = row(1)
        assertEquals(listOf(queued.uri), due.songs())
        answer = { fake }
        assertSame(others.pending, step.read(song, queued.stamp, 7))
        assertEquals(2, checked)
        assertEquals(Examined.Done(fake), memory.recall(song.uri, queued.stamp))
    }

    @Test
    fun aCheckThatBreaksIsLeftToTheCountOfAttempts() {
        answer = { error("a panic in the core") }
        assertThrows(IllegalStateException::class.java) { step.read(song, before, 7) }
        assertEquals(Examined.NotYet, memory.recall(song.uri, before))
    }

    @Test
    fun everySongWithoutAVerdictForItsStampIsDueWithAChargerOnly() {
        val new = row(1)
        val old = row(2, Origin.BACKLOG)
        val done = row(3)
        val failed = row(4)
        memory.remember(done.uri, done.stamp, fake)
        pipelineMemory.remember(failed.uri, failed.stamp, Memory.Failed)
        othersDue = listOf(TestRows.uri(9))
        // A song that failed is due like the others (SPEC-quality-check 8).
        assertEquals(listOf(TestRows.uri(9), new.uri, old.uri, failed.uri), step.due())
        plugged = false
        assertEquals(othersDue, step.due())
        // Existing songs only when wanted.
        assertEquals(listOf(new.uri, failed.uri), due.songs(includeBacklog = false))
    }

    @Test
    fun theAppsOwnWriteOfLyricsDoesNotMakeACheckedSongDueAgain() {
        // Triggers (rule 6): the write's stamp is the app's own change, the memory goes along.
        val song1 = row(1)
        memory.remember(song1.uri, song1.stamp, fake)
        assertEquals(emptyList<android.net.Uri>(), due.songs())
        val written = song1.stamp.copy(size = song1.stamp.size + 10, generationModified = 99)
        QualityMemory(db).follow(song1.uri, song1.stamp, written)
        index.clear()
        index += song1.copy(stamp = written)
        assertEquals(emptyList<android.net.Uri>(), due.songs())
        assertEquals(0, checked)
    }

    @Test
    fun aChangeFromOutsideMakesTheSongDueAgain() {
        val song1 = row(1)
        memory.remember(song1.uri, song1.stamp, fake)
        index.clear()
        index += song1.copy(stamp = song1.stamp.copy(generationModified = 99))
        assertEquals(listOf(song1.uri), due.songs())
    }

    @Test
    fun theWriteGoesToTheOthersAndTheirWritesAreLeftAlone() {
        val carried = ExtrasFound.Write(null, null, null, emptyList())
        step.written(song, before, after, carried)
        assertEquals(listOf<ExtrasFound.Write?>(carried), others.written)
    }

    private val prints = SoundPrintMemory(db)
    private var listened = 0
    private var heard: () -> ByteArray? = { byteArrayOf(1, 2, 3, 4) }
    private val listeningDue = QualityDue(memory, { index }, prints)
    private val listening =
        QualityStep(
            others,
            { othersDue },
            listeningDue,
            memory,
            { plugged },
            check = { answer() },
            prints = prints,
            listen = {
                listened++
                heard()
            },
        )

    @Test
    fun aCheckedFileIsListenedToOnceAlsoWhenItWasCheckedLongAgo() {
        // SPEC-duplicates 9: a library that was checked before the update is due once more.
        val queued = row(1)
        memory.remember(song.uri, queued.stamp, fake)
        assertEquals(emptyList<android.net.Uri>(), due.songs())
        assertEquals(listOf(queued.uri), listeningDue.songs())
        plugged = false
        listening.read(song, queued.stamp, 7)
        assertEquals(0, listened)
        plugged = true
        repeat(2) { listening.read(song, queued.stamp, 7) }
        assertEquals(1, listened)
        assertTrue(prints.knows(song.uri, queued.stamp))
        assertEquals(emptyList<android.net.Uri>(), listeningDue.songs())
    }

    @Test
    fun aFileThatCannotBeListenedToIsSettledAndOneThatCouldNotBeReadStaysDue() {
        val queued = row(1)
        heard = { throw QualityException.Io("read error") }
        listening.read(song, queued.stamp, 7)
        assertEquals(listOf(queued.uri), listeningDue.songs())
        heard = { throw QualityException.Unsupported("opus") }
        listening.read(song, queued.stamp, 7)
        assertEquals(2, listened)
        assertEquals(emptyList<android.net.Uri>(), listeningDue.songs())
        // A file that cannot be checked is not listened to, and is not due for it.
        memory.rememberUnsupported(song.uri, after)
        listening.read(song, after, 7)
        assertEquals(2, listened)
    }

    @Test
    fun aSongLeftAloneIsListenedToAndSettledWhateverComesOfIt() {
        val queued = row(1)
        heard = { throw QualityException.Io("read error") }
        listening.checkOnly(song, queued.stamp, 7)
        assertEquals(Examined.Done(fake), memory.recall(song.uri, queued.stamp))
        assertEquals(emptyList<android.net.Uri>(), listeningDue.songs())
        listening.checkOnly(song, queued.stamp, 7)
        assertEquals(1, listened)
    }

    @Test
    fun aListeningThatKillsTheProcessIsSettledAfterTheThirdBeginning() {
        val queued = row(1)
        heard = { throw OutOfMemoryError("the process died") }
        repeat(3) {
            assertThrows(OutOfMemoryError::class.java) {
                listening.checkOnly(song, queued.stamp, 7)
            }
        }
        assertEquals(listOf(queued.uri), listeningDue.songs())
        listening.checkOnly(song, queued.stamp, 7)
        assertEquals(3, listened)
        assertEquals(emptyList<android.net.Uri>(), listeningDue.songs())
        // The verdict of the check is not lost with it.
        assertEquals(Examined.Done(fake), memory.recall(song.uri, queued.stamp))
    }

    @Test
    fun theAppsOwnWriteTakesTheFingerprintAlongAndStartsNothingAnew() {
        listening.read(song, before, 7)
        listening.written(song, before, null, null)
        assertTrue(prints.knows(song.uri, before))
        listening.written(song, before, after, null)
        memory.follow(song.uri, before, after)
        assertTrue(prints.knows(song.uri, after))
        listening.read(song, after, 7)
        assertEquals(1, listened)
    }

    @Test
    fun theViewIsToldOfTheCheckOnlyWhenThereIsOne() {
        var meanwhile: Map<WorkStep, StepState>? = null
        answer = {
            meanwhile = atWork.current.value?.steps
            fake
        }
        plugged = false
        val unplugged = atWork.during(song) { step.read(song, before, 7) }
        assertEquals(emptyMap<WorkStep, StepState>(), unplugged)
        plugged = true
        val checkedNow = atWork.during(song) { step.read(song, before, 7) }
        assertEquals(mapOf(WorkStep.QUALITY to StepState.RUNNING), meanwhile)
        assertEquals(mapOf(WorkStep.QUALITY to StepState.FOUND), checkedNow)
        val again = atWork.during(song) { step.read(song, before, 7) }
        assertEquals(emptyMap<WorkStep, StepState>(), again)
    }
}
