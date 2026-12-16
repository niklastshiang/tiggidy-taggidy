package ng.tshia.tiggidytaggidy.shell.song

import android.content.Context
import android.net.Uri
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.File
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.cover.Kept
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.genremood.GenreMoodRecalled
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.NamesKept
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.QueueState
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.quality.Examined
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.songsWithSuggestions
import ng.tshia.tiggidytaggidy.tempo.Heard
import ng.tshia.tiggidytaggidy.tempo.TempoMemory
import ng.tshia.tiggidytaggidy.tempo.TempoRecalled
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SongRetryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "retry-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var memory: PipelineMemory
    private lateinit var queue: SongQueue
    private lateinit var manager: WorkManager
    private lateinit var retry: SongRetry
    private lateinit var identities: IdentityMemory
    private lateinit var covers: CoverMemory
    private lateinit var tempos: TempoMemory
    private lateinit var qualities: QualityMemory
    private lateinit var genreMoods: GenreMoodMemory
    private lateinit var found: CoversFound
    private lateinit var folder: File
    private lateinit var suggestions: Suggestions
    private lateinit var declined: Declined

    private val row = TestRows.bare(1, origin = Origin.BACKLOG)
    private val song = Song(row.uri, "Download/", row.displayName, "audio/mpeg", 180_000L, 1L)

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        memory = PipelineMemory(db)
        queue = SongQueue(db)
        val config = Configuration.Builder().setExecutor(SynchronousExecutor()).build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        manager = WorkManager.getInstance(context)
        identities = IdentityMemory(db)
        covers = CoverMemory(db)
        tempos = TempoMemory(db)
        qualities = QualityMemory(db)
        genreMoods = GenreMoodMemory(db)
        folder = File(context.filesDir, "retry-found-${System.nanoTime()}")
        found = CoversFound(db, folder)
        suggestions = Suggestions(db, File(folder, "suggestions"))
        declined = Declined(db)
        retry =
            SongRetry(
                memory,
                identities,
                covers,
                tempos,
                qualities,
                genreMoods,
                found,
                suggestions,
                declined,
                queue,
                LibraryScheduler(manager),
            )
        queue.enqueue("external_primary", listOf(song), 1)
        queue.markDone(song)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
        folder.deleteRecursively()
    }

    private fun state() =
        SongStateBuilder(recall = memory::recall)
            .build(row, song, song.uri in queue.queuedUris(), SettingsSnapshot())

    @Test
    fun retryClearsTheMemoryRequeuesTheSongAndStartsOneRun() {
        memory.remember(song.uri, row.stamp, Memory.NoLyrics(1u, 20_000))
        assertTrue(state().canRetry)

        retry.retry(song)

        assertEquals(Memory.New, memory.recall(song.uri, row.stamp))
        assertEquals(QueueState.QUEUED, queue.state(song))
        assertEquals(Origin.BACKLOG, queue.origin(song))
        val work = manager.getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).get().single()
        assertTrue(work.state == WorkInfo.State.ENQUEUED || work.state == WorkInfo.State.BLOCKED)
        val after = state()
        assertEquals(LyricsLine.Queued, after.lyrics.line)
        assertFalse(after.canRetry)
    }

    @Test
    fun retryClearsWhatIdentifyCoverAndTempoRememberToo() {
        identities.remember(song.uri, row.stamp, Recalled.NotFound(2u, 20_000))
        covers.remember(song.uri, row.stamp, CoverRecalled.KeptByOwner)
        tempos.remember(song.uri, row.stamp, Heard.Measured(98.0))
        tempos.rememberOwners(song.uri, row.stamp, 196u)
        retry.retry(song)
        assertEquals(TempoRecalled(), tempos.recall(song.uri, row.stamp))
        assertEquals(Recalled.New, identities.recall(song.uri, row.stamp))
        assertEquals(CoverRecalled.New, covers.recall(song.uri, row.stamp))
    }

    @Test
    fun retryMakesTheSongDueForTheDeepCheckAgainAndOnlyThatSong() {
        // SPEC-quality-check 5 and 6: Retry is one of the things that make a song due.
        val other = Uri.parse("content://media/external/audio/media/2")
        val found = DeepCheck.Checked(16_100u, 0u, false)
        qualities.remember(song.uri, row.stamp, found)
        qualities.rememberUnsupported(other, row.stamp)
        retry.retry(song)
        assertEquals(Examined.NotYet, qualities.recall(song.uri, row.stamp))
        assertEquals(Examined.Unsupported, qualities.recall(other, row.stamp))
    }

    @Test
    fun retryDropsTheCoversTheSwipeFoundForThatSongOnly() {
        // SPEC-cover 13, from release 6 on: what is kept goes when the owner taps Retry.
        val other = Uri.parse("content://media/external/audio/media/2")
        val front = Kept(Candidate.FromArchive(byteArrayOf(1), "release/r", "LP", 1990, false))
        found.remember(song.uri, row.stamp, listOf(front))
        found.remember(other, row.stamp, listOf(front))
        retry.retry(song)
        assertEquals(0, found.recall(song.uri, row.stamp).size)
        assertEquals(1, found.recall(other, row.stamp).size)
        assertEquals(1, folder.listFiles()!!.size)
    }

    @Test
    fun retryClearsWhatGenreMoodRemembersTooAlsoACannotBeHeard() {
        genreMoods.remember(
            song.uri,
            row.stamp,
            genre = Field.cannotBeHeard(),
            mood = Field.found(listOf("Dark")),
        )
        retry.retry(song)
        assertEquals(GenreMoodRecalled(), genreMoods.recall(song.uri, row.stamp))
    }

    @Test
    fun aSecondRetryDoesNotStackRuns() {
        memory.remember(song.uri, row.stamp, Memory.Failed)
        retry.retry(song)
        memory.remember(song.uri, row.stamp, Memory.Failed)
        retry.retry(song)
        assertEquals(
            1,
            manager.getWorkInfosForUniqueWork(LibraryScheduler.FOLLOW_UP_WORK).get().size,
        )
    }

    @Test
    fun aWaitingTextGoesToo() {
        memory.remember(song.uri, row.stamp, Memory.Waiting("la la"))
        retry.retry(song)
        assertTrue(memory.waiting().isEmpty())
    }

    @Test
    fun aNameTheOwnerKeptIsForgottenByRetryLikeEveryNo() {
        // Release 5 kept it through Retry; SPEC-suggestions 9 says that Retry forgets the noes.
        val kept = NamesKept(db)
        kept.keep(song.uri, "Band", "Song")
        retry.retry(song)
        assertFalse(kept.isKept(song.uri, "Band", "Song"))
    }

    @Test
    fun theSuggestionsAndTheNoesOfTheSongGoWithRetry() {
        val other = TestRows.uri(2)
        for (uri in listOf(song.uri, other)) {
            suggestions.put(
                Suggestion(
                    uri,
                    row.stamp,
                    SuggestionItem.BPM,
                    SuggestionKind.FILLS,
                    null,
                    "99",
                    null,
                    true,
                ),
            )
            declined.decline(uri, SuggestionItem.ALBUM, "X", "")
        }
        retry.retry(song)
        assertTrue(suggestions.all(song.uri).isEmpty())
        assertFalse(declined.holds(song.uri, SuggestionItem.ALBUM, null))
        assertEquals(1, suggestions.all(other).size)
        assertTrue(declined.holds(other, SuggestionItem.ALBUM, null))
    }

    @Test
    fun retryTakesTheNameThatDiffersOffTheListsLineAndNothingBringsItBack() {
        val index = ng.tshia.tiggidytaggidy.shell.index.SongIndex(db)
        index.put(row.copy(title = "Band", artist = "Song"))
        identities.remember(
            song.uri,
            row.stamp,
            Recalled.NotFound(
                1u,
                20_000,
                ng.tshia.tiggidytaggidy.core.Suggestion(
                    "Song",
                    "Band",
                    ng.tshia.tiggidytaggidy.core.SuggestionKind.SWAPPED,
                ),
            ),
        )
        val differs =
            ng.tshia.tiggidytaggidy.pipeline.NameDiffers(
                identities,
                suggestions,
                declined,
                index::get,
            ) {
                index.all()
            }
        differs.sync(song.uri)
        assertEquals(setOf(song.uri), songsWithSuggestions(index.all(), suggestions))
        retry.retry(song)
        // The row went with Retry, the memory too: the line is gone at once, and a sync keeps it
        // so.
        assertEquals(emptySet<Uri>(), songsWithSuggestions(index.all(), suggestions))
        assertFalse(differs.sync(song.uri))
        assertEquals(emptySet<Uri>(), songsWithSuggestions(index.all(), suggestions))
    }
}
