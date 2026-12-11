package ng.tshia.tiggidytaggidy.genremood

import android.content.Context
import android.net.Uri
import java.io.File
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.cover.Kept
import ng.tshia.tiggidytaggidy.identify.GenreLookup
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.Difference
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SafetyRow
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.pipeline.ExtrasFound
import ng.tshia.tiggidytaggidy.pipeline.GenreMoodDue
import ng.tshia.tiggidytaggidy.pipeline.GenreMoodStep
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.pipeline.SongExtras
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

/** What `genre-mood` remembers per song and file (SPEC-genre-mood rules 11 to 15). */
@RunWith(RobolectricTestRunner::class)
class GenreMoodMemoryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "genre-mood-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var memory: GenreMoodMemory
    private lateinit var found: CoversFound
    private lateinit var folder: File

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        memory = GenreMoodMemory(db)
        folder = File(context.filesDir, "genre-mood-found-${System.nanoTime()}")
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
    private val nothing = GenreMoodRecalled()
    private val hardstyle = listOf("Rawstyle", "Hardstyle")
    private val moods = listOf("Energetic", "Dark")
    private val archiveFront =
        Kept(Candidate.FromArchive(byteArrayOf(1), "release/r", "Album", 2007, false))

    @Test
    fun aSongNotAskedAboutHasNothingToWriteAndNothingSettled() {
        assertEquals(FieldState.NotYet, nothing.genre.state)
        assertEquals(FieldState.NotYet, nothing.mood.state)
        assertFalse(nothing.stillToWrite)
        assertEquals(nothing, memory.recall(uri(1), stamp))
    }

    @Test
    fun foundGenresAndMoodsAreRecalledWithTheSourceForTheFileAsItWas() {
        memory.remember(uri(1), stamp, genre = Field.found(hardstyle, GenreSource.MUSICBRAINZ))
        memory.remember(uri(1), stamp, mood = Field.found(moods))
        val recalled = memory.recall(uri(1), stamp)
        assertEquals(FieldState.Found, recalled.genre.state)
        assertEquals(hardstyle, recalled.genre.values)
        assertEquals(GenreSource.MUSICBRAINZ, recalled.genre.source)
        assertEquals(moods, recalled.mood.values)
        assertEquals(null, recalled.mood.source)
        assertTrue(recalled.stillToWrite)
        assertEquals(nothing, memory.recall(uri(1), stamp.copy(size = 1)))
        assertEquals(nothing, memory.recall(uri(1), stamp.copy(dateModified = 1)))
        assertEquals(nothing, memory.recall(uri(1), stamp.copy(generationModified = 1)))
        assertEquals(nothing, memory.recall(uri(2), stamp))
    }

    @Test
    fun rememberingOneFieldKeepsTheOtherWhicheverComesFirst() {
        memory.remember(uri(1), stamp, mood = Field.found(moods))
        memory.remember(uri(1), stamp, genre = Field.found(hardstyle, GenreSource.HEARD))
        val recalled = memory.recall(uri(1), stamp)
        assertEquals(moods, recalled.mood.values)
        assertEquals(hardstyle, recalled.genre.values)
    }

    @Test
    fun aFoundGenreAloneOrAFoundMoodAloneIsStillToWriteAndSettled() {
        memory.remember(uri(1), stamp, genre = Field.found(hardstyle, GenreSource.HEARD))
        memory.remember(uri(2), stamp, mood = Field.found(moods))
        for (id in 1..2) {
            val recalled = memory.recall(uri(id), stamp)
            assertTrue(recalled.stillToWrite)
            assertTrue((if (id == 1) recalled.genre else recalled.mood).settled)
        }
    }

    @Test
    fun followLeavesARowOfAnotherSongAlone() {
        memory.remember(uri(1), stamp, mood = Field.found(moods))
        memory.remember(uri(2), stamp, mood = Field.found(moods))
        memory.follow(uri(1), stamp, written)
        assertEquals(FieldState.Found, memory.recall(uri(2), stamp).mood.state)
        assertEquals(nothing, memory.recall(uri(2), written))
    }

    @Test
    fun theHeardGenreKeepsItsOwnSource() {
        memory.remember(uri(1), stamp, genre = Field.found(listOf("Techno"), GenreSource.HEARD))
        assertEquals(GenreSource.HEARD, memory.recall(uri(1), stamp).genre.source)
    }

    @Test
    fun whatCouldNotBeWrittenInItsRunIsWrittenFromTheMemoryAndThenIsNoLongerOpen() {
        memory.remember(uri(1), stamp, genre = Field.found(hardstyle, GenreSource.MUSICBRAINZ))
        memory.remember(uri(1), stamp, mood = Field.found(moods))
        memory.markWritten(uri(1), stamp, genre = true, mood = true)
        val recalled = memory.recall(uri(1), stamp)
        assertEquals(FieldState.Written, recalled.genre.state)
        assertEquals(FieldState.Written, recalled.mood.state)
        // What was written stays readable: the song view names the source.
        assertEquals(hardstyle, recalled.genre.values)
        assertEquals(GenreSource.MUSICBRAINZ, recalled.genre.source)
        assertFalse(recalled.stillToWrite)
    }

    @Test
    fun onlyTheFoundFieldIsMarkedWrittenAndTheOtherStaysAsItWas() {
        memory.remember(uri(1), stamp, genre = Field.found(hardstyle, GenreSource.MUSICBRAINZ))
        memory.remember(uri(1), stamp, mood = Field.cannotBeHeard())
        memory.markWritten(uri(1), stamp, genre = true, mood = true)
        assertEquals(FieldState.Written, memory.recall(uri(1), stamp).genre.state)
        assertEquals(FieldState.CannotBeHeard, memory.recall(uri(1), stamp).mood.state)
    }

    @Test
    fun aGenreOnlyMarkLeavesAFoundMoodFound() {
        memory.remember(uri(1), stamp, genre = Field.found(hardstyle, GenreSource.MUSICBRAINZ))
        memory.remember(uri(1), stamp, mood = Field.found(moods))
        memory.markWritten(uri(1), stamp, genre = true)
        assertEquals(FieldState.Written, memory.recall(uri(1), stamp).genre.state)
        assertEquals(FieldState.Found, memory.recall(uri(1), stamp).mood.state)
        memory.markWritten(uri(1), stamp, mood = true)
        assertEquals(FieldState.Written, memory.recall(uri(1), stamp).mood.state)
        assertFalse(memory.recall(uri(1), stamp).stillToWrite)
    }

    @Test
    fun aNewNameForgetsAnAskedGenreAndNothingElse() {
        memory.remember(uri(1), stamp, genre = Field.asked(), mood = Field.found(moods))
        memory.remember(uri(2), stamp, genre = Field.found(hardstyle, GenreSource.HEARD))
        memory.remember(uri(3), stamp, genre = Field.cannotBeHeard())
        assertTrue(memory.forgetAskedGenre(uri(1), stamp))
        assertFalse(memory.forgetAskedGenre(uri(2), stamp))
        assertFalse(memory.forgetAskedGenre(uri(3), stamp))
        assertFalse(memory.forgetAskedGenre(uri(4), stamp))
        assertFalse(memory.forgetAskedGenre(uri(1), written))
        assertEquals(FieldState.NotYet, memory.recall(uri(1), stamp).genre.state)
        assertEquals(moods, memory.recall(uri(1), stamp).mood.values)
        assertEquals(FieldState.Found, memory.recall(uri(2), stamp).genre.state)
        assertEquals(FieldState.CannotBeHeard, memory.recall(uri(3), stamp).genre.state)
        assertEquals(nothing, memory.recall(uri(4), stamp))
    }

    @Test
    fun markingWrittenWithoutARowOrForAnotherStampChangesNothing() {
        memory.markWritten(uri(1), stamp, genre = true, mood = true)
        assertEquals(nothing, memory.recall(uri(1), stamp))
        memory.remember(uri(1), stamp, mood = Field.found(moods))
        memory.markWritten(uri(1), written, genre = true, mood = true)
        assertEquals(FieldState.Found, memory.recall(uri(1), stamp).mood.state)
    }

    @Test
    fun musicBrainzAskedWithoutAnswerIsNotYetSettledForTheHearing() {
        memory.remember(uri(1), stamp, genre = Field.asked())
        val genre = memory.recall(uri(1), stamp).genre
        assertEquals(FieldState.Asked, genre.state)
        assertEquals(emptyList<String>(), genre.values)
        assertFalse(genre.settled)
        assertFalse(memory.recall(uri(1), stamp).stillToWrite)
    }

    @Test
    fun aSongThatCannotBeHeardIsToldApartFromOneNotTriedAndFromAFailedModel() {
        // A failed model (rule 13) is not remembered: the song stays as it is, open for a later
        // run.
        val failed = memory.recall(uri(1), stamp)
        assertFalse(failed.genre.settled)
        assertFalse(failed.mood.settled)

        memory.remember(uri(1), stamp, genre = Field.cannotBeHeard(), mood = Field.cannotBeHeard())
        val opus = memory.recall(uri(1), stamp)
        assertEquals(FieldState.CannotBeHeard, opus.genre.state)
        assertEquals(FieldState.CannotBeHeard, opus.mood.state)
        assertTrue(opus.genre.settled)
        assertTrue(opus.mood.settled)
        assertFalse(opus.stillToWrite)
        assertTrue(opus != failed)
    }

    @Test
    fun aDamagedOrTooShortSongIsNothingHeardAndToldApartFromOneWithoutADecoder() {
        memory.remember(uri(1), stamp, genre = Field.nothingHeard(), mood = Field.nothingHeard())
        memory.remember(uri(2), stamp, genre = Field.cannotBeHeard(), mood = Field.cannotBeHeard())
        val damaged = memory.recall(uri(1), stamp)
        assertEquals(FieldState.NothingHeard, damaged.genre.state)
        assertEquals(FieldState.NothingHeard, damaged.mood.state)
        assertTrue(damaged.genre.settled)
        assertTrue(damaged.mood.settled)
        assertFalse(damaged.stillToWrite)
        assertTrue(damaged != memory.recall(uri(2), stamp))
    }

    @Test
    fun nothingHeardHoldsOnlyUntilTheFileChangesAndGoesAlongWithTheAppsOwnWrite() {
        memory.remember(uri(1), stamp, genre = Field.nothingHeard())
        memory.markWritten(uri(1), stamp, genre = true, mood = true)
        assertEquals(FieldState.NothingHeard, memory.recall(uri(1), stamp).genre.state)
        memory.follow(uri(1), stamp, written)
        assertTrue(memory.recall(uri(1), written).genre.settled)
        assertEquals(nothing, memory.recall(uri(1), stamp))
    }

    @Test
    fun cannotBeHeardHoldsOnlyUntilTheFileChanges() {
        memory.remember(uri(1), stamp, genre = Field.cannotBeHeard(), mood = Field.cannotBeHeard())
        assertEquals(nothing, memory.recall(uri(1), written))
    }

    @Test
    fun aChangeFromOutsideStartsOver() {
        memory.remember(uri(1), stamp, genre = Field.found(hardstyle, GenreSource.MUSICBRAINZ))
        memory.remember(uri(1), written, mood = Field.found(moods))
        val recalled = memory.recall(uri(1), written)
        assertEquals(FieldState.NotYet, recalled.genre.state)
        assertEquals(moods, recalled.mood.values)
    }

    @Test
    fun theMemoryGoesAlongFromTheStampItHoldsAndFromNoOther() {
        memory.remember(uri(1), stamp, genre = Field.found(hardstyle, GenreSource.MUSICBRAINZ))
        memory.remember(uri(1), stamp, mood = Field.cannotBeHeard())
        val before = memory.recall(uri(1), stamp)
        memory.follow(uri(1), stamp, written)
        assertEquals(before, memory.recall(uri(1), written))
        memory.follow(uri(1), stamp, FileStamp(5, 5, 5))
        assertEquals(before, memory.recall(uri(1), written))
        assertEquals(nothing, memory.recall(uri(1), stamp))
    }

    @Test
    fun retryForgetsTheSongOnly() {
        memory.remember(uri(1), stamp, mood = Field.found(moods))
        memory.remember(uri(2), stamp, mood = Field.found(moods))
        memory.forget(uri(1))
        assertEquals(nothing, memory.recall(uri(1), stamp))
        assertEquals(FieldState.Found, memory.recall(uri(2), stamp).mood.state)
    }

    private fun settle(uri: Uri, before: FileStamp, after: FileStamp) =
        settledFollow(db)(SafetyRow(1, uri, "c", before, SafetyRows.WRITING, "b", "a"), after)

    /**
     * CLAUDE.md, "Memories": the memory goes along in every path that writes the file. The paths
     * here are the alignment service's, the owner's change with the clean-up, the undo, and the
     * settling of a write that did not end, an undo's among them. The job's own is pipeline-23's;
     * its memory call is not built yet.
     */
    @Test
    fun everyPathThatWritesTheFileTakesTheMemoryAlong() {
        val song = Song(uri(1), "Music/", "a.mp3", "audio/mpeg", 1, 1)
        SongQueue(db).enqueue("external_primary", listOf(song), 1)
        val undoStep = Difference(0, 0, 1, 1, "b", "a")
        val paths =
            mapOf(
                "service" to extrasFollow(db),
                "job" to
                    { uri: Uri, before: FileStamp, after: FileStamp ->
                        jobWrote(song, before, after)
                    },
                "owner, clean-up" to memoriesFollow(db),
                "undo" to undoFollow(db),
                "settling" to
                    { uri: Uri, before: FileStamp, after: FileStamp ->
                        settle(uri, before, after)
                    },
                "settling an undo" to
                    { uri: Uri, before: FileStamp, after: FileStamp ->
                        val _ = UndoSteps(db).add(uri, "part", undoStep)
                        settledFollow(db)(
                            SafetyRow(1, uri, "c", before, SafetyRows.WRITING, "a", "b"),
                            after,
                        )
                    },
            )
        for ((path, follow) in paths) {
            memory.remember(uri(1), stamp, genre = Field.found(hardstyle, GenreSource.HEARD))
            memory.remember(uri(1), stamp, mood = Field.cannotBeHeard())
            CoverMemory(db).remember(uri(1), stamp, CoverRecalled.KeptByOwner)
            found.remember(uri(1), stamp, listOf(archiveFront))
            QualityMemory(db).remember(uri(1), stamp, DeepCheck.Checked(null, 3u, false))
            val before = memory.recall(uri(1), stamp)
            follow(uri(1), stamp, written)
            // SPEC-cover 13, from release 6 on: the covers found go along with every write,
            // an undo's included; the job's own is `TagsAndCoverTest`'s (the stand-in below
            // leaves its extras out).
            if (path != "job") {
                assertEquals(path, 1, found.recall(uri(1), written).size)
                assertEquals(path, 0, found.recall(uri(1), stamp).size)
                // SPEC-quality-check 5: so does the deep check's verdict (the job's is
                // `TagsAndCoverTest`'s).
                assertEquals(
                    path,
                    Examined.Done(DeepCheck.Checked(null, 3u, false)),
                    QualityMemory(db).recall(uri(1), written),
                )
            }
            assertEquals(path, before, memory.recall(uri(1), written))
            assertEquals(path, nothing, memory.recall(uri(1), stamp))
            // SPEC-cover 11: the cover's memory follows a write and stays behind for an undo.
            val coverAfter = CoverMemory(db).recall(uri(1), written)
            val coverFollowed = coverAfter == CoverRecalled.KeptByOwner
            val undoes = path == "undo" || path == "settling an undo"
            assertEquals(path, !undoes && path != "job", coverFollowed)
            memory.forget(uri(1))
            CoverMemory(db).forget(uri(1))
            found.drop(uri(1))
            QualityMemory(db).forget(uri(1))
            UndoSteps(db).all().forEach { UndoSteps(db).delete(it.id) }
        }
    }

    /**
     * The job's step is told that its write went from [before] to [after] (nothing of it carried).
     */
    private fun jobWrote(song: Song, before: FileStamp, after: FileStamp) {
        val nothingElse =
            object : SongExtras {
                override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?) = null

                override fun written(
                    song: Song,
                    before: FileStamp,
                    after: FileStamp?,
                    found: ExtrasFound.Write?,
                ) = Unit
            }
        val due =
            GenreMoodDue(
                memory,
                { _, _ -> Recalled.New },
                { emptyList() },
                { _, _ -> false },
                { emptySet() },
                { true },
                { null },
            )
        GenreMoodStep(
                nothingElse,
                { emptyList() },
                due,
                memory,
                { _, _ -> Recalled.New },
                { _, _ -> GenreLookup.Answer(emptyList()) },
            )
            .written(song, before, after, null)
    }

    @Test
    fun theAppsOwnWriteDoesNotCostTheSongItsSettledState() {
        // Triggers: after the app's own write the song is neither asked about nor heard again.
        memory.remember(uri(1), stamp, genre = Field.found(hardstyle, GenreSource.MUSICBRAINZ))
        memory.remember(uri(1), stamp, mood = Field.cannotBeHeard())
        memory.markWritten(uri(1), stamp, genre = true, mood = true)
        extrasFollow(db)(uri(1), stamp, written)
        val recalled = memory.recall(uri(1), written)
        assertTrue(recalled.genre.settled)
        assertTrue(recalled.mood.settled)
        assertFalse(recalled.stillToWrite)
    }

    @Test
    fun attemptsAreCountedInPipelineAndGoAlongWithTheFile() {
        // Rule 13: the attempts are `pipeline`'s count, not a column here.
        repeat(3) { assertTrue(PipelineMemory(db).beginAttempt(uri(1), stamp)) }
        extrasFollow(db)(uri(1), stamp, written)
        PipelineMemory(db).follow(uri(1), stamp, written)
        assertFalse(PipelineMemory(db).beginAttempt(uri(1), written))
    }
}
